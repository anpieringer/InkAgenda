package cl.inkagenda.data

import androidx.room.withTransaction
import cl.inkagenda.model.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class RepositorioLocalFirst(
    private val db: InkDatabase,
    private val ajustes: PreferenciasStore,
    private val servicio: InkServicio,
    private val programar: () -> Unit = {}
) : RecordatorioRepository {
    private val dao = db.recordatorios()
    private val mutexSync = Mutex()
    private val _sincronizacion = MutableStateFlow<EstadoSync>(EstadoSync.Inactivo)
    override val sincronizacion: StateFlow<EstadoSync> = _sincronizacion.asStateFlow()
    override val preferencias: Flow<Preferencias> = ajustes.preferencias
    override fun observarTodos(): Flow<List<Recordatorio>> = combine(dao.observarTodos(), preferencias) { filas, preferencias ->
        val registros = filas.map { it.aDominio() }.filter { preferencias.mostrarCompletados || it.estado != Estado.Completado }
        when (preferencias.orden) {
            Orden.FECHA -> registros.sortedWith(compareByDescending<Recordatorio> { it.fecha }.thenBy { it.id })
            Orden.TITULO -> registros.sortedWith(compareBy<Recordatorio> { it.titulo.lowercase() }.thenBy { it.id })
            Orden.PRIORIDAD -> registros.sortedWith(compareBy<Recordatorio> { when (it.prioridad) { Prioridad.Alta -> 0; Prioridad.Media -> 1; Prioridad.Baja -> 2 } }.thenByDescending { it.fecha })
        }
    }
    override fun observarPorId(id: String): Flow<Recordatorio?> = dao.observarPorId(id).map { it?.aDominio() }
    override suspend fun obtenerTodos() = dao.todos().map { it.aDominio() }
    override suspend fun obtenerPorId(id: String) = dao.buscar(id)?.takeUnless { it.eliminado }?.aDominio()
    override suspend fun cambiarPreferencias(p: Preferencias) = ajustes.guardar(p)
    override suspend fun guardar(recordatorio: Recordatorio) {
        dao.insertar(recordatorio.aEntidad(1, UUID.randomUUID().toString()))
        programarSeguro()
    }
    override suspend fun actualizar(r: Recordatorio) {
        db.withTransaction {
            val actual = requireNotNull(dao.buscar(r.id)); require(!actual.eliminado)
            dao.actualizar(r.aEntidad(actual.revision + 1, UUID.randomUUID().toString()))
        }
        programarSeguro()
    }
    override suspend fun eliminar(id: String) {
        db.withTransaction {
            val actual = requireNotNull(dao.buscar(id)); require(!actual.eliminado)
            // Tombstone durable: desaparece de la UI, pero no de la cola de sincronización.
            dao.actualizar(actual.copy(eliminado = true, pendiente = true, error = null,
                revision = actual.revision + 1, operacion = UUID.randomUUID().toString()))
        }
        programarSeguro()
    }
    private fun programarSeguro() {
        if (_sincronizacion.value != EstadoSync.Sincronizando) _sincronizacion.value = EstadoSync.Inactivo
        try { programar() }
        catch (e: Exception) { _sincronizacion.value = EstadoSync.Error("Guardado localmente. No se pudo programar el envío; pulsa Sincronizar.") }
    }
    override suspend fun sincronizar(): ResultadoSync = mutexSync.withLock {
        _sincronizacion.value = EstadoSync.Sincronizando
        var enCurso: RecordatorioEntity? = null
        try {
            // Se consulta de nuevo tras cada lote para incluir ediciones hechas durante el envío.
            while (true) {
                val pendientes = dao.pendientes()
                if (pendientes.isEmpty()) break
                for (r in pendientes) {
                    enCurso = r
                    if (r.eliminado) {
                        val respuesta = servicio.eliminar(r.id, r.operacion)
                        if (respuesta.code() != 404) respuesta.comprobar()
                        dao.confirmar(r.id, r.operacion)
                    } else {
                        val dto = servicio.guardar(r.id, r.operacion, r.aDto()).comprobar().body()
                            ?: throw FalloRemoto(TipoFallo.RESPUESTA)
                        val confirmado = dto.aEntidadValidada()
                        require(confirmado.id == r.id) { "Identificador remoto distinto" }
                        db.withTransaction {
                            val actual = dao.buscar(r.id)
                            // Compare-and-set: una respuesta antigua nunca borra una edición nueva.
                            if (actual?.operacion == r.operacion) dao.actualizar(confirmado.copy(
                                revision = r.revision, operacion = r.operacion, pendiente = false))
                        }
                    }
                    enCurso = null
                }
            }
            val remotos = servicio.listar().comprobar().body() ?: throw FalloRemoto(TipoFallo.RESPUESTA)
            val entidades = remotos.map { it.aEntidadValidada() }
            require(entidades.map { it.id }.toSet().size == entidades.size) { "Identificadores remotos repetidos" }
            db.withTransaction {
                for (r in entidades) {
                    val local = dao.buscar(r.id)
                    // Las modificaciones locales pendientes y las lápidas no se sobrescriben.
                    if (local == null || (!local.pendiente && !local.eliminado)) dao.incorporar(r)
                }
            }
            if (dao.pendientes().isNotEmpty()) {
                _sincronizacion.value = EstadoSync.Error("Hay cambios locales nuevos pendientes de envío.")
                return@withLock ResultadoSync.REINTENTAR
            }
            _sincronizacion.value = EstadoSync.Actualizado
            ResultadoSync.OK
        } catch (e: CancellationException) { _sincronizacion.value = EstadoSync.Inactivo; throw e }
        catch (e: Exception) {
            val tipo = clasificarFallo(e)
            val mensaje = tipo.mensaje + ((e as? FalloRemoto)?.codigo?.let { " HTTP $it." } ?: "")
            // Si falla también el disco, el error de almacenamiento se comunica sin descartar la cola.
            try { enCurso?.let { dao.marcarError(it.id, it.operacion, mensaje) } }
            catch (almacenamiento: Exception) {
                if (almacenamiento is CancellationException) throw almacenamiento
                _sincronizacion.value = EstadoSync.Error(TipoFallo.ALMACENAMIENTO.mensaje)
                return@withLock ResultadoSync.REINTENTAR
            }
            _sincronizacion.value = EstadoSync.Error(mensaje, tipo.recuperable)
            if (tipo.recuperable) ResultadoSync.REINTENTAR else ResultadoSync.REVISAR
        }
    }
}
