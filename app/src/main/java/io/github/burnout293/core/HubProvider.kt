package io.github.burnout293.core

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import io.github.burnout293.core.data.LookStyle
import io.github.burnout293.core.link.AppLink

/** What the other apps ask Core: whether it takes care of their updates, and the look they share. */
class HubProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = context!!
        if (!AppLink.family(context)) throw SecurityException("Not an app of the family")
        val config = (context.applicationContext as CoreApp).store.config.value
        val answer = Bundle().apply { putBoolean("ok", true) }
        when (method) {
            // One setting for all the apps. Not before the first start: Core could not announce anything yet, and nobody would.
            "relay" -> answer.putBoolean("on", config.welcomed)
            "style" -> {
                answer.putBoolean("on", config.shared)
                answer.putString("style", config.style.name)
                if (config.style == LookStyle.WALLPAPER) config.color?.let { answer.putInt("color", it) }
            }
            else -> {
                answer.putBoolean("ok", false)
                answer.putString("message", "Cette version de Core ne sait pas faire ça.")
            }
        }
        return answer
    }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}
