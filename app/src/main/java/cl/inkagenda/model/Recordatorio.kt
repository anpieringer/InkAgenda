package cl.inkagenda.model

data class Categoria(val id: String, val nombre: String) {
    init { require(id.isNotBlank()); require(nombre.isNotBlank()) }
}
sealed class Prioridad(val etiqueta: String) {
    data object Alta : Prioridad("Alta")
    data object Media : Prioridad("Media")
    data object Baja : Prioridad("Baja")
}
sealed class Estado(val etiqueta: String) {
    data object Pendiente : Estado("Pendiente")
    data object EnProceso : Estado("En proceso")
    data object Completado : Estado("Completado")
}
data class Ubicacion(val nombre: String, val latitud: Double, val longitud: Double) {
    init {
        require(nombre.isNotBlank())
        require(latitud.isFinite() && latitud in -90.0..90.0)
        require(longitud.isFinite() && longitud in -180.0..180.0)
    }
}
data class Recordatorio(
    val id: String,
    val titulo: String,
    val categoria: Categoria,
    val prioridad: Prioridad,
    val estado: Estado = Estado.Pendiente,
    val cliente: String? = null,
    val notas: String? = null,
    val hora: String? = null,
    val ubicacion: Ubicacion? = null,
    val avisoMinutosAntes: Int? = null,
    val fecha: Long = System.currentTimeMillis(),
    val sincronizacion: String = "Pendiente",
    val errorSincronizacion: String? = null
) {
    init {
        require(id.isNotBlank()) { "El identificador es obligatorio" }
        require(titulo.isNotBlank() && titulo.length <= 80) { "El título debe tener entre 1 y 80 caracteres" }
        require(cliente == null || cliente.isNotBlank()) { "El cliente no puede estar vacío" }
        require(notas == null || notas.length <= 500) { "Las notas admiten hasta 500 caracteres" }
        require(hora == null || Regex("([01][0-9]|2[0-3]):[0-5][0-9]").matches(hora)) { "Hora inválida" }
        require(avisoMinutosAntes == null || (hora != null && avisoMinutosAntes in 0..1440)) { "El aviso requiere hora y entre 0 y 1440 minutos" }
    }
}
sealed class EstadoPantalla {
    data object Cargando : EstadoPantalla()
    data object Vacio : EstadoPantalla()
    data class Contenido(val recordatorios: List<Recordatorio>) : EstadoPantalla()
    data class Error(val mensaje: String) : EstadoPantalla()
}
