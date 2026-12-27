package io.github.burnout293.core.link

import android.content.Context
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri

/** What an app of the family asks Sindry Core. Without Core, or without an answer, the app goes on alone. */
object Hub {
    const val CORE = "io.github.burnout293.core"
    const val AUTHORITY = "$CORE.hub"
    val style = "content://$AUTHORITY/style".toUri()

    /** [style]: GLASS, INK or WALLPAPER. [color]: to use in the place of the colour of the wallpaper. */
    data class Common(val style: String, val color: Int?)

    /** Whether Core takes care of the updates of this app. Waits for the answer: not on the main thread. */
    fun relays(context: Context): Boolean = ask(context, "relay")?.getBoolean("on") == true

    /** The look shared by all the apps; null when this one keeps its own. Not on the main thread. */
    fun look(context: Context): Common? {
        val answer = ask(context, "style")?.takeIf { it.getBoolean("on") } ?: return null
        return Common(answer.getString("style") ?: return null, if (answer.containsKey("color")) answer.getInt("color") else null)
    }

    /** Calls [onChange] on the main thread each time the shared look changes. */
    fun watch(context: Context, onChange: () -> Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(self: Boolean) = onChange()
        }
        // Android refuses to watch an app that is not there.
        runCatching { context.contentResolver.registerContentObserver(style, false, observer) }
    }

    private fun ask(context: Context, method: String): Bundle? = runCatching {
        // Unstable: this app must survive if Core stops in the middle.
        context.contentResolver.acquireUnstableContentProviderClient(AUTHORITY)?.use { it.call(method, null, null) }
    }.getOrNull()?.takeIf { it.getBoolean("ok") }
}
