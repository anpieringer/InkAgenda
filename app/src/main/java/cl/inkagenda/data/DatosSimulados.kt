package cl.inkagenda.data

import cl.inkagenda.model.*

data class EstiloCategoria(val etiqueta: String, val colorArgb: Long)
object DatosSimulados {
    val diseno = Categoria("diseno", "Diseño")
    val sesion = Categoria("sesion", "Sesión")
    val cuidados = Categoria("cuidados", "Seguimiento")
    val insumos = Categoria("insumos", "Insumos")
    val recordatorios: List<Recordatorio> = listOf(
        Recordatorio("1", "Pulir el dragón oriental", diseno, Prioridad.Alta, cliente = "Cliente demo · Alex", notas = "Ajustar las escamas y preparar dos tamaños de stencil.", hora = "10:30"),
        Recordatorio("2", "Preparar estación de trabajo", sesion, Prioridad.Alta, Estado.EnProceso, notas = "Revisar el material de la sesión y el consentimiento.", hora = "12:00", avisoMinutosAntes = 30),
        Recordatorio("3", "Revisar evolución del tatuaje", cuidados, Prioridad.Media, cliente = "Cliente demo · Dani", notas = "Solicitar la fotografía acordada para el seguimiento.", hora = "16:00"),
        Recordatorio("4", "Revisar stock de cartuchos", insumos, Prioridad.Baja, notas = "Anotar insumos que se deben reponer."),
        Recordatorio("5", "Confirmar diseño floral", diseno, Prioridad.Media, Estado.Completado, cliente = "Cliente demo · Fran", hora = "09:00")
    )
    // Set elimina la repetición de Diseño presente en dos recordatorios.
    val categorias: Set<Categoria> = recordatorios.map { it.categoria }.toSet()
    val estilos: Map<Categoria, EstiloCategoria> = mapOf(
        diseno to EstiloCategoria("Diseño", 0xFFC1A0FF),
        sesion to EstiloCategoria("Sesión", 0xFFFFBE88),
        cuidados to EstiloCategoria("Seguimiento", 0xFF8EDBC6),
        insumos to EstiloCategoria("Insumos", 0xFFA7C7FF)
    )
    fun filtrar(estado: Estado? = null, prioridad: Prioridad? = null): List<Recordatorio> =
        recordatorios.filter { (estado == null || it.estado == estado) && (prioridad == null || it.prioridad == prioridad) }
}
