package cl.inkagenda.data

import android.content.Context
import androidx.room.*
import cl.inkagenda.model.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recordatorios")
data class RecordatorioEntity(
    @PrimaryKey val id: String,
    val titulo: String, val descripcion: String?, val categoria: String,
    val prioridad: String, val estado: String, val fecha: Long,
    val cliente: String? = null, val hora: String? = null,
    val lugar: String? = null, val latitud: Double? = null, val longitud: Double? = null,
    val aviso: Int? = null,
    val revision: Long = 1, val operacion: String = "",
    val pendiente: Boolean = true, val eliminado: Boolean = false, val error: String? = null
)
@Dao
interface RecordatorioDao {
    @Query("SELECT * FROM recordatorios WHERE eliminado = 0 ORDER BY fecha DESC, id")
    fun observarTodos(): Flow<List<RecordatorioEntity>>
    @Query("SELECT * FROM recordatorios WHERE id = :id AND eliminado = 0")
    fun observarPorId(id: String): Flow<RecordatorioEntity?>
    @Query("SELECT * FROM recordatorios WHERE eliminado = 0 AND estado = :estado ORDER BY fecha DESC")
    fun observarPorEstado(estado: String): Flow<List<RecordatorioEntity>>
    @Query("SELECT * FROM recordatorios WHERE id = :id") suspend fun buscar(id: String): RecordatorioEntity?
    @Query("SELECT * FROM recordatorios WHERE eliminado = 0") suspend fun todos(): List<RecordatorioEntity>
    @Query("SELECT * FROM recordatorios WHERE pendiente = 1 ORDER BY fecha, id") suspend fun pendientes(): List<RecordatorioEntity>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertar(r: RecordatorioEntity)
    @Update suspend fun actualizar(r: RecordatorioEntity)
    @Upsert suspend fun incorporar(r: RecordatorioEntity)
    @Query("DELETE FROM recordatorios WHERE id = :id AND eliminado = 1 AND pendiente = 0") suspend fun depurarEliminadoConfirmado(id: String)
    @Query("UPDATE recordatorios SET pendiente = 0, error = NULL WHERE id = :id AND operacion = :operacion")
    suspend fun confirmar(id: String, operacion: String): Int
    @Query("UPDATE recordatorios SET error = :mensaje WHERE id = :id AND operacion = :operacion")
    suspend fun marcarError(id: String, operacion: String, mensaje: String)
}
@Database(entities = [RecordatorioEntity::class], version = 1, exportSchema = true)
abstract class InkDatabase : RoomDatabase() {
    abstract fun recordatorios(): RecordatorioDao
    companion object {
        private val cuentas = mutableMapOf<String, InkDatabase>()
        @Synchronized fun paraCuenta(context: Context, uid: String): InkDatabase {
            require(uid.isNotBlank())
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(uid.toByteArray()).joinToString("") { "%02x".format(it) }
            return cuentas.getOrPut(hash) {
                Room.databaseBuilder(context.applicationContext, InkDatabase::class.java, "inkagenda-$hash.db").build()
            }
        }
        @Volatile private var instancia: InkDatabase? = null
        fun obtener(context: Context): InkDatabase = instancia ?: synchronized(this) {
            instancia ?: Room.databaseBuilder(context.applicationContext, InkDatabase::class.java, "inkagenda.db").build().also { instancia = it }
        }
    }
}
fun Prioridad.codigo(): String = when (this) { Prioridad.Alta -> "ALTA"; Prioridad.Media -> "MEDIA"; Prioridad.Baja -> "BAJA" }
fun Estado.codigo(): String = when (this) { Estado.Pendiente -> "PENDIENTE"; Estado.EnProceso -> "EN_PROCESO"; Estado.Completado -> "COMPLETADO" }
fun RecordatorioEntity.aDominio(): Recordatorio = Recordatorio(
    id, titulo, DatosSimulados.categorias.first { it.id == categoria },
    when (prioridad) { "ALTA" -> Prioridad.Alta; "MEDIA" -> Prioridad.Media; "BAJA" -> Prioridad.Baja; else -> error("Prioridad desconocida") },
    when (estado) { "PENDIENTE" -> Estado.Pendiente; "EN_PROCESO" -> Estado.EnProceso; "COMPLETADO" -> Estado.Completado; else -> error("Estado desconocido") },
    cliente, descripcion, hora,
    lugar?.let { Ubicacion(it, requireNotNull(latitud), requireNotNull(longitud)) }, aviso, fecha,
    if (pendiente) { if (error == null) "Pendiente" else "Reintentar" } else "Sincronizado", error
)
fun Recordatorio.aEntidad(revision: Long, operacion: String) = RecordatorioEntity(
    id, titulo, notas, categoria.id, prioridad.codigo(), estado.codigo(), fecha, cliente, hora,
    ubicacion?.nombre, ubicacion?.latitud, ubicacion?.longitud, avisoMinutosAntes, revision, operacion
)
