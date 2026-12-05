package cl.inkagenda

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cl.inkagenda.data.*
import cl.inkagenda.model.*
import com.google.firebase.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Prueba optativa contra el proyecto real. Las credenciales sólo se pasan al runner. */
@RunWith(AndroidJUnit4::class)
class FirebaseCloudTest {
    @Test fun cicloLocalNubeRecuperacionYAislamiento() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue("Requiere cuenta de ensayo", args.getString("cloudEmail") != null)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, "prueba-${UUID.randomUUID()}")
        val auth = FirebaseAuth.getInstance(app)
        val nube = FirebaseFirestore.getInstance(app)
        nube.firestoreSettings = FirebaseFirestoreSettings.Builder().setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        val dbName = "cloud-test-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, InkDatabase::class.java, dbName).build()
        val dispositivo2 = Room.inMemoryDatabaseBuilder(context, InkDatabase::class.java).build()
        val otraCuenta = Room.inMemoryDatabaseBuilder(context, InkDatabase::class.java).build()
        val ajustes = PreferenciasStore(context.inkPreferencias)
        var vigente = true
        var uid = ""
        fun repo(base: InkDatabase) = RepositorioFirebase(uid, base, ajustes, auth, nube, { vigente && auth.currentUser?.uid == uid }, {})
        try {
            withTimeout(150000) {
                val usuario = auth.signInWithEmailAndPassword(args.getString("cloudEmail")!!, args.getString("cloudPassword")!!).await().user!!
                uid = usuario.uid
                val coleccion = nube.collection("users").document(uid).collection("reminders")
                val id = UUID.randomUUID().toString()
                val r = Recordatorio(id, "Ensayo nube Android", DatosSimulados.diseno, Prioridad.Alta)
                var repositorio = repo(db)
                repositorio.guardar(r)
                assertTrue(db.recordatorios().buscar(id)!!.pendiente)
                assertEquals(ResultadoSync.OK, repositorio.sincronizar())
                assertFalse(db.recordatorios().buscar(id)!!.pendiente)
                assertTrue(coleccion.document(id).get(Source.SERVER).await().exists())
                println("A4_ESCENARIO_1 Alta Room->Firestore: OK; id=$id")
                // Una base Room vacía representa otra instalación con la misma cuenta.
                val segundo = repo(dispositivo2)
                assertEquals(ResultadoSync.OK, segundo.sincronizar())
                assertEquals(r.titulo, segundo.obtenerPorId(id)!!.titulo)
                println("A4_ESCENARIO_2 Recuperacion en Room vacia: OK")
                nube.disableNetwork().await()
                repositorio.actualizar(r.copy(titulo = "Edicion sin conexion"))
                val id2 = UUID.randomUUID().toString()
                repositorio.guardar(r.copy(id = id2, titulo = "Alta sin conexion"))
                assertEquals(ResultadoSync.REINTENTAR, repositorio.sincronizar())
                assertTrue(db.recordatorios().buscar(id)!!.pendiente)
                assertTrue(db.recordatorios().buscar(id2)!!.pendiente)
                // La cola resiste cierre/reapertura de la base: no depende de memoria del SDK.
                db.close(); db = Room.databaseBuilder(context, InkDatabase::class.java, dbName).build()
                repositorio = repo(db)
                assertEquals("Edicion sin conexion", repositorio.obtenerPorId(id)!!.titulo)
                nube.enableNetwork().await()
                assertEquals(ResultadoSync.OK, repositorio.sincronizar())
                assertEquals("Edicion sin conexion", coleccion.document(id).get(Source.SERVER).await().getString("titulo"))
                val antes = coleccion.get(Source.SERVER).await().size()
                assertEquals(ResultadoSync.OK, repositorio.sincronizar())
                assertEquals(antes, coleccion.get(Source.SERVER).await().size())
                println("A4_ESCENARIO_3 Alta/edicion offline, reapertura, reconexion e idempotencia: OK")
                nube.disableNetwork().await()
                repositorio.eliminar(id)
                assertNull(repositorio.obtenerPorId(id))
                assertTrue(db.recordatorios().buscar(id)!!.eliminado)
                nube.enableNetwork().await()
                assertEquals(ResultadoSync.OK, repositorio.sincronizar())
                assertEquals(true, coleccion.document(id).get(Source.SERVER).await().getBoolean("eliminado"))
                assertEquals(ResultadoSync.OK, segundo.sincronizar())
                assertNull(segundo.obtenerPorId(id))
                println("A4_ESCENARIO_4 Baja offline y replica de lapida al segundo cliente: OK")
                vigente = false
                auth.signOut()
                assertTrue(otraCuenta.recordatorios().todos().isEmpty())
                try { repositorio.guardar(r.copy(id = UUID.randomUUID().toString())); fail("Sesion anterior escribio") }
                catch (e: IllegalStateException) { }
                assertEquals(ResultadoSync.REINTENTAR, repositorio.sincronizar())
                println("A4_AISLAMIENTO Repositorio anterior invalidado; Room de otra cuenta vacia: OK")
            }
        } finally {
            nube.enableNetwork().await(); nube.terminate().await()
            auth.signOut(); app.delete(); db.close(); dispositivo2.close(); otraCuenta.close(); context.deleteDatabase(dbName)
        }
    }
}
