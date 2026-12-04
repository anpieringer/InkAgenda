#!/usr/bin/env python3
"""Servicio de laboratorio sin autenticación. Escucha solo en localhost, no usar en producción."""
import argparse
import hashlib
import json
import sqlite3
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import unquote, urlsplit

class Handler(BaseHTTPRequestHandler):
    def send_json(self, status, value):
        body = json.dumps(value, ensure_ascii=False).encode() if value is not None else b''
        self.send_response(status)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        try: self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError): pass

    def mode(self):
        try: return json.loads(Path(self.server.control).read_text()).get('mode', 'normal') if self.server.control else 'normal'
        except (OSError, ValueError): return 'normal'

    def do_GET(self):
        if urlsplit(self.path).path != '/recordatorios': return self.send_json(404, {'error':'Ruta desconocida'})
        mode = self.mode()
        if mode == 'http500': return self.send_json(503, {'error':'Fallo del servidor simulado'})
        if mode == 'http400': return self.send_json(400, {'error':'Solicitud rechazada simulada'})
        if mode == 'timeout': time.sleep(8)
        with sqlite3.connect(self.server.database) as db:
            rows = [json.loads(r[0]) for r in db.execute('SELECT body FROM records ORDER BY id')]
        self.send_json(200, rows)

    def do_PUT(self): self.mutate(False)
    def do_DELETE(self): self.mutate(True)
    def mutate(self, delete):
        path = urlsplit(self.path).path
        if not path.startswith('/recordatorios/'): return self.send_json(404, {'error':'Ruta desconocida'})
        record_id = unquote(path[len('/recordatorios/'):])
        key = self.headers.get('Idempotency-Key', '')
        mode = self.mode()
        if mode == 'http500': return self.send_json(503, {'error':'Fallo del servidor simulado'})
        if mode == 'http400': return self.send_json(400, {'error':'Solicitud rechazada simulada'})
        if not record_id or '/' in record_id or not key or len(key)>200: return self.send_json(400, {'error':'Id o clave inválida'})
        size = int(self.headers.get('Content-Length','0'))
        if size > 65536: return self.send_json(413, {'error':'Solicitud demasiado extensa'})
        raw = self.rfile.read(size)
        try:
            data = json.loads(raw) if not delete else None
            if not delete:
                assert isinstance(data, dict) and data['id']==record_id
                assert isinstance(data['titulo'],str) and 4 <= len(data['titulo'].strip()) <= 80
                assert data.get('descripcion') is None or isinstance(data['descripcion'],str) and len(data['descripcion']) <= 500
                assert data['categoria'] in ['diseno','sesion','cuidados','insumos']
                assert data['prioridad'] in ['ALTA','MEDIA','BAJA']
                assert data['estado'] in ['PENDIENTE','EN_PROCESO','COMPLETADO']
                assert type(data['fecha']) is int and data['fecha'] >= 0
        except (ValueError, KeyError, AssertionError, TypeError): return self.send_json(400, {'error':'Datos inválidos'})
        canonical = json.dumps(data,sort_keys=True,ensure_ascii=False)
        fingerprint = hashlib.sha256((self.command+path+canonical).encode()).hexdigest()
        with sqlite3.connect(self.server.database,timeout=10) as db:
            db.execute('BEGIN IMMEDIATE')
            previous = db.execute('SELECT fingerprint,status,body FROM operations WHERE key=?',(key,)).fetchone()
            if previous:
                if previous[0] != fingerprint: return self.send_json(409,{'error':'Clave reutilizada con contenido diferente'})
                status, response = previous[1],json.loads(previous[2])
            else:
                if delete: db.execute('DELETE FROM records WHERE id=?',(record_id,)); status,response=204,None
                else:
                    db.execute('INSERT INTO records(id,body) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET body=excluded.body',(record_id,canonical))
                    status,response=200,data
                db.execute('INSERT INTO operations(key,fingerprint,status,body) VALUES(?,?,?,?)',(key,fingerprint,status,json.dumps(response)))
        # Simula respuesta perdida DESPUÉS de confirmar la operación en el servidor.
        if mode == 'timeout': time.sleep(8)
        self.send_json(status,response)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--port',type=int,default=8765)
    parser.add_argument('--db',default='.localdata/inkagenda.sqlite3')
    parser.add_argument('--control',default=None,help='JSON opcional: mode normal/http500/http400/timeout')
    args=parser.parse_args();Path(args.db).parent.mkdir(parents=True,exist_ok=True)
    with sqlite3.connect(args.db) as db:
        db.execute('CREATE TABLE IF NOT EXISTS records(id TEXT PRIMARY KEY,body TEXT NOT NULL)')
        db.execute('CREATE TABLE IF NOT EXISTS operations(key TEXT PRIMARY KEY,fingerprint TEXT NOT NULL,status INTEGER NOT NULL,body TEXT NOT NULL)')
    http=ThreadingHTTPServer(('127.0.0.1',args.port),Handler);http.database=args.db;http.control=args.control
    print(f'InkAgenda demo en http://127.0.0.1:{http.server_port}/',flush=True)
    http.serve_forever()
