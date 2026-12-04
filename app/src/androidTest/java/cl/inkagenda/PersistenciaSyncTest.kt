package cl.inkagenda

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.inkagenda.data.*
import cl.inkagenda.model.*
import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenciaSyncTest {
    private lateinit var context: Context
    private lateinit var db: InkDatabase
    private lateinit var scope: CoroutineScope
    private lateinit var prefsFile: File
    private lateinit var store: DataStore<Preferences>
    private lateinit var preferencias: PreferenciasStore
    private lateinit var server: MockWebServer
    private val gson = Gson()
    @Before fun preparar() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, InkDatabase::class.java).build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        prefsFile = File(context.cacheDir, "prueba-${UUID.randomUUID()}.preferences_pb")
        store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { prefsFile })
        preferencias = PreferenciasStore(store)
        server = MockWebServer(); server.start()
    }
    @After fun limpiar() { db.close(); scope.cancel(); server.shutdown(); prefsFile.delete() }
    private fun repo(cliente: OkHttpClient = OkHttpClient()) = RepositorioLocalFirst(db, preferencias, crearServicio(server.url("/").toString(), cliente))
    private fun registro(id: String = UUID.randomUUID().toString()) = DatosSimulados.recordatorios.first().copy(id = id)
    private class Servidor : Dispatcher() {
        val registros = linkedMapOf<String, String>()
        val claves = mutableSetOf<String>()
        val envios = AtomicInteger()
        val demorarPrimero = AtomicBoolean(false)
        var recibido: CountDownLatch? = null
        var continuar: CountDownLatch? = null
        override fun dispatch(request: RecordedRequest): MockResponse {
            val ruta = request.path.orEmpty(); val id = ruta.substringAfterLast('/')
            val respuesta = synchronized(this) {
                when (request.method) {
                    "PUT" -> {
                        val body = request.body.readUtf8(); envios.incrementAndGet()
                        val clave = request.getHeader("Idempotency-Key").orEmpty()
                        if (claves.add(clave)) registros[id] = body
                        MockResponse().setResponseCode(200).setBody(registros.getValue(id))
                    }
                    "DELETE" -> { registros.remove(id); MockResponse().setResponseCode(204) }
                    else -> MockResponse().setBody(registros.values.joinToString(",", "[", "]"))
                }
            }
            if (request.method == "PUT") {
                recibido?.countDown(); continuar?.await(5, TimeUnit.SECONDS)
                if (demorarPrimero.compareAndSet(true, false)) respuesta.setBodyDelay(700, TimeUnit.MILLISECONDS)
            }
            return respuesta
        }
    }
    @Test fun crudYFlujosRoom() = runBlocking {
        val repo = repo(); val r = registro(); repo.guardar(r)
        assertEquals(r.titulo, repo.observarTodos().first().single().titulo)
        repo.actualizar(r.copy(estado = Estado.Completado, titulo = "Diseño actualizado"))
        assertEquals("Diseño actualizado", repo.observarPorId(r.id).first()!!.titulo)
        assertEquals(1, db.recordatorios().observarPorEstado("COMPLETADO").first().size)
        repo.eliminar(r.id)
        assertTrue(repo.observarTodos().first().isEmpty())
        assertTrue(db.recordatorios().buscar(r.id)!!.eliminado)
        assertTrue(db.recordatorios().buscar(r.id)!!.pendiente)
    }
    @Test fun baseDeDiscoConservaTrasReabrir() = runBlocking {
        val nombre = "prueba-${UUID.randomUUID()}.db"
        val r = registro().aEntidad(1, "estable")
        var disco = Room.databaseBuilder(context, InkDatabase::class.java, nombre).build()
        try {
            disco.recordatorios().insertar(r); disco.close()
            disco = Room.databaseBuilder(context, InkDatabase::class.java, nombre).build()
            assertEquals(r, disco.recordatorios().buscar(r.id))
            disco.recordatorios().actualizar(r.copy(titulo = "Cambio durable")); disco.close()
            disco = Room.databaseBuilder(context, InkDatabase::class.java, nombre).build()
            assertEquals("Cambio durable", disco.recordatorios().buscar(r.id)!!.titulo)
        } finally { disco.close(); context.deleteDatabase(nombre) }
    }
    @Test fun sincronizacionesConcurrentesNoDuplican() = runBlocking {
        val remoto = Servidor(); server.dispatcher = remoto
        val repo = repo(); val r = registro(); repo.guardar(r)
        coroutineScope { List(8) { async(Dispatchers.IO) { repo.sincronizar() } }.awaitAll().forEach { assertEquals(ResultadoSync.OK, it) } }
        assertEquals(1, remoto.registros.size); assertEquals(1, remoto.envios.get())
        assertFalse(db.recordatorios().buscar(r.id)!!.pendiente)
        assertEquals("Sincronizado", repo.obtenerPorId(r.id)!!.sincronizacion)
    }
    @Test fun respuestaPerdidaReutilizaClaveYConservaUnRegistro() = runBlocking {
        val remoto = Servidor(); remoto.demorarPrimero.set(true); server.dispatcher = remoto
        val cliente = OkHttpClient.Builder().readTimeout(150, TimeUnit.MILLISECONDS).build()
        val repo = repo(cliente); val r = registro(); repo.guardar(r)
        assertEquals(ResultadoSync.REINTENTAR, repo.sincronizar())
        assertTrue(db.recordatorios().buscar(r.id)!!.pendiente)
        assertEquals(ResultadoSync.OK, repo.sincronizar())
        assertEquals(1, remoto.claves.size); assertEquals(1, remoto.registros.size); assertEquals(2, remoto.envios.get())
        assertFalse(db.recordatorios().buscar(r.id)!!.pendiente)
    }
    @Test fun respuestaAntiguaNoConfirmaEdicionNueva() = runBlocking {
        val remoto = Servidor(); remoto.recibido = CountDownLatch(1); remoto.continuar = CountDownLatch(1); server.dispatcher = remoto
        val repo = repo(); val r = registro(); repo.guardar(r)
        val sync = async(Dispatchers.IO) { repo.sincronizar() }
        assertTrue(remoto.recibido!!.await(5, TimeUnit.SECONDS))
        repo.actualizar(r.copy(titulo = "Edición durante sincronización"))
        remoto.continuar!!.countDown(); assertEquals(ResultadoSync.OK, sync.await())
        assertEquals("Edición durante sincronización", repo.obtenerPorId(r.id)!!.titulo)
        assertEquals(1, remoto.registros.size); assertEquals(2, remoto.claves.size)
    }
    @Test fun errorHttpYDtoInvalidoConservanLocal() = runBlocking {
        val repo = repo(); val r = registro(); repo.guardar(r)
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(ResultadoSync.REINTENTAR, repo.sincronizar())
        assertEquals(r.titulo, repo.obtenerPorId(r.id)!!.titulo)
        server.enqueue(MockResponse().setResponseCode(400))
        assertEquals(ResultadoSync.REVISAR, repo.sincronizar())
        server.enqueue(MockResponse().setBody(gson.toJson(r.aEntidad(1,"a").aDto().copy(prioridad = "DESCONOCIDA"))))
        assertEquals(ResultadoSync.REVISAR, repo.sincronizar())
        assertTrue(db.recordatorios().buscar(r.id)!!.pendiente)
    }
    @Test fun eliminacionPendienteNoResucitaPorDescargaAntigua() = runBlocking {
        val repo = repo(); val r = registro(); repo.guardar(r); repo.eliminar(r.id)
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setBody(gson.toJson(listOf(r.aEntidad(1,"a").aDto()))))
        assertEquals(ResultadoSync.OK, repo.sincronizar())
        assertTrue(repo.obtenerTodos().isEmpty()); assertTrue(db.recordatorios().buscar(r.id)!!.eliminado)
        assertFalse(db.recordatorios().buscar(r.id)!!.pendiente)
    }
    @Test fun datastoreValoresInvalidosUsanPredeterminados() = runBlocking {
        store.edit { it[PreferenciasStore.TEMA] = "DESCONOCIDO"; it[PreferenciasStore.ORDEN] = "?"; it[PreferenciasStore.COMPLETADOS] = false }
        assertEquals(Preferencias(Tema.OSCURO, false, Orden.FECHA), preferencias.preferencias.first())
    }
    @Test fun datastorePersisteTrasCerrarYReabrir() = runBlocking {
        val valores = Preferencias(Tema.CLARO, false, Orden.TITULO)
        preferencias.guardar(valores); scope.coroutineContext[Job]!!.cancelAndJoin()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val nuevo = PreferenceDataStoreFactory.create(scope = scope, produceFile = { prefsFile })
        assertEquals(valores, PreferenciasStore(nuevo).preferencias.first())
    }
    @Test fun datastoreCorrupcionRecuperaSinBorrarRoom() = runBlocking {
        scope.coroutineContext[Job]!!.cancelAndJoin(); prefsFile.writeText("datos inválidos protobuf")
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val nuevo = PreferenceDataStoreFactory.create(scope = scope, corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, produceFile = { prefsFile })
        val r = registro(); db.recordatorios().insertar(r.aEntidad(1,"persistente"))
        assertEquals(Preferencias(), PreferenciasStore(nuevo).preferencias.first())
        assertEquals(r.titulo, db.recordatorios().buscar(r.id)!!.titulo)
    }
    @Test fun lecturaRecuperableYEscrituraFallida() = runBlocking {
        val fallido = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("Disco temporalmente inaccesible") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences { throw IOException("Sin espacio") }
        }
        val ajustes = PreferenciasStore(fallido)
        assertEquals(Preferencias(), ajustes.preferencias.first())
        try { ajustes.guardar(Preferencias(Tema.CLARO)); fail("Debe comunicar el fallo") } catch (esperado: IOException) { }
    }
    @Test fun preferenciasFiltranYOrdenanLaFuenteRoom() = runBlocking {
        val repo = repo(); val a = registro("a").copy(titulo = "Zeta prueba"); val b = registro("b").copy(titulo = "Alfa prueba", estado = Estado.Completado)
        repo.guardar(a); repo.guardar(b)
        repo.cambiarPreferencias(Preferencias(orden = Orden.TITULO))
        assertEquals(listOf("b","a"), repo.observarTodos().first().map { it.id })
        repo.cambiarPreferencias(Preferencias(mostrarCompletados = false))
        assertEquals(listOf("a"), repo.observarTodos().first().map { it.id })
    }
    @Test fun descargaDtoValidoActualizaRoom() = runBlocking {
        val r = registro("remoto-nuevo")
        server.enqueue(MockResponse().setBody(gson.toJson(listOf(r.aEntidad(0, "").aDto()))))
        val repo = repo()
        assertEquals(ResultadoSync.OK, repo.sincronizar())
        assertEquals(r.titulo, repo.observarTodos().first().single().titulo)
        assertFalse(db.recordatorios().buscar(r.id)!!.pendiente)
    }
    @Test fun falloDeProgramacionNoConvierteGuardadoLocalEnError() = runBlocking {
        val repo = RepositorioLocalFirst(db, preferencias, crearServicio(server.url("/").toString())) { error("Planificador temporalmente indisponible") }
        val r = registro(); repo.guardar(r)
        assertEquals(listOf(r.id), repo.obtenerTodos().map { it.id })
        assertTrue(db.recordatorios().buscar(r.id)!!.pendiente)
        assertTrue(repo.sincronizacion.value is EstadoSync.Error)
    }
    @Test fun falloSQLiteSeDistingueDeRed() = runBlocking {
        val repo = repo()
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fallo_disco BEFORE INSERT ON recordatorios BEGIN SELECT RAISE(ABORT, 'Fallo de almacenamiento simulado'); END")
        try {
            try { repo.guardar(registro()); fail("Debe comunicar que el guardado local falló") }
            catch (e: android.database.sqlite.SQLiteException) { assertEquals(TipoFallo.ALMACENAMIENTO, clasificarFallo(e)) }
            assertTrue(repo.obtenerTodos().isEmpty())
        } finally { db.openHelper.writableDatabase.execSQL("DROP TRIGGER fallo_disco") }
    }

}
