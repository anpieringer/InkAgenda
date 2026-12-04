package cl.inkagenda
import android.app.Application
import cl.inkagenda.data.*
class InkAgendaApplication : Application() {
    val repository: RecordatorioRepository by lazy {
        RepositorioLocalFirst(InkDatabase.obtener(this), PreferenciasStore(inkPreferencias), crearServicio(BuildConfig.BASE_URL)) {
            programarSincronizacion(this)
        }
    }
    override fun onCreate() { super.onCreate(); programarSincronizacion(this) }
}
