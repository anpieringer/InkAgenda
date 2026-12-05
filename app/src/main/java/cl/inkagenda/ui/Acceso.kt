package cl.inkagenda.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import cl.inkagenda.InkAgendaApplication
import cl.inkagenda.data.programarSincronizacion

@Composable
fun InkAgenda() {
    val app = LocalContext.current.applicationContext as InkAgendaApplication
    val cuenta by app.sesion.cuenta.collectAsStateWithLifecycle()
    val ocupado by app.sesion.ocupado.collectAsStateWithLifecycle()
    val error by app.sesion.error.collectAsStateWithLifecycle()
    MaterialTheme {
        val actual = cuenta
        if (actual == null) PantallaAcceso(ocupado, error, app.sesion::autenticar)
        else key(actual.generacion) {
            val almacen = remember { ViewModelStore() }
            val propietario = remember { object : ViewModelStoreOwner { override val viewModelStore = almacen } }
            DisposableEffect(Unit) { onDispose { almacen.clear() } }
            LaunchedEffect(Unit) {
                app.sesion.validarSesion()
                programarSincronizacion(app, actual.uid, actual.generacion)
            }
            CompositionLocalProvider(LocalViewModelStoreOwner provides propietario) {
                Column(Modifier.fillMaxSize().statusBarsPadding()) {
                    Surface(tonalElevation = 3.dp) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(actual.correo, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = app.sesion::cerrar) { Text("Cerrar sesión") }
                        }
                    }
                    Box(Modifier.weight(1f)) { AgendaAutenticada(app.repositorio(actual)) }
                }
            }
        }
    }
}
@Composable
private fun PantallaAcceso(ocupado: Boolean, error: String?, acceder: (String, String, Boolean) -> Unit) {
    // Nunca rememberSaveable: contraseña sólo en memoria durante este formulario.
    var correo by remember { mutableStateOf("") }
    var clave by remember { mutableStateOf("") }
    var registrar by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Spacer(Modifier.height(40.dp))
            Text("InkAgenda", style = MaterialTheme.typography.headlineLarge)
            Text("Tu arte. Cada detalle a tiempo.")
            Text(if (registrar) "Crea tu cuenta" else "Bienvenido a tu estudio", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(correo, { correo = it }, label = { Text("Correo electrónico") }, enabled = !ocupado, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(clave, { clave = it }, label = { Text("Contraseña") }, visualTransformation = PasswordVisualTransformation(), enabled = !ocupado, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            if (ocupado) { CircularProgressIndicator(); Text("Verificando tu cuenta…") }
            Button(onClick = { acceder(correo, clave, registrar); clave = "" }, enabled = !ocupado, modifier = Modifier.fillMaxWidth()) {
                Text(if (registrar) "Crear cuenta" else "Iniciar sesión")
            }
            TextButton(onClick = { registrar = !registrar; clave = "" }, enabled = !ocupado) {
                Text(if (registrar) "Ya tengo una cuenta" else "Registrarme")
            }
            Text("Tu agenda se guarda por cuenta. Tras iniciar sesión puedes trabajar sin conexión; los cambios se enviarán al reconectar.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
