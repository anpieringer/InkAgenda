package cl.inkagenda

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import cl.inkagenda.ui.InkAgenda

class MainActivity : ComponentActivity() {
    override fun onResume() { super.onResume(); (application as InkAgendaApplication).sesion.validarSesion() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { InkAgenda() }
    }
}
