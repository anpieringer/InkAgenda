package cl.inkagenda

import android.app.Application
import cl.inkagenda.data.*
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*

class InkAgendaApplication : Application() {
    lateinit var sesion: SesionFirebase
        private set
    private val repositorios = mutableMapOf<Long, RecordatorioRepository>()
    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        val auth = FirebaseAuth.getInstance()
        FirebaseFirestore.getInstance().firestoreSettings = FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        sesion = SesionFirebase(auth)
    }
    @Synchronized fun repositorio(cuenta: Cuenta): RecordatorioRepository = repositorios.getOrPut(cuenta.generacion) {
        RepositorioFirebase(cuenta.uid, InkDatabase.paraCuenta(this, cuenta.uid), PreferenciasStore(inkPreferencias),
            sesion.auth, FirebaseFirestore.getInstance(), { sesion.cuenta.value == cuenta }) {
            programarSincronizacion(this, cuenta.uid, cuenta.generacion)
        }
    }
}
