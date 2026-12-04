package cl.inkagenda.data

import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.InterruptedIOException
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class RecordatorioDto(
    val id: String, val titulo: String, val descripcion: String?, val categoria: String,
    val prioridad: String, val estado: String, val fecha: Long,
    val cliente: String? = null, val hora: String? = null,
    val lugar: String? = null, val latitud: Double? = null, val longitud: Double? = null, val aviso: Int? = null
)
interface InkServicio {
    @GET("recordatorios") suspend fun listar(): Response<List<RecordatorioDto>>
    @PUT("recordatorios/{id}") suspend fun guardar(@Path("id") id: String, @Header("Idempotency-Key") clave: String, @Body dto: RecordatorioDto): Response<RecordatorioDto>
    @DELETE("recordatorios/{id}") suspend fun eliminar(@Path("id") id: String, @Header("Idempotency-Key") clave: String): Response<Unit>
}
enum class TipoFallo(val mensaje: String, val recuperable: Boolean) {
    SIN_CONEXION("Sin conexión con el servicio. Tus datos siguen guardados en el dispositivo.", true),
    TIMEOUT("El servicio tardó demasiado. La operación queda pendiente para reintentar.", true),
    SERVIDOR("El servicio no está disponible (error del servidor). Inténtalo más tarde.", true),
    SOLICITUD("El servicio rechazó la solicitud. Revisa los datos o la configuración.", false),
    RESPUESTA("El servicio devolvió datos inválidos. Se conservaron los datos locales.", false),
    ALMACENAMIENTO("No pudimos acceder al almacenamiento local. Libera espacio o reintenta.", true)
}
class FalloRemoto(val tipo: TipoFallo, val codigo: Int? = null) : IOException(tipo.mensaje)
fun clasificarFallo(e: Exception): TipoFallo = when (e) {
    is FalloRemoto -> e.tipo
    is InterruptedIOException -> TipoFallo.TIMEOUT
    is JsonParseException, is MalformedJsonException, is IllegalArgumentException -> TipoFallo.RESPUESTA
    is IOException -> TipoFallo.SIN_CONEXION
    else -> TipoFallo.ALMACENAMIENTO
}
fun <T> Response<T>.comprobar(): Response<T> {
    if (!isSuccessful) throw FalloRemoto(if (code() >= 500 || code() == 429 || code() == 408) TipoFallo.SERVIDOR else TipoFallo.SOLICITUD, code())
    return this
}
fun RecordatorioEntity.aDto() = RecordatorioDto(id, titulo, descripcion, categoria, prioridad, estado, fecha, cliente, hora, lugar, latitud, longitud, aviso)
fun RecordatorioDto.aEntidadValidada(): RecordatorioEntity = try {
    require(id.isNotBlank() && fecha >= 0)
    require((lugar == null && latitud == null && longitud == null) || (lugar != null && latitud != null && longitud != null))
    RecordatorioEntity(id, titulo, descripcion, categoria, prioridad, estado, fecha, cliente, hora, lugar, latitud, longitud, aviso,
        revision = 0, pendiente = false).also { it.aDominio() }
} catch (e: Exception) { throw FalloRemoto(TipoFallo.RESPUESTA) }
fun crearServicio(url: String, client: OkHttpClient = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS)
    .readTimeout(3, TimeUnit.SECONDS).writeTimeout(3, TimeUnit.SECONDS).callTimeout(6, TimeUnit.SECONDS).build()): InkServicio =
    Retrofit.Builder().baseUrl(url).client(client).addConverterFactory(GsonConverterFactory.create()).build().create(InkServicio::class.java)
