package cl.inkagenda.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import cl.inkagenda.InkAgendaApplication
import cl.inkagenda.data.DatosSimulados
import cl.inkagenda.model.*

private val Fondo = Color(0xFF13151A)
private val Acento = Color(0xFFD9F279)
object Rutas {
    const val LISTADO = "listado"
    const val CREAR = "crear"
    const val DETALLE = "detalle/{id}"
    fun detalle(id: String) = "detalle/${Uri.encode(id)}"
}
@Composable
fun InkAgenda() {
    val repo = (LocalContext.current.applicationContext as InkAgendaApplication).repository
    val listado: ListadoViewModel = viewModel(factory = fabrica { ListadoViewModel(repo) })
    val nav = rememberNavController()
    MaterialTheme(colorScheme = darkColorScheme(primary = Acento, onPrimary = Fondo, background = Fondo, surface = Color(0xFF202329))) {
        NavHost(nav, startDestination = Rutas.LISTADO) {
            composable(Rutas.LISTADO) {
                val estado by listado.uiState.collectAsStateWithLifecycle()
                PantallaListado(estado, { nav.navigate(Rutas.CREAR) }, { nav.navigate(Rutas.detalle(it)) }, { listado.cargar() }, listado::cargar)
            }
            composable(Rutas.CREAR) {
                val vm: CreacionViewModel = viewModel(factory = fabrica { CreacionViewModel(repo) })
                val estado by vm.uiState.collectAsStateWithLifecycle()
                val exito = estado.envio as? Envio.Exito
                LaunchedEffect(exito?.id) { if (exito != null) { listado.cargar(); nav.popBackStack() } }
                PantallaCreacion(estado, vm::evento, { vm.evento(EventoFormulario.Guardar) }, { nav.popBackStack() })
            }
            composable(Rutas.DETALLE, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entrada ->
                val vm: DetalleViewModel = viewModel(factory = fabrica { DetalleViewModel(repo, requireNotNull(entrada.arguments?.getString("id"))) })
                val estado by vm.uiState.collectAsStateWithLifecycle()
                PantallaDetalle(estado, { nav.popBackStack() }, vm::cargar)
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaListado(estado: ListadoUiState, onCrearRecordatorio: () -> Unit, onRecordatorioClick: (String) -> Unit,
    onReintentar: () -> Unit, onSimular: (Escenario) -> Unit, modifier: Modifier = Modifier) {
    var pruebas by remember { mutableStateOf(false) }
    Scaffold(modifier, topBar = { TopAppBar(title = { Text("InkAgenda", fontWeight = FontWeight.Bold) },
        actions = { TextButton(onClick = { pruebas = true }) { Text("Pruebas") } }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = onCrearRecordatorio,
            icon = { Text("+", fontSize = 25.sp) }, text = { Text("Crear recordatorio") }) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when (estado) {
                ListadoUiState.Cargando -> EstadoPanel("Preparando tu mesa", "Estamos cargando tus recordatorios.", cargando = true)
                ListadoUiState.Vacio -> EstadoPanel("Tu mesa está despejada", "Todavía no hay recordatorios. Crea el primero para tu estudio.", accion = "Crear recordatorio", onAccion = onCrearRecordatorio)
                is ListadoUiState.Error -> EstadoPanel("No pudimos cargar tu agenda", estado.mensaje, accion = "Reintentar", onAccion = onReintentar, esError = true)
                is ListadoUiState.Contenido -> LazyColumn(Modifier.widthIn(max = 760.dp).fillMaxSize().padding(horizontal = 20.dp),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Text("TU ARTE. CADA DETALLE A TIEMPO.", color = Acento, fontSize = 11.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.height(16.dp))
                        Surface(color = Acento, shape = RoundedCornerShape(22.dp)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                                Text("EN TU MESA DE TRABAJO", color = Fondo, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("${estado.registros.count { it.estado != Estado.Completado }} detalles por resolver", color = Fondo, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                                Text("${estado.registros.size} recordatorios · ${estado.registros.map { it.categoria }.toSet().size} categorías", color = Fondo, fontSize = 13.sp)
                            }
                        }
                        Spacer(Modifier.height(18.dp)); Text("Recordatorios del estudio", style = MaterialTheme.typography.titleLarge)
                    }
                    items(estado.registros, key = { it.id }) { r -> TarjetaRecordatorio(r, { onRecordatorioClick(r.id) }) }
                    item { Text("Los cambios se mantienen durante esta sesión.", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
    if (pruebas) AlertDialog(onDismissRequest = { pruebas = false }, title = { Text("Estados de prueba") },
        text = { Column {
            Text("Elige un estado para comprobar la interfaz. Los datos guardados no se borran.")
            listOf(Escenario.DATOS to "Con datos", Escenario.CARGA to "Carga sostenida", Escenario.VACIO to "Vacío", Escenario.ERROR to "Error").forEach { (tipo, etiqueta) ->
                TextButton(onClick = { onSimular(tipo); pruebas = false }) { Text(etiqueta) }
            }
        } }, confirmButton = { TextButton(onClick = { pruebas = false }) { Text("Cerrar") } })
}
@Composable
fun TarjetaRecordatorio(registro: Recordatorio, onSeleccionar: () -> Unit, modifier: Modifier = Modifier) {
    val estilo = DatosSimulados.estilos.getValue(registro.categoria)
    Card(onClick = onSeleccionar, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(estilo.etiqueta.uppercase(), color = Color(estilo.colorArgb), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(registro.hora ?: "Sin horario", style = MaterialTheme.typography.bodySmall)
            }
            Text(registro.titulo, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            registro.notas?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Text("Prioridad ${registro.prioridad.etiqueta.lowercase()} · ${registro.estado.etiqueta}", color = Acento, style = MaterialTheme.typography.bodySmall)
            Text("Ver detalle →", color = Acento, style = MaterialTheme.typography.labelMedium)
        }
    }
}
@Composable
fun EstadoPanel(titulo: String, mensaje: String, modifier: Modifier = Modifier, cargando: Boolean = false,
    accion: String? = null, onAccion: () -> Unit = {}, esError: Boolean = false) {
    Column(modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp)
        .semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (cargando) { CircularProgressIndicator(Modifier.semantics { contentDescription = "Cargando recordatorios" }); Spacer(Modifier.height(24.dp)) }
        Text(titulo, style = MaterialTheme.typography.headlineSmall, color = if (esError) MaterialTheme.colorScheme.error else Acento)
        Spacer(Modifier.height(12.dp)); Text(mensaje, style = MaterialTheme.typography.bodyLarge)
        if (accion != null) { Spacer(Modifier.height(24.dp)); Button(onClick = onAccion) { Text(accion) } }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaCreacion(estado: CreacionUiState, onEvento: (EventoFormulario) -> Unit, onGuardar: () -> Unit,
    onCancelar: () -> Unit, modifier: Modifier = Modifier) {
    var pruebas by remember { mutableStateOf(false) }
    BackHandler(onBack = onCancelar)
    Scaffold(modifier, topBar = { TopAppBar(title = { Text("Nuevo recordatorio") },
        navigationIcon = { TextButton(onClick = onCancelar) { Text("Volver") } },
        actions = { TextButton(onClick = { pruebas = true }, enabled = estado.editable) { Text("Pruebas") } }) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Un detalle menos en tu cabeza.", color = Acento, style = MaterialTheme.typography.titleMedium)
                CampoFormulario("Título", estado.titulo, { onEvento(EventoFormulario.Titulo(it)) }, estado.errores.titulo, enabled = estado.editable, singleLine = true)
                CampoFormulario("Descripción", estado.descripcion, { onEvento(EventoFormulario.Descripcion(it)) }, estado.errores.descripcion, enabled = estado.editable, ayuda = "${estado.descripcion.length}/200 caracteres")
                SelectorFormulario("Categoría", DatosSimulados.categorias.map { it.id to it.nombre }, estado.categoriaId, { onEvento(EventoFormulario.Categoria(it)) }, estado.errores.categoria, enabled = estado.editable)
                val prioridades = listOf(Prioridad.Alta, Prioridad.Media, Prioridad.Baja)
                SelectorFormulario("Prioridad", prioridades.map { it.etiqueta to it.etiqueta }, estado.prioridad?.etiqueta,
                    { nombre -> onEvento(EventoFormulario.PrioridadSeleccionada(prioridades.first { it.etiqueta == nombre })) }, estado.errores.prioridad, enabled = estado.editable)
                when (val envio = estado.envio) {
                    Envio.Inactivo -> Unit
                    Envio.Guardando -> Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(22.dp)); Text("Guardando recordatorio…")
                    }
                    is Envio.Error -> Text(envio.mensaje, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive; error(envio.mensaje) })
                    is Envio.Exito -> Text("Recordatorio guardado", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                Button(onClick = onGuardar, enabled = estado.puedeGuardar, modifier = Modifier.fillMaxWidth()) {
                    Text(if (estado.envio is Envio.Guardando) "Guardando…" else if (estado.envio is Envio.Error) "Reintentar guardado" else "Guardar recordatorio")
                }
                OutlinedButton(onClick = onCancelar, modifier = Modifier.fillMaxWidth()) { Text("Cancelar") }
                Text("Se creará con estado Pendiente. Los cambios se mantienen durante esta sesión.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    if (pruebas) AlertDialog(onDismissRequest = { pruebas = false }, title = { Text("Prueba de guardado") },
        text = { Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Simular error al guardar", Modifier.weight(1f))
            Switch(checked = estado.simularError, onCheckedChange = { onEvento(EventoFormulario.SimularError(it)) },
                modifier = Modifier.semantics { contentDescription = "Simular error al guardar" })
        } }, confirmButton = { TextButton(onClick = { pruebas = false }) { Text("Listo") } })
}
@Composable
fun CampoFormulario(etiqueta: String, valor: String, onValor: (String) -> Unit, mensajeError: String?, modifier: Modifier = Modifier,
    enabled: Boolean = true, singleLine: Boolean = false, ayuda: String? = null) {
    OutlinedTextField(value = valor, onValueChange = onValor, label = { Text(etiqueta) }, enabled = enabled,
        singleLine = singleLine, minLines = if (singleLine) 1 else 3, isError = mensajeError != null,
        supportingText = { Text(mensajeError ?: ayuda.orEmpty()) },
        modifier = modifier.fillMaxWidth().semantics { if (mensajeError != null) error(mensajeError) })
}
@Composable
fun SelectorFormulario(etiqueta: String, opciones: List<Pair<String, String>>, seleccionado: String?, onSeleccionar: (String) -> Unit,
    mensajeError: String?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Column(modifier.fillMaxWidth().semantics { if (mensajeError != null) error(mensajeError) }) {
        Text(etiqueta, style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(opciones, key = { it.first }) { (id, nombre) ->
                FilterChip(selected = seleccionado == id, onClick = { onSeleccionar(id) }, enabled = enabled,
                    label = { Text(nombre) }, modifier = Modifier.semantics { stateDescription = if (seleccionado == id) "Seleccionada" else "Sin seleccionar" })
            }
        }
        if (mensajeError != null) Text(mensajeError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaDetalle(estado: DetalleUiState, onVolver: () -> Unit, onReintentar: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(modifier, topBar = { TopAppBar(title = { Text("Detalle del recordatorio") },
        navigationIcon = { TextButton(onClick = onVolver) { Text("Volver") } }) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            when (estado) {
                DetalleUiState.Cargando -> EstadoPanel("Abriendo el recordatorio", "Buscando la información de este registro.", cargando = true)
                DetalleUiState.NoEncontrado -> EstadoPanel("Recordatorio no disponible", "El registro ya no está disponible en esta sesión.", accion = "Volver al listado", onAccion = onVolver)
                is DetalleUiState.Error -> EstadoPanel("No pudimos abrir el detalle", estado.mensaje, accion = "Reintentar", onAccion = onReintentar, esError = true)
                is DetalleUiState.Contenido -> {
                    val r = estado.registro
                    Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Text(r.categoria.nombre.uppercase(), color = Acento, fontSize = 12.sp, letterSpacing = 2.sp)
                        Text(r.titulo, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                        Card(shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                DatoDetalle("Descripción", r.notas ?: "Sin descripción"); DatoDetalle("Categoría", r.categoria.nombre)
                                DatoDetalle("Prioridad", r.prioridad.etiqueta); DatoDetalle("Estado", r.estado.etiqueta)
                                DatoDetalle("Cliente", r.cliente ?: "Sin cliente asociado"); DatoDetalle("Hora", r.hora ?: "Sin horario")
                                DatoDetalle("Ubicación", r.ubicacion?.let { "${it.nombre} (${it.latitud}, ${it.longitud})" } ?: "Sin ubicación asociada")
                                DatoDetalle("Aviso", r.avisoMinutosAntes?.let { "$it minutos antes (reservado para una próxima etapa)" } ?: "Sin aviso asociado")
                            }
                        }
                        DatoDetalle("Identificador", r.id)
                        OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) { Text("Volver al listado") }
                    }
                }
            }
        }
    }
}
@Composable
fun DatoDetalle(etiqueta: String, valor: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(etiqueta, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(valor, style = MaterialTheme.typography.bodyLarge)
    }
}
