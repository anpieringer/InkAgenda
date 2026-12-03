package cl.inkagenda.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cl.inkagenda.data.DatosSimulados
import cl.inkagenda.model.*

private val Fondo = Color(0xFF13151A)
private val Acento = Color(0xFFD9F279)
@Composable
fun InkAgenda() {
    var filtro by rememberSaveable { mutableStateOf("Todos") }
    var soloAlta by rememberSaveable { mutableStateOf(false) }
    val estado = when (filtro) {
        "Pendientes" -> Estado.Pendiente
        "En proceso" -> Estado.EnProceso
        "Listos" -> Estado.Completado
        else -> null
    }
    val lista = DatosSimulados.filtrar(estado, if (soloAlta) Prioridad.Alta else null)
    val pantalla: EstadoPantalla = if (lista.isEmpty()) EstadoPantalla.Vacio else EstadoPantalla.Contenido(lista)
    MaterialTheme(colorScheme = darkColorScheme(primary = Acento, background = Fondo, surface = Color(0xFF202329))) {
        Scaffold { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp)) {
                item {
                    Text("INK / STUDIO TOOLS", color = Acento, letterSpacing = 3.sp, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))
                    Text("InkAgenda", fontSize = 36.sp, fontWeight = FontWeight.Bold)
                    Text("Tu arte. Cada detalle a tiempo.", color = Color(0xFFB1B5BF), fontSize = 14.sp)
                }
                item {
                    Surface(color = Acento, shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp)) {
                            Text("EN TU MESA DE TRABAJO", color = Fondo, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Spacer(Modifier.height(8.dp))
                            Text("${DatosSimulados.recordatorios.count { it.estado != Estado.Completado }} detalles por resolver", color = Fondo, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                            Text("${DatosSimulados.categorias.size} categorías · ${DatosSimulados.recordatorios.count { it.estado == Estado.Completado }} completado", color = Fondo, fontSize = 13.sp)
                        }
                    }
                }
                item {
                    Text("Recordatorios del estudio", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("Todos", "Pendientes", "En proceso", "Listos")) { opcion ->
                            FilterChip(selected = filtro == opcion, onClick = { filtro = opcion }, label = { Text(opcion) })
                        }
                    }
                    FilterChip(selected = soloAlta, onClick = { soloAlta = !soloAlta }, label = { Text("Solo prioridad alta") })
                    Text("${lista.size} visibles · Datos simulados", color = Color(0xFFB1B5BF), fontSize = 12.sp)
                }
                when (pantalla) {
                    is EstadoPantalla.Contenido -> items(pantalla.recordatorios, key = { it.id }) { Tarjeta(it) }
                    EstadoPantalla.Vacio -> item { Text("No hay recordatorios con estos filtros.", Modifier.padding(vertical = 24.dp)) }
                    EstadoPantalla.Cargando -> item { CircularProgressIndicator() }
                    is EstadoPantalla.Error -> item { Text(pantalla.mensaje) }
                }
                item { Text("ACTIVIDAD 01 / MODO DEMOSTRACIÓN", color = Color(0xFF9096A2), fontSize = 10.sp, letterSpacing = 1.sp) }
            }
        }
    }
}
@Composable
private fun Tarjeta(recordatorio: Recordatorio) {
    val estilo = DatosSimulados.estilos.getValue(recordatorio.categoria)
    Card(shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(estilo.etiqueta.uppercase(), color = Color(estilo.colorArgb), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(recordatorio.hora ?: "Sin horario", color = Color(0xFFB1B5BF), fontSize = 12.sp)
            }
            Text(recordatorio.titulo, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            recordatorio.cliente?.let { Text(it, fontSize = 12.sp, color = Color(0xFFB1B5BF)) }
            recordatorio.notas?.let { Text(it, fontSize = 13.sp, color = Color(0xFFCFD2DA)) }
            Text("Prioridad ${recordatorio.prioridad.etiqueta.lowercase()}   /   ${recordatorio.estado.etiqueta}", color = if (recordatorio.prioridad == Prioridad.Alta) Acento else Color(0xFFB1B5BF), fontSize = 12.sp)
        }
    }
}
