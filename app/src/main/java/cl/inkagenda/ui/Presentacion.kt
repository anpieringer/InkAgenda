package cl.inkagenda.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cl.inkagenda.data.DatosSimulados
import cl.inkagenda.data.RecordatorioRepository
import cl.inkagenda.model.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ListadoUiState {
    data object Cargando : ListadoUiState
    data object Vacio : ListadoUiState
    data class Contenido(val registros: List<Recordatorio>) : ListadoUiState
    data class Error(val mensaje: String) : ListadoUiState
}
enum class Escenario { DATOS, CARGA, VACIO, ERROR }
class ListadoViewModel(private val repository: RecordatorioRepository) : ViewModel() {
    private val _uiState = MutableStateFlow<ListadoUiState>(ListadoUiState.Cargando)
    val uiState: StateFlow<ListadoUiState> = _uiState.asStateFlow()
    val preferencias = repository.preferencias.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Preferencias())
    val estadoSincronizacion = repository.sincronizacion.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EstadoSync.Inactivo)
    private val _errorPreferencias = MutableStateFlow<String?>(null)
    val errorPreferencias = _errorPreferencias.asStateFlow()
    fun guardarPreferencias(p: Preferencias) { viewModelScope.launch {
        try { repository.cambiarPreferencias(p); _errorPreferencias.value = null }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { _errorPreferencias.value = "No se pudo guardar la configuración. Reintenta." }
    } }
    fun sincronizar() { viewModelScope.launch { repository.sincronizar() } }
    private var operacion: Job? = null
    init { cargar() }
    fun cargar(escenario: Escenario = Escenario.DATOS) {
        operacion?.cancel()
        _uiState.update { ListadoUiState.Cargando }
        operacion = viewModelScope.launch {
            try {
                when (escenario) {
                    Escenario.CARGA -> Unit // Carga sostenida, cancelable desde el panel de pruebas.
                    Escenario.VACIO -> { delay(500); _uiState.update { ListadoUiState.Vacio } }
                    Escenario.ERROR -> { delay(500); _uiState.update { ListadoUiState.Error("No pudimos cargar los recordatorios. Inténtalo otra vez.") } }
                    Escenario.DATOS -> {
                        repository.observarTodos().collect { registros ->
                            _uiState.update { if (registros.isEmpty()) ListadoUiState.Vacio else ListadoUiState.Contenido(registros) }
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _uiState.update { ListadoUiState.Error("No pudimos cargar los recordatorios. Inténtalo otra vez.") } }
        }
    }
}

data class ErroresFormulario(
    val titulo: String? = null,
    val descripcion: String? = null,
    val categoria: String? = null,
    val prioridad: String? = null
) { val valido: Boolean get() = listOf(titulo, descripcion, categoria, prioridad).all { it == null } }
object ValidarFormulario {
    fun validar(titulo: String, descripcion: String, categoriaId: String?, prioridad: Prioridad?): ErroresFormulario = ErroresFormulario(
        titulo = when { titulo.trim().length < 4 -> "Escribe al menos 4 caracteres, sin contar espacios al inicio o al final."
            titulo.trim().length > 80 -> "El título admite hasta 80 caracteres."; else -> null },
        descripcion = if (descripcion.length > 200) "La descripción admite hasta 200 caracteres." else null,
        categoria = if (DatosSimulados.categorias.none { it.id == categoriaId }) "Selecciona una categoría de la lista." else null,
        prioridad = if (prioridad == null) "Selecciona una prioridad." else null
    )
}
sealed interface Envio {
    data object Inactivo : Envio
    data object Guardando : Envio
    data class Exito(val id: String) : Envio
    data class Error(val mensaje: String) : Envio
}
data class CreacionUiState(
    val titulo: String = "",
    val descripcion: String = "",
    val categoriaId: String? = null,
    val prioridad: Prioridad? = null,
    val errores: ErroresFormulario = ValidarFormulario.validar("", "", null, null),
    val envio: Envio = Envio.Inactivo,
    val simularError: Boolean = false,
    val estado: Estado = Estado.Pendiente,
    val bloqueado: Boolean = false
) {
    val editable: Boolean get() = !bloqueado && envio !is Envio.Guardando && envio !is Envio.Exito
    val puedeGuardar: Boolean get() = errores.valido && editable
}
sealed interface EventoFormulario {
    data class Titulo(val valor: String) : EventoFormulario
    data class Descripcion(val valor: String) : EventoFormulario
    data class Categoria(val id: String) : EventoFormulario
    data class PrioridadSeleccionada(val valor: Prioridad) : EventoFormulario
    data class EstadoSeleccionado(val valor: Estado) : EventoFormulario
    data class SimularError(val activo: Boolean) : EventoFormulario
    data object Guardar : EventoFormulario
}
class CreacionViewModel(private val repository: RecordatorioRepository, private val editarId: String? = null) : ViewModel() {
    private val _uiState = MutableStateFlow(CreacionUiState())
    val uiState: StateFlow<CreacionUiState> = _uiState.asStateFlow()
    private var original: Recordatorio? = null
    init {
        if (editarId != null) {
            _uiState.value = CreacionUiState(bloqueado = true)
            viewModelScope.launch {
                try {
                    val r = requireNotNull(repository.obtenerPorId(editarId))
                    original = r
                    _uiState.value = CreacionUiState(r.titulo, r.notas.orEmpty(), r.categoria.id, r.prioridad,
                        ValidarFormulario.validar(r.titulo, r.notas.orEmpty(), r.categoria.id, r.prioridad), estado = r.estado)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { _uiState.update { it.copy(envio = Envio.Error("No pudimos abrir el registro para editarlo. Vuelve al listado y reintenta.")) } }
            }
        }
    }
    fun evento(evento: EventoFormulario) {
        if (evento == EventoFormulario.Guardar) { guardar(); return }
        _uiState.update { anterior ->
            if (!anterior.editable) anterior else {
                val nuevo = when (evento) {
                    is EventoFormulario.Titulo -> anterior.copy(titulo = evento.valor)
                    is EventoFormulario.Descripcion -> anterior.copy(descripcion = evento.valor)
                    is EventoFormulario.Categoria -> anterior.copy(categoriaId = evento.id)
                    is EventoFormulario.PrioridadSeleccionada -> anterior.copy(prioridad = evento.valor)
                    is EventoFormulario.EstadoSeleccionado -> anterior.copy(estado = evento.valor)
                    is EventoFormulario.SimularError -> anterior.copy(simularError = evento.activo)
                    EventoFormulario.Guardar -> anterior
                }
                nuevo.copy(errores = ValidarFormulario.validar(nuevo.titulo, nuevo.descripcion, nuevo.categoriaId, nuevo.prioridad), envio = Envio.Inactivo)
            }
        }
    }
    private fun guardar() {
        val datos = _uiState.value
        if (!datos.puedeGuardar) return
        _uiState.update { it.copy(envio = Envio.Guardando) }
        viewModelScope.launch {
            try {
                if (datos.simularError) { delay(800); error("Fallo simulado") }
                val registro = original?.copy(titulo = datos.titulo.trim(), notas = datos.descripcion.trim().ifBlank { null },
                    categoria = DatosSimulados.categorias.first { it.id == datos.categoriaId }, prioridad = requireNotNull(datos.prioridad), estado = datos.estado) ?: Recordatorio(
                    id = UUID.randomUUID().toString(), titulo = datos.titulo.trim(),
                    categoria = DatosSimulados.categorias.first { it.id == datos.categoriaId },
                    prioridad = requireNotNull(datos.prioridad), notas = datos.descripcion.trim().ifBlank { null }, estado = datos.estado
                )
                if (original == null) repository.guardar(registro) else repository.actualizar(registro)
                _uiState.update { it.copy(envio = Envio.Exito(registro.id)) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _uiState.update { it.copy(envio = Envio.Error("No se guardó el recordatorio. Tus datos siguen aquí; puedes volver a intentarlo.")) } }
        }
    }
}
sealed interface DetalleUiState {
    data object Cargando : DetalleUiState
    data class Contenido(val registro: Recordatorio) : DetalleUiState
    data object Eliminado : DetalleUiState
    data object NoEncontrado : DetalleUiState
    data class Error(val mensaje: String) : DetalleUiState
}
class DetalleViewModel(private val repository: RecordatorioRepository, private val id: String) : ViewModel() {
    private val _uiState = MutableStateFlow<DetalleUiState>(DetalleUiState.Cargando)
    val uiState: StateFlow<DetalleUiState> = _uiState.asStateFlow()
    private var eliminando = false
    fun eliminar() {
        if (eliminando) return
        eliminando = true
        viewModelScope.launch {
            try { repository.eliminar(id); _uiState.value = DetalleUiState.Eliminado }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { eliminando = false; _uiState.value = DetalleUiState.Error("No se pudo eliminar. El registro sigue guardado; reintenta.") }
        }
    }
    private var operacion: Job? = null
    init { cargar() }
    fun cargar() {
        operacion?.cancel()
        _uiState.update { DetalleUiState.Cargando }
        operacion = viewModelScope.launch {
            try {
                repository.observarPorId(id).collect { registro ->
                    _uiState.update { if (registro == null) { if (eliminando) DetalleUiState.Eliminado else DetalleUiState.NoEncontrado } else DetalleUiState.Contenido(registro) }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _uiState.update { DetalleUiState.Error("No pudimos abrir este recordatorio.") } }
        }
    }
}
fun <T : ViewModel> fabrica(crear: () -> T): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <V : ViewModel> create(modelClass: Class<V>): V = crear() as V
}
