package cl.inkagenda.model

enum class Tema { OSCURO, CLARO }
enum class Orden { FECHA, TITULO, PRIORIDAD }
data class Preferencias(val tema: Tema = Tema.OSCURO, val mostrarCompletados: Boolean = true, val orden: Orden = Orden.FECHA)
sealed interface EstadoSync {
    data object Inactivo : EstadoSync
    data object Sincronizando : EstadoSync
    data object Actualizado : EstadoSync
    data class Error(val mensaje: String, val reintentable: Boolean = true) : EstadoSync
}
enum class ResultadoSync { OK, REINTENTAR, REVISAR }
