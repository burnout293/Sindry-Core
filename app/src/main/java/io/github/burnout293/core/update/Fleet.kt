package io.github.burnout293.core.update

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Log
import androidx.core.content.edit
import io.github.burnout293.core.data.LIGHT
import io.github.burnout293.core.data.Links
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.data.Store
import io.github.burnout293.core.data.UpdateMode
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.json.JSONException

enum class Step { NONE, QUEUED, LOADING, CHECKING, WAITING, INSTALLING }

/** An app of the family on this phone. */
data class Ship(
    /** Null when it is not installed. */
    val installed: String? = null,
    /** Without what some phones refuse. */
    val light: Boolean = false,
    /** Android lets Core update it without asking. */
    val silent: Boolean = false,
    /** Every version still online, newest first. */
    val releases: List<Release> = emptyList(),
    val step: Step = Step.NONE,
    /** Part of the file already there. */
    val percent: Int = 0,
    /** What came out of the last installation, in a sentence. */
    val message: String? = null,
)

data class FleetState(
    val ships: Map<Member, Ship> = Member.entries.associateWith { Ship() },
    val checking: Boolean = false,
    /** Of the last answer of GitHub. */
    val checked: Long = 0,
    /** Why GitHub did not answer. */
    val problem: String? = null,
) {
    fun ship(member: Member) = ships.getValue(member)
    val busy: Boolean get() = ships.values.any { it.step != Step.NONE }

    /** The version to install, with its file: null when there is none, or when the one in place is as recent. */
    fun next(member: Member, light: Boolean = ship(member).light): Pair<Release, ApkFile>? {
        val ship = ship(member)
        for (release in ship.releases) {
            if (ship.installed != null && !Release.newer(release.version, ship.installed)) return null
            val name = "sindry-${member.id}-${release.version}${if (light) LIGHT else ""}.apk"
            return release to (release.files.find { it.name == name } ?: continue)
        }
        return null
    }

    /** Installed apps with a newer version, in the order to follow. */
    val late: List<Member> get() = Member.entries.filter { ship(it).installed != null && next(it) != null }
}

/** Looks for the versions of all the apps, checks the files and hands them to Android, one after the other. */
class Fleet(
    private val context: Context, private val scope: CoroutineScope, private val store: Store, private val links: Links, private val notices: Notices,
    open: (String) -> HttpURLConnection = { URL(it).openConnection() as HttpURLConnection },
) {
    private val notes = context.getSharedPreferences("fleet", Context.MODE_PRIVATE)
    private val jobs = context.getSystemService(JobScheduler::class.java)
    private val installer get() = context.packageManager.packageInstaller
    private val github = Github("SindryCore", open)
    private val checks = Checks(context.packageManager, context.packageName)
    private val folder = File(context.noBackupFilesDir, "update")
    private val list = File(context.noBackupFilesDir, "releases.json")
    private val looking = Mutex()
    private val installing = Mutex()

    private val _state = MutableStateFlow(FleetState(checked = notes.getLong("checked", 0)))
    val state: StateFlow<FleetState> = _state.asStateFlow()

    /** Between the update of Wallpapers and the one of Core. */
    internal var rest = 12_000L

    /** A screen of Core is shown. */
    var visible = false

    /** What Android was asked, and has not settled yet. */
    private class Pending(val member: Member, val session: Int, val done: CompletableDeferred<Int>, var question: Intent? = null)

    private var pending: Pending? = null

    /** Whether the user let Core install files. Android asks for it once. */
    val allowed: Boolean get() = context.packageManager.canRequestPackageInstalls()

    /** To call when Core starts. */
    fun start() {
        val kept = try {
            JSON.decodeFromString(KEPT, list.readText())
        } catch (_: IOException) {
            emptyMap()
        } catch (_: SerializationException) {
            emptyMap()
        }
        _state.update { now -> now.copy(ships = now.ships.mapValues { (member, ship) -> ship.copy(releases = kept[member.id].orEmpty()) }) }
        // What was under way stopped with Core.
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        look()
        keep(Member.entries.mapNotNull { state.value.next(it)?.second })
        plan()
    }

    /** Reads again what is on the phone. */
    fun look() = _state.update { now ->
        now.copy(ships = now.ships.mapValues { (member, ship) ->
            val info = checks.installed(links.pkg(member))
            val name = info?.versionName?.substringBefore("-debug")
            ship.copy(installed = name?.removeSuffix(LIGHT), light = name?.endsWith(LIGHT) == true, silent = info != null && silent(member))
        })
    }

    private fun silent(member: Member): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        if (member == Member.CORE) return true
        return runCatching { context.packageManager.getInstallSourceInfo(member.pkg).installingPackageName }.getOrNull() == context.packageName
    }

    private fun change(member: Member, change: (Ship) -> Ship) = _state.update { it.copy(ships = it.ships + (member to change(it.ship(member)))) }

    // What runs by itself

    fun plan() {
        val config = store.config.value
        if (config.mode != UpdateMode.AUTO) jobs.cancel(LATER)
        if (config.mode == UpdateMode.OFF) return jobs.cancel(CHECK)
        val network = if (config.mode == UpdateMode.AUTO && !config.mobile) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
        // Planning the same job again would start its day afresh each time Core opens.
        @Suppress("DEPRECATION")
        if (jobs.getPendingJob(CHECK)?.networkType == network) return
        jobs.schedule(job(CHECK).setPeriodic(DAY).setRequiredNetworkType(network).setRequiresBatteryNotLow(true).setPersisted(true).build())
    }

    private fun job(id: Int) = JobInfo.Builder(id, ComponentName(context, FleetWork::class.java))

    internal suspend fun work(id: Int) {
        if (id == NOW) return install(state.value.late, Way.ALL)
        val mode = store.config.value.mode
        if (mode == UpdateMode.OFF) return
        look()
        if (id == CHECK) check()
        tell(if (mode == UpdateMode.AUTO && allowed) alone() else emptySet())
    }

    private val used get() = visible || context.getSystemService(PowerManager::class.java).isInteractive

    /** Installs what needs nobody, when nobody is using the phone. Gives the apps left to the user: they cannot say what they are doing. */
    private suspend fun alone(): Set<Member> {
        val ready = state.value.late.filter { state.value.ship(it).silent && notes.getString("refused-${it.id}", null) != state.value.next(it)?.second?.toString() }
        if (ready.isEmpty()) return emptySet()
        // Downloading does not wait: only closing an app does.
        ready.forEach { member -> installing.withLock { fetch(member, state.value.next(member) ?: return@withLock) } }
        // An app that cannot say what it is doing is not closed behind the user's back. Asking it again later would change nothing.
        val answers = ready.associateWith { free(it) }
        val mute = answers.filterValues { it is Links.Answer.None }.keys
        val free = answers.filterValues { it is Links.Answer.Yes }.keys
        val used = used
        if (if (used) mute.size < ready.size else free.size + mute.size < ready.size) later()
        if (!used) install(free.toList(), Way.ALONE)
        return mute
    }

    /** Core does not ask itself: this very work would make it say no. Only what another order still has to install counts. */
    private suspend fun free(member: Member): Links.Answer = when {
        member != Member.CORE -> links.mayInstall(member)
        state.value.ships.any { (other, ship) -> other != Member.CORE && ship.step != Step.NONE } -> Links.Answer.No("une mise à jour est en cours")
        else -> Links.Answer.Yes(Bundle.EMPTY)
    }

    private fun later() {
        jobs.schedule(job(LATER).setMinimumLatency(QUARTER).setPersisted(true).build())
    }

    /** Once for each set of versions. */
    private fun tell(mute: Set<Member>) {
        val now = state.value
        // In automatic mode, what will install itself is not news.
        val late = now.late.filterNot { store.config.value.mode == UpdateMode.AUTO && allowed && now.ship(it).silent && it !in mute }
        val text = late.joinToString { "${it.short} ${now.next(it)!!.first.version}" }
        if (late.isEmpty()) return notices.forget()
        if (!notices.on || notes.getString("told", null) == text) return
        notes.edit { putString("told", text) }
        notices.versions(late.size, text)
    }

    // Looking

    fun checkNow(): Job = scope.launch { check() }

    private suspend fun check() = looking.withLock {
        _state.update { it.copy(checking = true, problem = null) }
        try {
            val answers = coroutineScope { Member.entries.map { member -> async { member to ask(member) } }.awaitAll() }
            val problem = answers.firstNotNullOfOrNull { it.second.exceptionOrNull() as? Problem }?.message
            _state.update { now ->
                val ships = now.ships + answers.mapNotNull { (member, answer) -> answer.getOrNull()?.let { member to now.ship(member).copy(releases = it, message = null) } }
                now.copy(ships = ships, problem = problem, checked = if (problem == null) System.currentTimeMillis() else now.checked)
            }
            notes.edit { putLong("checked", state.value.checked) }
            withContext(Dispatchers.IO) { list.writeText(JSON.encodeToString(KEPT, state.value.ships.entries.associate { (member, ship) -> member.id to ship.releases })) }
        } finally {
            _state.update { it.copy(checking = false) }
        }
        if (state.value.late.isEmpty()) notices.forget()
    }

    private class Problem(message: String) : Exception(message)

    private suspend fun ask(member: Member): Result<List<Release>> = withContext(Dispatchers.IO) {
        try {
            Result.success(Release.read(github.releases(member.repository)))
        } catch (e: Github.Refused) {
            when (e.code) {
                404 -> Result.success(emptyList()) // Nothing is online yet.
                403, 429 -> Result.failure(Problem("GitHub limite les demandes. Réessaie plus tard."))
                else -> Result.failure(Problem("GitHub ne répond pas correctement. Réessaie plus tard."))
            }
        } catch (e: IOException) {
            Log.i(TAG, "No answer for ${member.id}: $e")
            Result.failure(Problem("GitHub ne répond pas. Vérifie ta connexion."))
        } catch (e: JSONException) {
            Log.w(TAG, "Unexpected answer for ${member.id}", e)
            Result.failure(Problem("GitHub ne répond pas correctement. Réessaie plus tard."))
        }
    }

    // Installing

    private enum class Way { ONE, ALL, ALONE }

    /** Asked for by the user, for one app. [light]: the edition, for an app that is not installed. */
    fun installNow(member: Member, light: Boolean = state.value.ship(member).light): Job = scope.launch { install(listOf(member), Way.ONE, light) }

    fun installAll(): Job = scope.launch { install(state.value.late, Way.ALL) }

    /** The tile asks for everything while no screen is open: Android gives a job the time an app in the background has not. */
    fun installBehind() {
        val job = job(NOW).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        if (Build.VERSION.SDK_INT >= 31) job.setExpedited(true)
        jobs.schedule(job.build())
    }

    private suspend fun install(members: List<Member>, way: Way, light: Boolean? = null) {
        val mine = members.filter { state.value.ship(it).step == Step.NONE }.sortedBy { if (it == Member.CORE) 2 else if (it == Member.WALLPAPERS) 1 else 0 }
        mine.forEach { member -> change(member) { it.copy(step = Step.QUEUED, message = null) } }
        try {
            mine.forEach { member ->
                // Android gives an animated wallpaper ten seconds to come back: nothing else then.
                if (member == Member.CORE && Member.WALLPAPERS in mine) delay(rest)
                // The phone is used again: the rest can wait.
                if (way == Way.ALONE && used) {
                    later()
                    return
                }
                installing.withLock {
                    val next = state.value.next(member, light ?: state.value.ship(member).light) ?: return@withLock
                    // One app alone is a clear order; "all" does not cut what another app is doing.
                    if (way == Way.ALL) (free(member) as? Links.Answer.No)?.let { return@withLock say(member, "Pas maintenant : ${it.why.trimEnd('.', ' ')}.") }
                    if (fetch(member, next, light)) hand(member, next)
                }
                change(member) { it.copy(step = Step.NONE) }
            }
        } finally {
            mine.forEach { member -> change(member) { it.copy(step = Step.NONE) } }
            look()
            if (state.value.late.isEmpty()) notices.forget()
        }
    }

    private fun file(wanted: ApkFile) = File(folder, wanted.name)

    /** A file already downloaded is only worth something while its version is the one to install. */
    private fun keep(files: List<ApkFile>) {
        folder.listFiles()?.filter { old -> files.none { it.name == old.name } }?.forEach { it.delete() }
    }

    /** Downloads and checks. False when there is nothing good to install; the ship says why. */
    private suspend fun fetch(member: Member, next: Pair<Release, ApkFile>, light: Boolean? = null): Boolean {
        val (release, wanted) = next
        val file = file(wanted)
        val before = state.value.ship(member).step
        try {
            val refusal = checks.announced(wanted, member.repository) ?: run {
                if (file.length() != wanted.size) load(member, wanted, file)
                change(member) { it.copy(step = Step.CHECKING) }
                val name = release.version + if (light ?: state.value.ship(member).light) LIGHT else ""
                withContext(Dispatchers.IO) { checks.file(file, wanted, links.pkg(member), name) }
            } ?: return true
            refuse(member, wanted, refusal)
        } catch (e: Github.TooLong) {
            Log.w(TAG, "The file is too long", e)
            refuse(member, wanted, Refusal.SIZE)
        } catch (e: IOException) {
            Log.i(TAG, "Not downloaded: $e")
            say(member, "Le téléchargement a échoué. Réessaie plus tard.")
        } finally {
            change(member) { it.copy(step = before) }
        }
        return false
    }

    private suspend fun load(member: Member, wanted: ApkFile, file: File) {
        change(member) { it.copy(step = Step.LOADING, percent = 0) }
        withContext(Dispatchers.IO) {
            folder.mkdirs()
            var whole = false
            try {
                github.download(wanted, file) { done ->
                    ensureActive()
                    val percent = (done * 100 / wanted.size).toInt()
                    if (percent != state.value.ship(member).percent) change(member) { it.copy(percent = percent) }
                }
                whole = true
            } finally {
                if (!whole) file.delete()
            }
        }
    }

    private fun refuse(member: Member, wanted: ApkFile, refusal: Refusal) {
        Log.w(TAG, "${wanted.name} refused: $refusal")
        file(wanted).delete()
        notes.edit { putString("refused-${member.id}", wanted.toString()) }
        say(member, "Version refusée : ${refusal.why}. Rien n’a été installé.")
    }

    private fun say(member: Member, message: String?) = change(member) { it.copy(message = message) }

    /** Gives the file to Android, which checks its signature once more, and waits for the end. */
    private suspend fun hand(member: Member, next: Pair<Release, ApkFile>) {
        change(member) { it.copy(step = Step.INSTALLING) }
        val file = file(next.second)
        var session = -1
        try {
            val now = withContext(Dispatchers.IO) {
                val wish = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                wish.setAppPackageName(links.pkg(member))
                wish.setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) wish.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                session = installer.createSession(wish)
                Pending(member, session, CompletableDeferred())
            }
            pending = now
            withContext(Dispatchers.IO) {
                installer.openSession(session).use { open ->
                    open.openWrite("app.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        open.fsync(out)
                    }
                    // Android writes its answer in this intent: it cannot be immutable.
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    open.commit(PendingIntent.getBroadcast(context, session, Intent(context, FleetReceiver::class.java).setAction(FleetReceiver.ANSWER), flags).intentSender)
                }
            }
            when (now.done.await()) {
                PackageInstaller.STATUS_SUCCESS -> file.delete()
                PackageInstaller.STATUS_FAILURE_ABORTED -> say(member, "Installation annulée.")
                PackageInstaller.STATUS_FAILURE_STORAGE -> say(member, "Il n’y a pas assez de place sur le téléphone.")
                PackageInstaller.STATUS_FAILURE_CONFLICT -> say(member, "Une version signée autrement est déjà installée. Désinstalle-la d’abord.")
                else -> say(member, "Android a refusé l’installation.")
            }
            session = -1
        } catch (e: IOException) {
            Log.i(TAG, "Not installed: $e")
            say(member, "L’installation a échoué. Réessaie plus tard.")
        } catch (e: SecurityException) {
            Log.w(TAG, "Android refused", e)
            say(member, "Android a refusé l’installation.")
        } finally {
            pending = null
            if (session != -1) runCatching { installer.abandonSession(session) }
        }
    }

    /** What Android answered. [question]: the page where the user confirms, when Android wants it. */
    internal fun answered(session: Int, status: Int, question: Intent?) {
        val now = pending?.takeIf { it.session == session } ?: return look()
        if (status != PackageInstaller.STATUS_PENDING_USER_ACTION) {
            now.done.complete(status)
            return
        }
        if (question == null) {
            now.done.complete(PackageInstaller.STATUS_FAILURE)
            return
        }
        now.question = question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        change(now.member) { it.copy(step = Step.WAITING) }
        // Android stops an app in the background from opening a page: a notification leads there.
        if (visible) confirm() else notices.confirm(now.member)
    }

    /** Shows again the page of Android that waits for an answer. */
    fun confirm() {
        val question = pending?.question ?: return
        notices.forgetConfirm()
        context.startActivity(question)
    }

    /** The user no longer wants what waits for an answer. */
    fun give() {
        pending?.done?.complete(PackageInstaller.STATUS_FAILURE_ABORTED)
    }

    companion object {
        const val CHECK = 9001
        const val LATER = 9002
        const val NOW = 9003
        private const val DAY = 24 * 3_600_000L
        private const val QUARTER = 15 * 60_000L
        private const val TAG = "Fleet"
        private val JSON = Json { ignoreUnknownKeys = true }
        private val KEPT = MapSerializer(String.serializer(), ListSerializer(Release.serializer()))
    }
}
