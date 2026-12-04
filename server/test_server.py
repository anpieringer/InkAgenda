import json
import sqlite3
import tempfile
import threading
import unittest
import urllib.request
import urllib.error
from pathlib import Path
from http.server import ThreadingHTTPServer
from demo_server import Handler

class QuietHandler(Handler):
    def log_message(self, *args): pass

class ServicioTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.database = str(Path(self.temp.name)/'test.sqlite3')
        with sqlite3.connect(self.database) as db:
            db.execute('CREATE TABLE records(id TEXT PRIMARY KEY,body TEXT NOT NULL)')
            db.execute('CREATE TABLE operations(key TEXT PRIMARY KEY,fingerprint TEXT NOT NULL,status INTEGER NOT NULL,body TEXT NOT NULL)')
        self.server=ThreadingHTTPServer(('127.0.0.1',0),QuietHandler)
        self.server.database=self.database;self.server.control=None
        self.thread=threading.Thread(target=self.server.serve_forever,daemon=True);self.thread.start()
        self.base=f'http://127.0.0.1:{self.server.server_port}'
        self.row=dict(id='estable',titulo='Diseño lunar',descripcion=None,categoria='diseno',prioridad='ALTA',estado='PENDIENTE',fecha=1)
    def tearDown(self):
        self.server.shutdown();self.server.server_close();self.thread.join();self.temp.cleanup()
    def call(self, method, path, key=None, data=None):
        r=urllib.request.Request(self.base+path,method=method,data=json.dumps(data).encode() if data is not None else None,
            headers={'Content-Type':'application/json',**({'Idempotency-Key':key} if key else {})})
        try:
            with urllib.request.urlopen(r,timeout=3) as response: return response.status,response.read()
        except urllib.error.HTTPError as e: return e.code,e.read()
    def test_reintento_idempotente_solo_una_operacion(self):
        for _ in range(3): self.assertEqual(200,self.call('PUT','/recordatorios/estable','op-1',self.row)[0])
        self.assertEqual(1,len(json.loads(self.call('GET','/recordatorios')[1])))
        with sqlite3.connect(self.database) as db: self.assertEqual(1,db.execute('SELECT count(*) FROM operations').fetchone()[0])
    def test_clave_no_puede_reutilizarse_para_otro_contenido(self):
        self.call('PUT','/recordatorios/estable','op-1',self.row)
        self.assertEqual(409,self.call('PUT','/recordatorios/estable','op-1',{**self.row,'titulo':'Otra edición'})[0])
    def test_actualiza_mismo_id_y_elimina_con_reintento(self):
        self.call('PUT','/recordatorios/estable','op-1',self.row)
        self.call('PUT','/recordatorios/estable','op-2',{**self.row,'titulo':'Cambio local'})
        rows=json.loads(self.call('GET','/recordatorios')[1]);self.assertEqual(1,len(rows));self.assertEqual('Cambio local',rows[0]['titulo'])
        for _ in range(2): self.assertEqual(204,self.call('DELETE','/recordatorios/estable','op-3')[0])
        self.assertEqual([],json.loads(self.call('GET','/recordatorios')[1]))
    def test_solicitud_invalida_no_modifica_datos(self):
        self.assertEqual(400,self.call('PUT','/recordatorios/estable','op-1',{**self.row,'prioridad':'?'})[0])
        self.assertEqual([],json.loads(self.call('GET','/recordatorios')[1]))
if __name__=='__main__': unittest.main(verbosity=2)
