package cl.inkagenda
import android.app.Application
import cl.inkagenda.data.InMemoryRecordatorioRepository
import cl.inkagenda.data.RecordatorioRepository
class InkAgendaApplication : Application() {
    val repository: RecordatorioRepository by lazy { InMemoryRecordatorioRepository() }
}
