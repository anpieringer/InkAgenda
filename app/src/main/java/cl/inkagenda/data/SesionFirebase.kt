package cl.inkagenda.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.tasks.await

data class Cuenta(val uid: String, val correo: String, val generacion: Long)
class SesionFirebase(val auth: FirebaseAuth) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var generacion = 0L
    private val _cuenta = MutableStateFlow<Cuenta?>(null)
    val cuenta = _cuenta.asStateFlow()
    private val _ocupado = MutableStateFlow(false)
    val ocupado = _ocupado.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    init {
        auth.addAuthStateListener { actualizar(it.currentUser) }
        actualizar(auth.currentUser)
    }
    private fun actualizar(u: FirebaseUser?) {
        if (_cuenta.value?.uid != u?.uid || (u != null && _cuenta.value == null)) {
            generacion++
            _cuenta.value = u?.let { Cuenta(it.uid, it.email.orEmpty(), generacion) }
        }
    }
    fun autenticar(correo: String, clave: String, registrar: Boolean) {
        if (_ocupado.value) return
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(correo.trim()).matches() || clave.length < 6) {
            _error.value = "Ingresa un correo válido y una contraseña de al menos 6 caracteres."; return
        }
        _ocupado.value = true; _error.value = null
        scope.launch {
            try {
                if (registrar) auth.createUserWithEmailAndPassword(correo.trim(), clave).await()
                else auth.signInWithEmailAndPassword(correo.trim(), clave).await()
                actualizar(auth.currentUser)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _error.value = when (e) {
                is FirebaseNetworkException -> "No hay conexión. Conéctate para iniciar sesión o registrarte."
                is FirebaseAuthUserCollisionException -> "Ese correo ya tiene una cuenta. Inicia sesión."
                is FirebaseAuthWeakPasswordException -> "La contraseña no cumple los requisitos de seguridad."
                else -> "No pudimos autenticarte. Revisa tus datos e inténtalo nuevamente."
            } } finally { _ocupado.value = false }
        }
    }
    fun cerrar() { _cuenta.value = null; generacion++; auth.signOut(); _error.value = null }
    fun validarSesion() {
        val usuario = auth.currentUser ?: return
        scope.launch {
            try { usuario.reload().await() }
            catch (e: FirebaseAuthInvalidUserException) { if (auth.currentUser?.uid == usuario.uid) { cerrar(); _error.value = "La sesión expiró o fue revocada. Vuelve a iniciar sesión." } }
            catch (e: FirebaseAuthInvalidCredentialsException) { if (auth.currentUser?.uid == usuario.uid) cerrar() }
            catch (e: FirebaseNetworkException) { /* Sin red: el SDK conserva la sesión y Room permite trabajar. */ }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { /* Se reintentará al volver a primer plano. */ }
        }
    }
}
