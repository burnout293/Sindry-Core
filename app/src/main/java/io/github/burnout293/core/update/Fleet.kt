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
import android.os.Handler
import android.os.Looper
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
import kotlinx.coroutines.CoroutineStart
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

/** RESTING: Core leaves Wallpapers the time to come back. WAITING: Android asked the user something. */
enum class Step { NONE, QUEUED, RESTING, LOADING, CHECKING, WAITING, INSTALLING }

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
    /** Android is installing: nothing can stop it any more. */
    val given: Boolean = false,
    /** What came out of the last installation, in a sentence. */
    val message: String? = null,
) {
    val stoppable: Boolean get() = step != Step.NONE && !given
}

data class FleetState(
    val ships: Map<Member, Ship> = Member.entries.associateWith { Ship() },
    val checking: Boolean = false,
    /** Of the last answer of GitHub. */
    val checked: Long = 0,
    /** Why GitHub did not answer. */
    val problem: String? = null,
    /** What is being done and what follows, in order. */
    val queue: List<Member> = emptyList(),
    /** Core has just replaced itself with this version. */
    val renewed: String? = null,
) {
    fun ship(member: Member) = ships.getValue(member)
    val busy: Boolean get() = ships.values.any { it.step != Step.NONE }

    /** The app Android asks something about. */
    val waiting: Member? get() = queue.find { ship(it).step == Step.WAITING }

    /** The one that comes just before in the queue. */
    fun before(member: Member): Member? = queue.getOrNull(queue.indexOf(member) - 1)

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

    /** To read that Core is about to close. Only when someone looks. */
    internal var read = 4_000L

    /** For the user to answer Android: long enough to find the phone again, short enough for the rest to go on. */
    internal var patience = 3 * 60_000L

    /** For Android to install. It always answers: this only keeps a phone that does not from blocking everything. */
    internal var most = 10 * 60_000L

    /** A screen of Core is shown. */
    var visible = false

    /** What Android was asked, and has not settled yet. */
    private class Pending(val member: Member, val session: Int, val done: CompletableDeferred<Int>, var question: Intent? = null, var limit: Job? = null) {
        /** Its page was already opened. */
        var opened = false
    }

    /** What asked for an app. Once stopped, an app may be asked for again: the first order must not touch it any more. */
    private class Order

    private val orders = HashMap<Member, Order>()
    private val tasks = HashMap<Member, Job>()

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
        notices.forgetConfirm()
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        look()
        notes.getString("leaving", null)?.let { left -> if (left == state.value.ship(Member.CORE).installed) _state.update { it.copy(renewed = left) } else notes.edit { remove("leaving") } }
        keep(Member.entries.mapNotNull { state.value.next(it)?.second })
        plan()
    }

    /** Core is back after its own update. Android does not always let it come back on screen: a notification leads there. */
    internal fun returned() {
        val version = state.value.renewed ?: return
        if (!visible && notes.getBoolean("leaving-asked", false) && notices.on) notices.renewed(version)
    }

    /** A screen of Core comes: what it shows needs no notification, and is not told again the next time. */
    fun shown() {
        visible = true
        notes.edit { remove("leaving") }
        notices.forgetRenewed()
        notices.forgetConfirm()
    }

    /**
     * No screen of Core is left. A question of Android that waits stays within reach, but not in sight: on some phones its
     * page covers the whole screen, and the user may be answering it right now.
     */
    fun hidden() {
        visible = false
        val now = pending?.takeIf { it.question != null } ?: return
        if (!accepted(now)) notices.confirm(now.member, high = false)
    }

    fun forgetRenewed() = _state.update { it.copy(renewed = null) }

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
        val kept = ready.filter { member ->
            installing.withLock {
                // Already in the queue of another order.
                val order = claim(listOf(member)) ?: return@withLock true
                turn(member, order) { state.value.next(member)?.let { fetch(member, it) } }
            }
        }
        // An app that cannot say what it is doing is not closed behind the user's back. Asking it again later would change nothing.
        val answers = kept.associateWith { free(it) }
        val mute = answers.filterValues { it is Links.Answer.None }.keys
        val free = answers.filterValues { it is Links.Answer.Yes }.keys
        val used = used
        if (if (used) mute.size < kept.size else free.size + mute.size < kept.size) later()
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
        val order = claim(mine) ?: return
        try {
            // One order after the other: the queue shown is the real one.
            installing.withLock {
                var wallpaper = false
                mine.forEach { member ->
                    // The phone is used again: the rest can wait.
                    if (way == Way.ALONE && used) {
                        later()
                        return
                    }
                    turn(member, order) {
                        // Android gives an animated wallpaper ten seconds to come back: nothing else then.
                        if (member == Member.CORE && wallpaper) {
                            change(member) { it.copy(step = Step.RESTING) }
                            delay(rest)
                        }
                        val next = state.value.next(member, light ?: state.value.ship(member).light) ?: return@turn
                        // One app alone is a clear order; "all" does not cut what another app is doing.
                        if (way == Way.ALL) (free(member) as? Links.Answer.No)?.let { return@turn say(member, "Pas maintenant : ${it.why.trimEnd('.', ' ')}.") }
                        if (fetch(member, next, light) && hand(member, next, way) && member == Member.WALLPAPERS) wallpaper = true
                    }
                }
            }
        } finally {
            mine.forEach { release(it, order) }
            look()
            if (state.value.late.isEmpty()) notices.forget()
            // Nobody saw the questions: one last word, which leads back to the list.
            val missed = mine.filter { state.value.ship(it).message == MISSED }
            if (missed.isNotEmpty() && !visible && notices.on) notices.missed(missed)
        }
    }

    /** Puts the apps in the queue. Null when nothing is left to do. */
    private fun claim(members: List<Member>): Order? {
        val free = members.filter { state.value.ship(it).step == Step.NONE }
        if (free.isEmpty()) return null
        val order = Order()
        free.forEach { member ->
            orders[member] = order
            change(member) { it.copy(step = Step.QUEUED, message = null, percent = 0, given = false) }
        }
        _state.update { it.copy(queue = it.queue + free) }
        return order
    }

    private fun release(member: Member, order: Order) {
        if (orders[member] === order) drop(member)
    }

    private fun drop(member: Member) {
        orders.remove(member)
        tasks.remove(member)
        change(member) { it.copy(step = Step.NONE, given = false) }
        _state.update { it.copy(queue = it.queue - member) }
    }

    /** Does [what] for an app, which can be stopped without stopping the others. False when it was. */
    private suspend fun turn(member: Member, order: Order, what: suspend () -> Unit): Boolean {
        if (orders[member] !== order) return false
        coroutineScope {
            val task = launch(start = CoroutineStart.LAZY) { what() }
            tasks[member] = task
            // Also waits for the end of a download that was stopped: its file is deleted before anything else starts.
            task.join()
        }
        return (orders[member] === order).also { release(member, order) }
    }

    /** Stops an app, or takes it out of the queue; the others go on. False when Android is already installing it. */
    fun stop(member: Member): Boolean {
        if (state.value.ship(member).step == Step.NONE) return true
        pending?.takeIf { it.member == member }?.let(::accepted)
        if (state.value.ship(member).given) return false
        val task = tasks[member]
        drop(member)
        task?.cancel()
        return true
    }

    /** Gives the app that Android could not be stopped from installing, if there is one. */
    fun stopAll(): Member? = state.value.queue.reversed().filterNot(::stop).firstOrNull()

    private fun file(wanted: ApkFile) = File(folder, wanted.name)

    /** A file already downloaded is only worth something while its version is the one to install. */
    private fun keep(files: List<ApkFile>) {
        folder.listFiles()?.filter { old -> files.none { it.name == old.name } }?.forEach { it.delete() }
    }

    /** Downloads and checks. False when there is nothing good to install; the ship says why. */
    private suspend fun fetch(member: Member, next: Pair<Release, ApkFile>, light: Boolean? = null): Boolean {
        val (release, wanted) = next
        val file = file(wanted)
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

    /** Gives the file to Android, which checks its signature once more, and waits for the end. True when the app is installed. */
    private suspend fun hand(member: Member, next: Pair<Release, ApkFile>, way: Way): Boolean {
        change(member) { it.copy(step = Step.INSTALLING) }
        val file = file(next.second)
        var session = -1
        val watch = object : PackageInstaller.SessionCallback() {
            override fun onProgressChanged(id: Int, progress: Float) {
                pending?.takeIf { it.session == id && progress > ANSWERED }?.let(::given)
            }

            override fun onCreated(id: Int) = Unit
            override fun onBadgingChanged(id: Int) = Unit
            override fun onActiveChanged(id: Int, active: Boolean) = Unit
            override fun onFinished(id: Int, success: Boolean) = Unit
        }
        try {
            withContext(Dispatchers.IO) {
                val wish = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                wish.setAppPackageName(links.pkg(member))
                wish.setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) wish.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                session = installer.createSession(wish)
                installer.openSession(session).use { open ->
                    open.openWrite("app.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        open.fsync(out)
                    }
                }
            }
            if (member == Member.CORE) {
                if (visible) delay(read)
                // Nothing of this process is left once Android has started.
                withContext(Dispatchers.IO) { notes.edit(commit = true) { putString("leaving", next.first.version).putBoolean("leaving-asked", way != Way.ALONE) } }
            }
            val now = Pending(member, session, CompletableDeferred())
            pending = now
            installer.registerSessionCallback(watch, Handler(Looper.getMainLooper()))
            given(now)
            withContext(Dispatchers.IO) {
                installer.openSession(session).use { open ->
                    // Android writes its answer in this intent: it cannot be immutable.
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    open.commit(PendingIntent.getBroadcast(context, session, Intent(context, FleetReceiver::class.java).setAction(FleetReceiver.ANSWER), flags).intentSender)
                }
            }
            val end = now.done.await()
            when (end) {
                PackageInstaller.STATUS_SUCCESS -> file.delete()
                PackageInstaller.STATUS_FAILURE_ABORTED -> say(member, "Installation annulée.")
                PackageInstaller.STATUS_FAILURE_STORAGE -> say(member, "Il n’y a pas assez de place sur le téléphone.")
                PackageInstaller.STATUS_FAILURE_CONFLICT -> say(member, "Une version signée autrement est déjà installée. Désinstalle-la d’abord.")
                UNANSWERED -> say(member, MISSED)
                SILENCE -> say(member, "Android n’a pas dit si l’installation a réussi. Réessaie plus tard.")
                else -> say(member, "Android a refusé l’installation.")
            }
            if (end != UNANSWERED && end != SILENCE) session = -1
            return end == PackageInstaller.STATUS_SUCCESS
        } catch (e: IOException) {
            Log.i(TAG, "Not installed: $e")
            say(member, "L’installation a échoué. Réessaie plus tard.")
        } catch (e: SecurityException) {
            Log.w(TAG, "Android refused", e)
            say(member, "Android a refusé l’installation.")
        } finally {
            pending?.limit?.cancel()
            pending = null
            installer.unregisterSessionCallback(watch)
            notices.forgetConfirm()
            if (member == Member.CORE) notes.edit { remove("leaving") }
            if (session != -1) runCatching { installer.abandonSession(session) }
        }
        return false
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
        now.question = question
        now.opened = false
        change(now.member) { it.copy(step = Step.WAITING, given = false) }
        limit(now, patience, UNANSWERED)
        // Android stops an app in the background from opening a page: a notification leads there.
        if (visible) confirm() else notices.confirm(now.member, high = true)
    }

    private fun limit(now: Pending, time: Long, end: Int) {
        now.limit?.cancel()
        now.limit = scope.launch {
            delay(time)
            if (end == UNANSWERED && accepted(now)) return@launch
            now.done.complete(end)
        }
    }

    /** From here on, Android does not let go of the file. */
    private fun given(now: Pending) {
        val ship = state.value.ship(now.member)
        if (ship.given) return
        change(now.member) { it.copy(step = Step.INSTALLING, given = true) }
        now.question = null
        notices.forgetConfirm()
        limit(now, most, SILENCE)
    }

    /** Android does not say when the user agrees: the progress of its work does. */
    private fun accepted(now: Pending): Boolean {
        if ((installer.getSessionInfo(now.session)?.progress ?: 0f) > ANSWERED) given(now)
        return state.value.ship(now.member).given
    }

    /** Shows again the page of Android that waits for an answer. */
    fun confirm() {
        val now = pending ?: return
        val question = now.question ?: return
        if (accepted(now)) return
        notices.forgetConfirm()
        limit(now, patience, UNANSWERED)
        // The pages of Android share one task, and two questions look the same to it: without clearing, the page of an earlier
        // one, left without an answer, would come back in place of this one. The same question only comes back to the front:
        // closing its page could count as a refusal.
        val clear = if (now.opened) 0 else Intent.FLAG_ACTIVITY_CLEAR_TASK
        now.opened = true
        context.startActivity(Intent(question).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or clear))
    }

    companion object {
        const val CHECK = 9001
        const val LATER = 9002
        const val NOW = 9003
        private const val DAY = 24 * 3_600_000L
        private const val QUARTER = 15 * 60_000L
        private const val TAG = "Fleet"

        /** Android stops at 0.8 until the user agrees. */
        private const val ANSWERED = .85f

        /** Next to the answers of Android, which are never below -1. */
        private const val UNANSWERED = -100
        private const val SILENCE = -101
        private const val MISSED = "Pas de réponse à temps. Tu peux relancer."
        private val JSON = Json { ignoreUnknownKeys = true }
        private val KEPT = MapSerializer(String.serializer(), ListSerializer(Release.serializer()))
    }
}
