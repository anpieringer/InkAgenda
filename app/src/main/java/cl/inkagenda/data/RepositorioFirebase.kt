package cl.inkagenda.data

import androidx.room.withTransaction
import cl.inkagenda.model.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.*
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** Room es la única fuente de la UI. La cola durable pertenece a una sola cuenta. */
class RepositorioFirebase(
    private val uid: String,
    private val db: InkDatabase,
    ajustes: PreferenciasStore,
    private val auth: FirebaseAuth,
    private val nube: FirebaseFirestore,
    private val vigente: () -> Boolean,
    programar: () -> Unit
) : RecordatorioRepository {
    private val local = RepositorioLocalFirst(db, ajustes, crearServicio("https://localhost/"), programar)
    private val dao = db.recordatorios()
    private val mutex = Mutex()
    private val estado = MutableStateFlow<EstadoSync>(EstadoSync.Inactivo)
    override val sincronizacion = estado.asStateFlow()
    override val preferencias = local.preferencias
    private fun comprobar() { check(vigente() && auth.currentUser?.uid == uid) { "La sesión cambió. Vuelve a iniciar sesión." } }
    override fun observarTodos() = local.observarTodos()
    override fun observarPorId(id: String) = local.observarPorId(id)
    override suspend fun obtenerTodos(): List<Recordatorio> { comprobar(); return local.obtenerTodos() }
    override suspend fun obtenerPorId(id: String): Recordatorio? { comprobar(); return local.obtenerPorId(id) }
    override suspend fun cambiarPreferencias(p: Preferencias) { comprobar(); local.cambiarPreferencias(p) }
    override suspend fun guardar(recordatorio: Recordatorio) { comprobar(); local.guardar(recordatorio); estado.value = EstadoSync.Inactivo }
    override suspend fun actualizar(r: Recordatorio) { comprobar(); local.actualizar(r); estado.value = EstadoSync.Inactivo }
    override suspend fun eliminar(id: String) { comprobar(); local.eliminar(id); estado.value = EstadoSync.Inactivo }
    override suspend fun sincronizar(): ResultadoSync = mutex.withLock {
        estado.value = EstadoSync.Sincronizando
        var enviando: RecordatorioEntity? = null
        try {
            comprobar()
            val coleccion = nube.collection("users").document(uid).collection("reminders")
            // Firestore mantiene la misma ruta por UUID: repetir un envío no duplica documentos.
            // Las bajas son lápidas replicadas para que otros dispositivos también las retiren.
            withTimeout(20000) {
                while (true) {
                    val lote = dao.pendientes()
                    if (lote.isEmpty()) break
                    for (r in lote) {
                        comprobar(); enviando = r
                        val campos = hashMapOf<String, Any?>(
                            "id" to r.id, "titulo" to r.titulo, "descripcion" to r.descripcion,
                            "categoria" to r.categoria, "prioridad" to r.prioridad, "estado" to r.estado,
                            "fecha" to r.fecha, "cliente" to r.cliente, "hora" to r.hora,
                            "lugar" to r.lugar, "latitud" to r.latitud, "longitud" to r.longitud,
                            "aviso" to r.aviso, "eliminado" to r.eliminado, "operacion" to r.operacion,
                            "actualizadoEn" to FieldValue.serverTimestamp())
                        coleccion.document(r.id).set(campos).await()
                        comprobar()
                        dao.confirmar(r.id, r.operacion) // CAS: no confirma una edición posterior.
                        enviando = null
                    }
                }
                val snapshot = coleccion.get(Source.SERVER).await()
                comprobar()
                val filas = snapshot.documents.map { doc ->
                    val dto = Gson().fromJson(Gson().toJson(requireNotNull(doc.data)), RecordatorioDto::class.java)
                    require(dto.id == doc.id)
                    dto.aEntidadValidada().copy(eliminado = doc.getBoolean("eliminado") ?: false)
                }
                db.withTransaction {
                    comprobar()
                    for (r in filas) {
                        val existente = dao.buscar(r.id)
                        if (existente == null || !existente.pendiente) dao.incorporar(r)
                    }
                }
            }
            val pendiente = dao.pendientes().isNotEmpty()
            estado.value = if (pendiente) EstadoSync.Error("Hay cambios nuevos pendientes de envío.") else EstadoSync.Actualizado
            if (pendiente) ResultadoSync.REINTENTAR else ResultadoSync.OK
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            estado.value = EstadoSync.Error("Sin conexión o respuesta lenta. Los cambios siguen pendientes en este dispositivo.")
            ResultadoSync.REINTENTAR
        } catch (e: CancellationException) { estado.value = EstadoSync.Inactivo; throw e }
        catch (e: Exception) {
            val codigo = (e as? FirebaseFirestoreException)?.code
            val recuperar = codigo !in listOf(FirebaseFirestoreException.Code.PERMISSION_DENIED, FirebaseFirestoreException.Code.INVALID_ARGUMENT)
            val mensaje = when (codigo) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Acceso rechazado. Revisa la sesión y las reglas; se conservó la cola local."
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> "La sesión ya no es válida. Vuelve a iniciar sesión."
                else -> "No se pudo sincronizar. Los cambios permanecen guardados y pendientes de reintento."
            }
            if (vigente()) enviando?.let { dao.marcarError(it.id, it.operacion, mensaje) }
            estado.value = EstadoSync.Error(mensaje, recuperar)
            if (recuperar) ResultadoSync.REINTENTAR else ResultadoSync.REVISAR
        }
    }
}
