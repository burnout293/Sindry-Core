package io.github.burnout293.core.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import io.github.burnout293.core.CoreApp
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.data.Backup
import io.github.burnout293.core.data.Links
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.link.AppLink
import io.github.burnout293.core.link.AppLink.Companion.text
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the buttons do. */
class Runner(private val activity: MainActivity, private val app: CoreApp, private val shell: Shell) {
    private val fleet = app.fleet

    /** Asked for before Android allowed Core to install: goes on by itself afterwards. */
    private var waiting: (() -> Unit)? = null

    /** What the last backup or restoration could not do. */
    var report by mutableStateOf<List<String>>(emptyList())
        private set
    var saving by mutableStateOf(false)
        private set

    private fun start(intent: Intent) = try {
        activity.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Log.w("Runner", "Nothing opens $intent", e)
        shell.say("Ce téléphone n’a pas cette page.")
    }

    fun open(member: Member) {
        val intent = activity.packageManager.getLaunchIntentForPackage(member.pkg) ?: return shell.say("${member.title} ne peut pas s’ouvrir.")
        start(intent)
    }

    fun properties(member: Member) = start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${app.links.pkg(member)}".toUri()))

    fun install(member: Member) {
        if (member.light && fleet.state.value.ship(member).installed == null) shell.show(Sheet.Edition(member)) else allowed { fleet.installNow(member) }
    }

    fun install(member: Member, light: Boolean) {
        shell.closeSheet()
        allowed { fleet.installNow(member, light) }
    }

    fun confirm() = fleet.confirm()

    fun stop(member: Member) {
        if (!fleet.stop(member)) shell.say("${member.title} est déjà en train de s’installer.")
    }

    fun stopAll() {
        val left = fleet.stopAll()
        shell.say(if (left == null) "Tout est arrêté" else "${left.short} finit de s’installer, le reste est arrêté.")
    }

    fun installAll() = allowed { fleet.installAll() }

    private fun allowed(then: () -> Unit) {
        if (fleet.allowed) return then()
        waiting = then
        shell.show(Sheet.Agree)
    }

    fun agree() = start(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${activity.packageName}".toUri()))

    /** Back from Android's settings. */
    fun returned() {
        if (!fleet.allowed) return
        val then = waiting ?: return
        waiting = null
        shell.sheets.remove(Sheet.Agree)
        then()
    }

    /** The user closed the explanation. */
    fun forget() {
        waiting = null
    }

    fun notifications() = start(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName))

    fun addTile() {
        if (Build.VERSION.SDK_INT < 33) return shell.say("Ouvre le volet, touche le crayon, puis glisse « MàJ Sindry ».")
        app.tiles.ask(activity) { added -> if (added) app.tiles.mark(true) else shell.say("Ouvre le volet, touche le crayon, puis glisse « MàJ Sindry ».") }
    }

    fun visit(page: String) {
        shell.home()
        when (page) {
            MainActivity.ALL -> if (fleet.state.value.late.isNotEmpty()) installAll()
            MainActivity.CONFIRM -> fleet.confirm()
        }
    }

    // One file for the settings of all the apps

    fun save(target: Uri) = work {
        val now = fleet.state.value
        val parts = LinkedHashMap<Member, Backup.Part>()
        val missing = mutableListOf<String>()
        Member.entries.forEach { member ->
            val version = now.ship(member).installed ?: return@forEach
            val settings = app.links.export(member)
            if (settings != null) parts[member] = Backup.Part(version, settings) else missing += "${member.short} : pas de sauvegarde possible avec la version $version."
        }
        val written = withContext(Dispatchers.IO) {
            try {
                // "wt": what the file held before must not stay at its end.
                activity.contentResolver.openOutputStream(target, "wt")?.use { it.write(Backup(parts).toJson(LocalDate.now()).encodeToByteArray()) } != null
            } catch (e: IOException) {
                Log.w("Runner", "Backup not written", e)
                false
            }
        }
        report = if (written) listOf("Dans le fichier : ${parts.keys.joinToString { it.short }}.") + missing else listOf("Le fichier n’a pas pu être écrit.")
    }

    /** Reads the file, then asks before anything is replaced. */
    fun choose(source: Uri) = work {
        val text = withContext(Dispatchers.IO) {
            try {
                activity.contentResolver.openInputStream(source)?.use { it.text(MOST_ALL) }
            } catch (e: IOException) {
                Log.w("Runner", "Backup not read", e)
                null
            }
        }
        val backup = text?.let(Backup::read)
        if (backup == null) report = listOf("Ce fichier n’est pas une sauvegarde Sindry.") else shell.show(Sheet.Restore(backup))
    }

    fun restore(backup: Backup) {
        shell.closeSheet()
        work {
            report = backup.parts.map { (member, part) ->
                if (fleet.state.value.ship(member).installed == null) "${member.short} : pas installée, laissée de côté."
                else when (val answer = app.links.restore(member, part.settings)) {
                    is Links.Answer.Yes -> "${member.short} : réglages remis."
                    is Links.Answer.No -> "${member.short} : ${answer.why}"
                    Links.Answer.None -> "${member.short} : sa version ne sait pas encore recevoir de sauvegarde."
                }
            }
        }
    }

    fun web(address: String) = start(Intent(Intent.ACTION_VIEW, address.toUri()))

    private fun work(what: suspend () -> Unit) {
        if (saving) return
        saving = true
        report = emptyList()
        app.scope.launch {
            try {
                what()
            } finally {
                saving = false
            }
        }
    }

    fun copy(text: String) {
        val clip = ClipData.newPlainText("Diagnostic Sindry", text)
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        // Android 13 says it by itself.
        if (Build.VERSION.SDK_INT < 33) shell.say("Rapport copié")
    }

    private companion object {
        /** The longest backup read: one part for each app. */
        val MOST_ALL = AppLink.MOST * Member.entries.size
    }
}
