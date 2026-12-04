package cl.inkagenda.data
import cl.inkagenda.model.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface RecordatorioRepository {
    suspend fun obtenerTodos(): List<Recordatorio>
    suspend fun obtenerPorId(id: String): Recordatorio?
    suspend fun guardar(recordatorio: Recordatorio)
    fun observarTodos(): Flow<List<Recordatorio>> = flow { emit(obtenerTodos()) }
    fun observarPorId(id: String): Flow<Recordatorio?> = flow { emit(obtenerPorId(id)) }
    val preferencias: Flow<Preferencias> get() = flowOf(Preferencias())
    val sincronizacion: Flow<EstadoSync> get() = flowOf(EstadoSync.Inactivo)
    suspend fun cambiarPreferencias(p: Preferencias) { error("No disponible") }
    suspend fun actualizar(r: Recordatorio) { error("No disponible") }
    suspend fun eliminar(id: String) { error("No disponible") }
    suspend fun sincronizar(): ResultadoSync = ResultadoSync.OK
}
/** Una instancia por proceso. La persistencia se incorporará en otro módulo. */
class InMemoryRecordatorioRepository(
    iniciales: List<Recordatorio> = DatosSimulados.recordatorios,
    private val latenciaMs: Long = 800L
) : RecordatorioRepository {
    private val mutex = Mutex()
    private var registros = iniciales.toList()
    override suspend fun obtenerTodos(): List<Recordatorio> {
        delay(latenciaMs)
        return mutex.withLock { registros.toList() }
    }
    override suspend fun obtenerPorId(id: String): Recordatorio? {
        delay(latenciaMs)
        return mutex.withLock { registros.find { it.id == id } }
    }
    override suspend fun guardar(recordatorio: Recordatorio) {
        delay(latenciaMs)
        mutex.withLock {
            require(registros.none { it.id == recordatorio.id }) { "El identificador ya existe" }
            registros = registros + recordatorio
        }
    }
}
