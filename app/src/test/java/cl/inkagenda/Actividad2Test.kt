package cl.inkagenda

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import cl.inkagenda.data.*
import cl.inkagenda.model.*
import cl.inkagenda.ui.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class Actividad2Test {
    private val dispatcher = StandardTestDispatcher()
    @Before fun preparar() { Dispatchers.setMain(dispatcher) }
    @After fun finalizar() { Dispatchers.resetMain() }
    private fun completar(vm: CreacionViewModel) {
        vm.evento(EventoFormulario.Titulo("  Preparar stencil  "))
        vm.evento(EventoFormulario.Descripcion("Revisar medidas"))
        vm.evento(EventoFormulario.Categoria("diseno"))
        vm.evento(EventoFormulario.PrioridadSeleccionada(Prioridad.Alta))
    }
    @Test fun tituloRecortadoYLimites() {
        assertNotNull(ValidarFormulario.validar("  abc  ", "", "diseno", Prioridad.Alta).titulo)
        assertTrue(ValidarFormulario.validar("  abcd  ", "x".repeat(200), "diseno", Prioridad.Alta).valido)
        assertNotNull(ValidarFormulario.validar("a".repeat(81), "", "diseno", Prioridad.Alta).titulo)
        assertNotNull(ValidarFormulario.validar("abcd", "x".repeat(201), "diseno", Prioridad.Alta).descripcion)
    }
    @Test fun seleccionObligatoriaYCanonica() {
        val errores = ValidarFormulario.validar("abcd", "", "intrusa", null)
        assertFalse(errores.valido); assertNotNull(errores.categoria); assertNotNull(errores.prioridad)
    }
    @Test fun repositorioGuardaYConsultaPorId() = runTest(dispatcher) {
        val repo = InMemoryRecordatorioRepository(emptyList(), 10)
        val r = DatosSimulados.recordatorios.first()
        repo.guardar(r); assertEquals(r, repo.obtenerPorId(r.id)); assertNull(repo.obtenerPorId("desconocido"))
        assertEquals(listOf(r), repo.obtenerTodos())
        try { repo.guardar(r); fail("Debe rechazar identificadores repetidos") } catch (esperado: IllegalArgumentException) { /* correcto */ }
    }
    @Test fun listadoCargaContenidoVacioErrorYReintento() = runTest(dispatcher) {
        val vm = ListadoViewModel(InMemoryRecordatorioRepository(latenciaMs = 20))
        assertEquals(ListadoUiState.Cargando, vm.uiState.value)
        advanceUntilIdle(); assertTrue(vm.uiState.value is ListadoUiState.Contenido)
        vm.cargar(Escenario.VACIO); advanceUntilIdle(); assertEquals(ListadoUiState.Vacio, vm.uiState.value)
        vm.cargar(Escenario.ERROR); advanceUntilIdle(); assertTrue(vm.uiState.value is ListadoUiState.Error)
        vm.cargar(); advanceUntilIdle(); assertTrue(vm.uiState.value is ListadoUiState.Contenido)
    }
    @Test fun ultimaCargaCancelaResultadosObsoletos() = runTest(dispatcher) {
        val vm = ListadoViewModel(InMemoryRecordatorioRepository(latenciaMs = 100))
        runCurrent(); vm.cargar(Escenario.VACIO); advanceUntilIdle()
        assertEquals(ListadoUiState.Vacio, vm.uiState.value)
        vm.cargar(Escenario.CARGA); advanceUntilIdle(); assertEquals(ListadoUiState.Cargando, vm.uiState.value)
        vm.cargar(); advanceUntilIdle(); assertTrue(vm.uiState.value is ListadoUiState.Contenido)
    }
    @Test fun listadoRealSinRegistros() = runTest(dispatcher) {
        val vm = ListadoViewModel(InMemoryRecordatorioRepository(emptyList(), 0))
        advanceUntilIdle(); assertEquals(ListadoUiState.Vacio, vm.uiState.value)
    }
    @Test fun formularioInvalidoNoGuarda() = runTest(dispatcher) {
        val repo = InMemoryRecordatorioRepository(emptyList(), 0); val vm = CreacionViewModel(repo)
        vm.evento(EventoFormulario.Guardar); advanceUntilIdle()
        assertFalse(vm.uiState.value.puedeGuardar); assertTrue(repo.obtenerTodos().isEmpty())
    }
    @Test fun guardadoAsincronoSinDuplicadosYConTituloLimpio() = runTest(dispatcher) {
        val repo = InMemoryRecordatorioRepository(emptyList(), 800); val vm = CreacionViewModel(repo)
        completar(vm); assertTrue(vm.uiState.value.puedeGuardar)
        vm.evento(EventoFormulario.Guardar); vm.evento(EventoFormulario.Guardar)
        assertEquals(Envio.Guardando, vm.uiState.value.envio); assertFalse(vm.uiState.value.puedeGuardar)
        vm.evento(EventoFormulario.Titulo("No debe cambiar")); assertEquals("  Preparar stencil  ", vm.uiState.value.titulo)
        advanceUntilIdle(); assertTrue(vm.uiState.value.envio is Envio.Exito)
        val registros = repo.obtenerTodos(); assertEquals(1, registros.size); assertEquals("Preparar stencil", registros.single().titulo)
        assertEquals(Estado.Pendiente, registros.single().estado)
    }
    @Test fun errorConservaBorradorYPermiteReintentar() = runTest(dispatcher) {
        val repo = InMemoryRecordatorioRepository(emptyList(), 0); val vm = CreacionViewModel(repo)
        completar(vm); vm.evento(EventoFormulario.SimularError(true)); vm.evento(EventoFormulario.Guardar)
        advanceUntilIdle(); assertTrue(vm.uiState.value.envio is Envio.Error)
        assertEquals("  Preparar stencil  ", vm.uiState.value.titulo); assertTrue(repo.obtenerTodos().isEmpty())
        vm.evento(EventoFormulario.SimularError(false)); vm.evento(EventoFormulario.Guardar)
        advanceUntilIdle(); assertTrue(vm.uiState.value.envio is Envio.Exito); assertEquals(1, repo.obtenerTodos().size)
    }
    @Test fun cancelarViewModelCancelaGuardadoPendiente() = runTest(dispatcher) {
        val repo = InMemoryRecordatorioRepository(emptyList(), 800)
        val store = ViewModelStore(); val vm = ViewModelProvider(store, fabrica { CreacionViewModel(repo) })[CreacionViewModel::class.java]
        completar(vm); vm.evento(EventoFormulario.Guardar); runCurrent(); store.clear(); advanceUntilIdle()
        assertTrue(repo.obtenerTodos().isEmpty())
    }
    @Test fun detalleResuelveIdentificadorYNoEncontrado() = runTest(dispatcher) {
        val repo = InMemoryRecordatorioRepository(latenciaMs = 10)
        val vm = DetalleViewModel(repo, "1"); assertEquals(DetalleUiState.Cargando, vm.uiState.value)
        advanceUntilIdle(); assertEquals("1", (vm.uiState.value as DetalleUiState.Contenido).registro.id)
        val inexistente = DetalleViewModel(repo, "inexistente"); advanceUntilIdle()
        assertEquals(DetalleUiState.NoEncontrado, inexistente.uiState.value)
    }
}
