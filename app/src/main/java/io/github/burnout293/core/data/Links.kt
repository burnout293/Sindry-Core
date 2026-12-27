package io.github.burnout293.core.data

import android.content.Context
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import io.github.burnout293.core.link.AppLink
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException

data class Crash(val time: Long, val version: String, val android: Int, val trace: String)

/** What an app says of itself; [known] is false when its version does not speak with Core yet. */
data class Report(val known: Boolean, val lines: List<String> = emptyList(), val crashes: List<Crash> = emptyList())

/** Speaks with the other apps, as docs/CONTRAT.md says. */
class Links(private val context: Context, private val scope: CoroutineScope) {
    sealed interface Answer {
        /** No contact: not there, or too old. */
        data object None : Answer
        data class No(val why: String) : Answer
        data class Yes(val bundle: Bundle) : Answer
    }

    /** An app that does not answer must not hold this one: it is left behind after [wait]. */
    private suspend fun ask(member: Member, method: String, extras: Bundle? = null, wait: Long = 10_000): Answer {
        val asked = scope.async(Dispatchers.IO) {
            try {
                // Unstable: Core must survive if the app stops in the middle.
                context.contentResolver.acquireUnstableContentProviderClient("${pkg(member)}.core")?.use { it.call(method, null, extras) }
            } catch (e: Exception) {
                Log.i("Links", "${member.id} does not answer $method: $e")
                null
            }
        }
        val answer = withTimeoutOrNull(wait) { asked.await() } ?: return Answer.None
        return if (answer.getBoolean("ok")) Answer.Yes(answer) else Answer.No(answer.getString("message") ?: "L’appli a refusé.")
    }

    fun pkg(member: Member) = if (member == Member.CORE) context.packageName else member.pkg

    suspend fun mayInstall(member: Member): Answer = ask(member, "may_install")

    suspend fun report(member: Member): Report {
        val answer = (ask(member, "status") as? Answer.Yes)?.bundle ?: return Report(false)
        return Report(true, answer.getStringArray("lines").orEmpty().toList(), crashes(answer.getString("crashes")))
    }

    suspend fun clear(member: Member) = ask(member, "clear_crashes")

    /** The settings of the app, or null. */
    suspend fun export(member: Member): String? = withFile { file ->
        val target = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
        val answer = target.use { ask(member, "export", Bundle().apply { putParcelable("file", it) }, LONG) }
        if (answer is Answer.Yes && file.length() <= AppLink.MOST) file.readText() else null
    }

    suspend fun restore(member: Member, settings: String): Answer = withFile { file ->
        file.writeText(settings)
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { ask(member, "restore", Bundle().apply { putParcelable("file", it) }, LONG) }
    }

    private suspend fun <T> withFile(use: suspend (File) -> T): T = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "link-${UUID.randomUUID()}")
        try {
            use(file)
        } finally {
            file.delete()
        }
    }

    companion object {
        private const val LONG = 30_000L

        internal fun crashes(text: String?): List<Crash> = try {
            val all = JSONArray(text ?: "[]")
            (0 until all.length()).map { all.getJSONObject(it).run { Crash(getLong("time"), getString("version"), getInt("android"), getString("trace")) } }
        } catch (_: JSONException) {
            emptyList()
        }
    }
}
