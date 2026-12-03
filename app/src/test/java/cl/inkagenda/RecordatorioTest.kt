package cl.inkagenda

import org.junit.Assert.*
import org.junit.Test
import cl.inkagenda.model.*
import cl.inkagenda.data.DatosSimulados

class RecordatorioTest {
    private fun tarea() = DatosSimulados.recordatorios.first()
    private fun rechaza(block: () -> Unit) { assertThrows(IllegalArgumentException::class.java, block) }
    @Test fun tituloInvalido() { rechaza { tarea().copy(titulo = " ") }; rechaza { tarea().copy(titulo = "a".repeat(81)) } }
    @Test fun horaInvalida() { rechaza { tarea().copy(hora = "24:00") }; rechaza { tarea().copy(hora = "12:60") } }
    @Test fun avisoRequiereHora() { rechaza { tarea().copy(hora = null, avisoMinutosAntes = 30) } }
    @Test fun avisoFueraDeRango() { rechaza { tarea().copy(avisoMinutosAntes = -1) }; rechaza { tarea().copy(avisoMinutosAntes = 1441) } }
    @Test fun coordenadasInvalidas() { rechaza { Ubicacion("Estudio", 91.0, 0.0) }; rechaza { Ubicacion("Estudio", 0.0, Double.NaN) } }
    @Test fun opcionalesAdmitenNull() { assertNull(tarea().copy(hora = null).hora) }
    @Test fun categoriasSinDuplicados() { assertEquals(4, DatosSimulados.categorias.size); assertEquals(DatosSimulados.categorias, DatosSimulados.estilos.keys) }
    @Test fun filtraAmbosCriterios() { val r = DatosSimulados.filtrar(Estado.Pendiente, Prioridad.Alta); assertEquals(listOf("1"), r.map { it.id }) }
    @Test fun filtroVacio() { assertTrue(DatosSimulados.filtrar(Estado.Completado, Prioridad.Alta).isEmpty()) }
    @Test fun copyConservaOriginal() { val original = tarea(); val copia = original.copy(estado = Estado.Completado); assertEquals(Estado.Pendiente, original.estado); assertEquals(Estado.Completado, copia.estado) }
}
