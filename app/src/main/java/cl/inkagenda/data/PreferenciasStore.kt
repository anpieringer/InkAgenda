package cl.inkagenda.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import cl.inkagenda.model.*
import java.io.IOException
import kotlinx.coroutines.flow.*

val Context.inkPreferencias: DataStore<Preferences> by preferencesDataStore(
    name = "inkagenda_preferencias",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)
class PreferenciasStore(private val store: DataStore<Preferences>) {
    companion object {
        val TEMA = stringPreferencesKey("tema")
        val COMPLETADOS = booleanPreferencesKey("mostrar_completados")
        val ORDEN = stringPreferencesKey("orden")
        fun decodificar(p: Preferences) = Preferencias(
            tema = Tema.entries.find { it.name == p[TEMA] } ?: Tema.OSCURO,
            mostrarCompletados = p[COMPLETADOS] ?: true,
            orden = Orden.entries.find { it.name == p[ORDEN] } ?: Orden.FECHA
        )
    }
    val preferencias: Flow<Preferencias> = store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }.map(::decodificar)
    suspend fun guardar(p: Preferencias) {
        store.edit { it[TEMA] = p.tema.name; it[COMPLETADOS] = p.mostrarCompletados; it[ORDEN] = p.orden.name }
    }
}
