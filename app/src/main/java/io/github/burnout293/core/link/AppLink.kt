package io.github.burnout293.core.link

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.os.BundleCompat

/** What an app of the family lets Sindry Core ask: see docs/CONTRAT.md. Everything here is called outside the main thread. */
abstract class AppLink : ContentProvider() {
    /** What closing the app now would cut, in a short sentence; null when nothing. */
    protected abstract fun busy(): String?

    /** The state of the app, "Name: value". Never anything personal: it is made to be copied elsewhere. */
    protected open fun lines(): List<String> = emptyList()

    /** The settings, without any password, key or token. */
    protected abstract fun export(): String

    /** False, and nothing changed, when the text is not a backup of this app. */
    protected abstract fun restore(text: String): Boolean

    final override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        // call() is not covered by a read permission alone: checked here whatever the manifest says.
        if (context?.checkCallingOrSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) throw SecurityException("Not an app of the family")
        return try {
            answer(method, extras)
        } catch (e: Exception) {
            Log.w("AppLink", "$method failed", e)
            no("L’appli n’a pas pu répondre.")
        }
    }

    private fun answer(method: String, extras: Bundle?): Bundle = when (method) {
        "hello" -> yes().apply {
            putInt("contract", CONTRACT)
            putStringArray("methods", METHODS)
        }
        "may_install" -> busy()?.let(::no) ?: yes()
        "status" -> yes().apply {
            putStringArray("lines", lines().toTypedArray())
            putString("crashes", Crashes.read(context!!))
        }
        "clear_crashes" -> yes().also { Crashes.clear(context!!) }
        "export" -> {
            ParcelFileDescriptor.AutoCloseOutputStream(file(extras)).use { it.write(export().encodeToByteArray()) }
            yes()
        }
        "restore" -> if (restore(ParcelFileDescriptor.AutoCloseInputStream(file(extras)).use { it.readBytes().decodeToString() })) yes() else no("Ce fichier ne va pas à cette appli.")
        else -> no("Cette version ne sait pas faire ça.")
    }

    private fun file(extras: Bundle?) = requireNotNull(extras?.let { BundleCompat.getParcelable(it, "file", ParcelFileDescriptor::class.java) })

    private fun yes() = Bundle().apply { putBoolean("ok", true) }

    private fun no(why: String) = Bundle().apply {
        putBoolean("ok", false)
        putString("message", why)
    }

    final override fun onCreate() = true
    final override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor? = null
    final override fun getType(uri: Uri): String? = null
    final override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    final override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    final override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        const val PERMISSION = "io.github.burnout293.CORE"
        const val CONTRACT = 1
        private val METHODS = arrayOf("hello", "may_install", "status", "clear_crashes", "export", "restore")
    }
}
