package io.github.burnout293.core.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

enum class LookStyle(val label: String) { GLASS("Verre flouté"), INK("Encre"), WALLPAPER("Couleurs du fond") }

enum class UpdateMode(val label: String) { AUTO("Automatique"), TELL("Prévenir"), OFF("Ne rien faire") }

@Serializable
data class Config(
    val mode: UpdateMode = UpdateMode.TELL,
    /** Mobile data may be used, in [UpdateMode.AUTO]. */
    val mobile: Boolean = false,
    val style: LookStyle = LookStyle.GLASS,
    /** In the place of the colour of the wallpaper. */
    val color: Int? = null,
    /** The other apps take this look too. */
    val shared: Boolean = false,
    val welcomed: Boolean = false,
)

class Store(context: Context) {
    private val notes = context.getSharedPreferences("config", Context.MODE_PRIVATE)
    private val _config = MutableStateFlow(notes.getString("config", null)?.let(::read) ?: Config())
    val config: StateFlow<Config> = _config.asStateFlow()

    @Synchronized
    fun edit(change: (Config) -> Config) {
        _config.value = change(_config.value)
        notes.edit { putString("config", export()) }
    }

    fun export(): String = json.encodeToString(Config.serializer(), config.value)

    fun restore(text: String): Boolean {
        // Every setting has a default: any other JSON would pass for a backup, and put them all back.
        val names = runCatching { json.parseToJsonElement(text).jsonObject.keys }.getOrNull() ?: return false
        if (names.none { it in OWN }) return false
        val read = read(text) ?: return false
        edit { read.copy(welcomed = it.welcomed) }
        return true
    }

    private fun read(text: String): Config? = try {
        json.decodeFromString(Config.serializer(), text)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        val OWN = setOf("mode", "mobile", "style", "color", "shared")
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    }
}
