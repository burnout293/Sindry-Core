package io.github.burnout293.core

import android.Manifest
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.PowerManager
import com.sun.net.httpserver.HttpServer
import io.github.burnout293.core.data.Links
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.data.Store
import io.github.burnout293.core.data.UpdateMode
import io.github.burnout293.core.link.AppLink
import io.github.burnout293.core.tiles.UpdateTile
import io.github.burnout293.core.ui.words
import io.github.burnout293.core.update.Fleet
import io.github.burnout293.core.update.Notices
import io.github.burnout293.core.update.Release
import io.github.burnout293.core.update.Step
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowPackageInstaller

/** An app that speaks with Core, as the others will. */
class PretendLink : AppLink() {
    override fun busy() = doing
    override fun lines() = listOf("Essai : oui")
    override fun export() = settings
    override fun restore(text: String): Boolean {
        if (!text.startsWith("{")) return false
        settings = text
        return true
    }

    companion object {
        var doing: String? = null
        var settings = "{}"
    }
}

/** The updates of all the apps, with a small server on this computer in the place of GitHub. */
@RunWith(RobolectricTestRunner::class)
@Config(application = CoreApp::class, sdk = [33])
class FleetTest {
    private val app get() = RuntimeEnvironment.getApplication() as CoreApp
    private val packages get() = shadowOf(app.packageManager)
    private val jobs get() = app.getSystemService(JobScheduler::class.java)
    private val notices get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())

    private class Online(val version: String, val files: List<String>, val address: String? = null, val size: Long? = null, val digest: String? = null)

    private val online = HashMap<Member, List<Online>>()
    private val bytes = ByteArray(40_000) { (it % 251).toByte() }
    private var code = 200
    private var cut = false
    private var missing: Member? = null
    @Volatile private var slow = false
    private lateinit var store: Store
    private lateinit var fleet: Fleet

    @Before
    fun prepare() {
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            asked += path
            val api = path.startsWith("/api.github.com/")
            val body = if (api) answer(Member.entries.first { path.contains("/${it.repository}/") }).encodeToByteArray() else bytes
            if (!api && !path.endsWith("/moved")) {
                exchange.responseHeaders.add("Location", "https://objects.example.org/moved") // As GitHub does, the file is kept elsewhere.
                exchange.sendResponseHeaders(302, -1)
            } else {
                exchange.sendResponseHeaders(if (api && missing?.let { "/${it.repository}/" in path } == true) 404 else code, body.size.toLong())
                if (!api && slow) for (from in body.indices step 1000) {
                    if (runCatching { exchange.responseBody.write(body, from, 1000).also { exchange.responseBody.flush() } }.isFailure) break
                    if (slow) Thread.sleep(20)
                }
                else exchange.responseBody.write(body, 0, if (!api && cut) body.size / 2 else body.size)
            }
            exchange.close()
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        server.start()
        jobs.cancelAll()
        packages.setCanRequestPackageInstalls(true)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        packages.installPackage(info(Member.CORE, "0.1.0", 1))
        PretendLink.doing = null
        store = Store(app)
        fleet = Fleet(app, scope, store, Links(app, scope), app.notices) { URL("http://127.0.0.1:${server.address.port}/" + it.removePrefix("https://")).openConnection() as HttpURLConnection }
    }

    @After
    fun close() {
        scope.coroutineContext[Job]!!.cancel()
        server.stop(0)
    }

    private fun answer(member: Member) = JSONArray(online[member].orEmpty().map { one ->
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        JSONObject().put("tag_name", "v${one.version}").put("published_at", "2026-12-27T10:00:00Z").put("body", "- **Neuf**").put(
            "assets",
            JSONArray(one.files.map { name ->
                JSONObject().put("name", name).put("browser_download_url", one.address ?: "https://github.com/${member.repository}/releases/download/v${one.version}/$name").put("size", one.size ?: bytes.size.toLong())
                    .put("digest", one.digest ?: "sha256:$sha")
            }),
        )
    }).toString()

    private fun pkg(member: Member) = if (member == Member.CORE) app.packageName else member.pkg
    private fun name(member: Member, version: String) = "sindry-${member.id}-$version.apk"

    private fun info(member: Member, version: String, code: Long, signature: String = "aa", pkg: String = pkg(member)) = PackageInfo().apply {
        packageName = pkg
        versionName = version
        longVersionCode = code
        signingInfo = Shadow.newInstanceOf(SigningInfo::class.java).also { shadowOf(it).setSignatures(arrayOf(Signature(signature))) }
        applicationInfo = if (member == Member.CORE) app.applicationInfo else ApplicationInfo().apply { packageName = pkg }
    }

    /** What Android reads in a downloaded file. */
    private fun archive(file: String, info: PackageInfo) = packages.setPackageArchiveInfo(File(app.noBackupFilesDir, "update/$file").path, info)

    /** Installed by Core or not, with a newer version online. */
    private fun late(member: Member, byCore: Boolean = false) {
        packages.installPackage(info(member, "0.1.0", 1))
        (if (byCore) app.packageName else "com.example.browser").let { packages.setInstallSourceInfo(pkg(member), it, it) }
        online[member] = listOf(Online("0.2.0", listOf(name(member, "0.2.0"))), Online("0.1.0", listOf(name(member, "0.1.0"))))
        archive(name(member, "0.2.0"), info(member, "0.2.0", 2))
    }

    /** The work goes from thread to thread: turns the main one until it is over. */
    private fun wait(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (true) {
            ShadowLooper.idleMainLooper()
            if (done()) return
            assertTrue("too long: ${fleet.state.value}", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    private fun Job.finish() = wait { isCompleted }
    private fun day(id: Int = Fleet.CHECK) = scope.launch { fleet.work(id) }.finish()
    private fun ship(member: Member) = fleet.state.value.ship(member)
    private fun session() = app.packageManager.packageInstaller.mySessions.single()

    /** Robolectric keeps them in a map that Core may be filling from another thread: then, one looks again. */
    private fun sessions() = try {
        app.packageManager.packageInstaller.mySessions
    } catch (_: RuntimeException) {
        emptyList()
    }

    /** Android answers once it was given the file, never before. Read without opening the session: that would replace the one of Core. */
    private fun given(id: Int): Boolean {
        fun Class<*>.read(name: String, from: Any): Any? = getDeclaredField(name).apply { isAccessible = true }.get(from)
        val installer: Any = Shadow.extract(app.packageManager.packageInstaller)
        val open = (ShadowPackageInstaller::class.java.read("sessions", installer) as Map<*, *>)[id] ?: return false
        return ShadowPackageInstaller.ShadowSession::class.java.read("statusReceiver", Shadow.extract(open)) != null
    }

    private fun check() {
        fleet.look()
        fleet.checkNow().finish()
    }

    /** Android's answer, with the new version in place when it is good. */
    private fun settle(member: Member, status: Int = PackageInstaller.STATUS_SUCCESS) {
        wait { ship(member).step == Step.INSTALLING && sessions().any { it.appPackageName == pkg(member) && given(it.sessionId) } }
        val id = app.packageManager.packageInstaller.mySessions.last { it.appPackageName == pkg(member) }.sessionId
        if (status == PackageInstaller.STATUS_SUCCESS) packages.installPackage(info(member, "0.2.0", 2))
        fleet.answered(id, status, null)
    }

    @Test
    fun findsWhatIsLate() {
        late(Member.NEWS)
        packages.installPackage(info(Member.WALLPAPERS, "0.10.0", 9))
        online[Member.WALLPAPERS] = listOf(Online("0.9.0", listOf(name(Member.WALLPAPERS, "0.9.0"))))
        online[Member.EXPLORER] = listOf(Online("1.3.0", listOf(name(Member.EXPLORER, "1.3.0"))))
        check()
        val now = fleet.state.value
        assertEquals(listOf(Member.NEWS), now.late)
        assertEquals("1.3.0", now.next(Member.EXPLORER)!!.first.version)
        assertNull(ship(Member.EXPLORER).installed)
        assertEquals(2, ship(Member.NEWS).releases.size)
        assertTrue(now.checked > 0)
        assertEquals("1 nouvelle", UpdateTile.face(now).detail)
        // Known again after a restart, without asking.
        val again = Fleet(app, scope, store, Links(app, scope), app.notices).also { it.start() }
        assertEquals(listOf(Member.NEWS), again.state.value.late)
    }

    @Test
    fun aVersionWithoutItsFileIsPassedOver() {
        late(Member.NEWS)
        online[Member.NEWS] = listOf(Online("0.3.0", listOf("autre.apk"))) + online[Member.NEWS]!!
        check()
        assertEquals("0.2.0", fleet.state.value.next(Member.NEWS)!!.first.version)
    }

    @Test
    fun theLightEditionStaysLight() {
        packages.installPackage(info(Member.LAUNCHER, "0.1.0-legere", 1))
        online[Member.LAUNCHER] = listOf(Online("0.3.0", listOf(name(Member.LAUNCHER, "0.3.0"))), Online("0.2.0", listOf(name(Member.LAUNCHER, "0.2.0"), "sindry-launcher-0.2.0-legere.apk")))
        check()
        assertTrue(ship(Member.LAUNCHER).light)
        assertEquals("sindry-launcher-0.2.0-legere.apk", fleet.state.value.next(Member.LAUNCHER)!!.second.name)
        // The full edition under the name of the light one.
        archive("sindry-launcher-0.2.0-legere.apk", info(Member.LAUNCHER, "0.2.0", 2))
        fleet.installNow(Member.LAUNCHER).finish()
        assertTrue(ship(Member.LAUNCHER).message!!.contains("autre édition"))
    }

    @Test
    fun installsOneAfterTheOther() {
        late(Member.WALLPAPERS)
        late(Member.NEWS)
        check()
        val all = fleet.installAll()
        settle(Member.NEWS)
        settle(Member.WALLPAPERS) // Apart, after the others: Android gives it ten seconds to come back.
        all.finish()
        assertTrue(fleet.state.value.late.isEmpty())
        assertFalse(fleet.state.value.busy)
        assertEquals("0.2.0", ship(Member.NEWS).installed)
        assertEquals(emptyList<File>(), File(app.noBackupFilesDir, "update").listFiles()!!.toList())
        assertEquals("À jour", UpdateTile.face(fleet.state.value).detail)
    }

    @Test
    fun installsAnAppThatIsNotThere() {
        online[Member.EXPLORER] = listOf(Online("0.2.0", listOf(name(Member.EXPLORER, "0.2.0"))))
        archive(name(Member.EXPLORER, "0.2.0"), info(Member.EXPLORER, "0.2.0", 2))
        check()
        assertTrue(fleet.state.value.late.isEmpty())
        val one = fleet.installNow(Member.EXPLORER)
        settle(Member.EXPLORER)
        one.finish()
        assertEquals("0.2.0", ship(Member.EXPLORER).installed)
    }

    @Test
    fun theIconPackIsInstalledThenUpdatedLikeTheOthers() {
        assertEquals(listOf("icon-pack", "Icon Pack", "Sindry Icon Pack"), Member.ICON_PACK.run { listOf(id, short, title) })
        assertEquals("the names of the others stay", listOf("launcher", "wallpapers", "news", "explorer", "icon-pack", "core"), Member.entries.map { it.id })
        // Nothing online yet: GitHub answers 404, which is not a problem to show.
        missing = Member.ICON_PACK
        check()
        assertNull(fleet.state.value.problem)
        assertEquals("Pas encore disponible", fleet.state.value.words(Member.ICON_PACK))
        packages.installPackage(info(Member.ICON_PACK, "0.1.0", 1))
        check()
        assertEquals("Version 0.1.0", fleet.state.value.words(Member.ICON_PACK))
        packages.removePackage(Member.ICON_PACK.pkg)
        missing = null
        online[Member.ICON_PACK] = listOf(Online("0.2.0", listOf("sindry-icon-pack-0.2.0.apk")))
        archive("sindry-icon-pack-0.2.0.apk", info(Member.ICON_PACK, "0.2.0", 2))
        check()
        assertEquals("offered, never pushed", emptyList<Member>(), fleet.state.value.late)
        assertEquals("Pas installée", fleet.state.value.words(Member.ICON_PACK))
        val one = fleet.installNow(Member.ICON_PACK)
        settle(Member.ICON_PACK)
        one.finish()
        assertEquals("0.2.0", ship(Member.ICON_PACK).installed)
        late(Member.ICON_PACK)
        late(Member.WALLPAPERS)
        late(Member.CORE)
        check()
        fleet.installAll()
        assertEquals(listOf(Member.ICON_PACK, Member.WALLPAPERS, Member.CORE), fleet.state.value.queue)
        fleet.stopAll()
    }

    @Test
    fun aNewAppMustHaveTheKeyOfCore() {
        online[Member.EXPLORER] = listOf(Online("0.2.0", listOf(name(Member.EXPLORER, "0.2.0"))))
        archive(name(Member.EXPLORER, "0.2.0"), info(Member.EXPLORER, "0.2.0", 2, signature = "bb"))
        refused(Member.EXPLORER, "même auteur")
    }

    private fun refused(member: Member, why: String) {
        check()
        fleet.installNow(member).finish()
        assertTrue(ship(member).message.toString(), ship(member).message!!.contains(why))
        assertEquals(0, app.packageManager.packageInstaller.mySessions.size)
        assertTrue(File(app.noBackupFilesDir, "update").listFiles().orEmpty().isEmpty())
    }

    private fun news(address: String? = null, size: Long? = null, digest: String? = null) {
        late(Member.NEWS)
        online[Member.NEWS] = listOf(Online("0.2.0", listOf(name(Member.NEWS, "0.2.0")), address, size, digest))
    }

    @Test
    fun refusesAnotherAddress() {
        news(address = "https://github.com/someone/Sindry-News/releases/download/v0.2.0/a.apk")
        refused(Member.NEWS, "bon dépôt")
        assertTrue(asked.none { !it.startsWith("/api") })
    }

    @Test
    fun refusesAnAddressThatClimbs() = news(address = "https://github.com/burnout293/Sindry-News/releases/download/../../x.apk").also { refused(Member.NEWS, "bon dépôt") }

    @Test
    fun refusesALongerFile() = news(size = 30_000).also { refused(Member.NEWS, "bonne taille") }

    @Test
    fun refusesAShorterFile() = news(size = 50_000).also { refused(Member.NEWS, "bonne taille") }

    @Test
    fun refusesAnotherDigest() = news(digest = "sha256:" + "0".repeat(64)).also { refused(Member.NEWS, "abîmé") }

    @Test
    fun refusesAnotherApp() {
        news()
        archive(name(Member.NEWS, "0.2.0"), info(Member.NEWS, "0.2.0", 2, pkg = "com.example"))
        refused(Member.NEWS, "autre appli")
    }

    @Test
    fun refusesAnotherVersion() {
        news()
        archive(name(Member.NEWS, "0.2.0"), info(Member.NEWS, "0.2.1", 2))
        refused(Member.NEWS, "autre version")
    }

    @Test
    fun refusesTheSameNumber() {
        news()
        archive(name(Member.NEWS, "0.2.0"), info(Member.NEWS, "0.2.0", 1))
        refused(Member.NEWS, "plus récente")
    }

    @Test
    fun refusesAnotherSignature() {
        news()
        archive(name(Member.NEWS, "0.2.0"), info(Member.NEWS, "0.2.0", 2, signature = "bb"))
        refused(Member.NEWS, "même auteur")
    }

    @Test
    fun aCutConnectionIsNotARefusal() {
        late(Member.NEWS)
        cut = true
        refused(Member.NEWS, "téléchargement a échoué")
        cut = false
        val one = fleet.installNow(Member.NEWS)
        settle(Member.NEWS)
        one.finish()
        assertNull(ship(Member.NEWS).message)
    }

    @Test
    fun saysWhenGithubLimits() {
        late(Member.NEWS)
        check()
        code = 403
        check()
        assertTrue(fleet.state.value.problem!!.contains("limite"))
        assertEquals("what was known stays", listOf(Member.NEWS), fleet.state.value.late)
    }

    @Test
    fun aRefusalByTheUserIsSaid() {
        late(Member.NEWS)
        check()
        val one = fleet.installNow(Member.NEWS)
        wait { ship(Member.NEWS).step == Step.INSTALLING && sessions().any { given(it.sessionId) } }
        fleet.visible = true
        fleet.answered(session().sessionId, PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"))
        assertEquals(Step.WAITING, ship(Member.NEWS).step)
        assertEquals("confirm", shadowOf(app).nextStartedActivity.action)
        fleet.answered(session().sessionId, PackageInstaller.STATUS_FAILURE_ABORTED, null)
        one.finish()
        assertEquals("Installation annulée.", ship(Member.NEWS).message)
        assertEquals(listOf(Member.NEWS), fleet.state.value.late)
    }

    @Test
    fun behindAnotherAppTheQuestionBecomesANotification() {
        late(Member.NEWS)
        check()
        fleet.installNow(Member.NEWS)
        wait { ship(Member.NEWS).step == Step.INSTALLING && sessions().any { given(it.sessionId) } }
        fleet.answered(session().sessionId, PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"))
        assertNull(shadowOf(app).nextStartedActivity)
        assertEquals("Sindry News est prête", notices.single().extras.getString("android.title"))
        assertEquals("in sight", Notices.ANSWER, notices.single().channelId)
    }

    @Test
    fun tellsOnceForAllTheApps() {
        late(Member.WALLPAPERS)
        late(Member.NEWS)
        day()
        assertEquals("2 nouvelles versions", notices.single().extras.getString("android.title"))
        assertEquals("Wallpapers 0.2.0, News 0.2.0", notices.single().extras.getString("android.text"))
        assertTrue(asked.none { !it.startsWith("/api") })
        app.getSystemService(NotificationManager::class.java).cancelAll()
        day()
        assertTrue(notices.isEmpty())
    }

    @Test
    fun offAsksNothing() {
        late(Member.NEWS)
        store.edit { it.copy(mode = UpdateMode.OFF) }
        fleet.plan()
        assertNull(jobs.getPendingJob(Fleet.CHECK))
        day()
        assertTrue(asked.isEmpty())
    }

    @Suppress("DEPRECATION")
    @Test
    fun automaticWaitsForAFreeNetwork() {
        fun network() = jobs.getPendingJob(Fleet.CHECK)!!.networkType
        fleet.plan()
        assertEquals(JobInfo.NETWORK_TYPE_ANY, network())
        store.edit { it.copy(mode = UpdateMode.AUTO) }
        fleet.plan()
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, network())
        store.edit { it.copy(mobile = true) }
        fleet.plan()
        assertEquals(JobInfo.NETWORK_TYPE_ANY, network())
    }

    private fun speaks(member: Member) = Robolectric.buildContentProvider(PretendLink::class.java).create("${member.pkg}.core")
    private fun light(on: Boolean) = shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(on)

    @Test
    fun automaticInstallsOnlyWhatNeedsNobody() {
        store.edit { it.copy(mode = UpdateMode.AUTO) }
        late(Member.WALLPAPERS, byCore = true)
        late(Member.NEWS)
        speaks(Member.WALLPAPERS)
        light(false)
        val work = scope.launch { fleet.work(Fleet.CHECK) }
        settle(Member.WALLPAPERS)
        work.finish()
        assertEquals("0.2.0", ship(Member.WALLPAPERS).installed)
        assertEquals("0.1.0", ship(Member.NEWS).installed)
        assertEquals("News 0.2.0", notices.single().extras.getString("android.text"))
    }

    @Test
    fun automaticStopsWhenThePhoneIsUsedAgain() {
        store.edit { it.copy(mode = UpdateMode.AUTO) }
        late(Member.NEWS, byCore = true)
        late(Member.WALLPAPERS, byCore = true)
        speaks(Member.NEWS)
        speaks(Member.WALLPAPERS)
        light(false)
        val work = scope.launch { fleet.work(Fleet.CHECK) }
        wait { sessions().any { given(it.sessionId) } }
        light(true)
        settle(Member.NEWS)
        work.finish()
        assertEquals("0.2.0", ship(Member.NEWS).installed)
        assertEquals("0.1.0", ship(Member.WALLPAPERS).installed)
        assertFalse(fleet.state.value.busy)
        assertNotNull(jobs.getPendingJob(Fleet.LATER))
    }

    @Test
    fun automaticWaitsForTheScreenAndForTheApp() {
        store.edit { it.copy(mode = UpdateMode.AUTO) }
        late(Member.NEWS, byCore = true)
        speaks(Member.NEWS)
        light(true)
        day()
        assertNotNull(jobs.getPendingJob(Fleet.LATER))
        assertTrue("downloaded meanwhile", File(app.noBackupFilesDir, "update/${name(Member.NEWS, "0.2.0")}").exists())
        jobs.cancel(Fleet.LATER)
        light(false)
        PretendLink.doing = "une lecture est en cours"
        day(Fleet.LATER)
        assertNotNull(jobs.getPendingJob(Fleet.LATER))
        assertEquals("0.1.0", ship(Member.NEWS).installed)
        assertTrue(notices.isEmpty())
    }

    @Test
    fun automaticLeavesAnAppThatCannotSayWhatItDoes() {
        store.edit { it.copy(mode = UpdateMode.AUTO) }
        late(Member.NEWS, byCore = true)
        light(false)
        day()
        assertEquals("0.1.0", ship(Member.NEWS).installed)
        assertEquals(0, app.packageManager.packageInstaller.mySessions.size)
        assertNull("asking again would change nothing", jobs.getPendingJob(Fleet.LATER))
        assertEquals("News 0.2.0", notices.single().extras.getString("android.text"))
    }

    @Test
    fun automaticSortsTheAppsThatDoNotSpeak() {
        store.edit { it.copy(mode = UpdateMode.AUTO) }
        late(Member.NEWS, byCore = true)
        late(Member.EXPLORER, byCore = true)
        speaks(Member.EXPLORER)
        light(true)
        day()
        assertNotNull("for Explorer", jobs.getPendingJob(Fleet.LATER))
        assertEquals("News 0.2.0", notices.single().extras.getString("android.text"))
        jobs.cancel(Fleet.LATER)
        light(false)
        val work = scope.launch { fleet.work(Fleet.LATER) }
        settle(Member.EXPLORER)
        work.finish()
        assertEquals("0.2.0", ship(Member.EXPLORER).installed)
        assertEquals("0.1.0", ship(Member.NEWS).installed)
        assertNull(jobs.getPendingJob(Fleet.LATER))
    }

    @Test
    fun allDoesNotCutWhatAnAppIsDoing() {
        late(Member.NEWS)
        speaks(Member.NEWS)
        PretendLink.doing = "une lecture est en cours"
        check()
        fleet.installAll().finish()
        assertEquals("Pas maintenant : une lecture est en cours.", ship(Member.NEWS).message)
        PretendLink.doing = "une lecture est en cours."
        fleet.installAll().finish()
        assertEquals("one full stop", "Pas maintenant : une lecture est en cours.", ship(Member.NEWS).message)
        val one = fleet.installNow(Member.NEWS)
        settle(Member.NEWS)
        one.finish()
        assertEquals("0.2.0", ship(Member.NEWS).installed)
    }

    /** Core as it really answers, about this very fleet. */
    private fun realCore() {
        CoreApp::class.java.getDeclaredField("fleet\$delegate").apply { isAccessible = true }.set(app, lazy { fleet })
        Robolectric.buildContentProvider(CoreLink::class.java).create("${app.packageName}.core")
    }

    @Test
    fun allUpdatesCoreToo() {
        realCore()
        late(Member.NEWS)
        late(Member.CORE)
        check()
        val all = fleet.installAll()
        settle(Member.NEWS)
        settle(Member.CORE)
        all.finish()
        assertNull(ship(Member.CORE).message)
        assertTrue(fleet.state.value.late.isEmpty())
    }

    @Test
    fun theTileUpdatesCoreToo() {
        realCore()
        late(Member.CORE)
        check()
        val work = scope.launch { fleet.work(Fleet.NOW) }
        settle(Member.CORE)
        work.finish()
        assertTrue(fleet.state.value.late.isEmpty())
    }

    @Test
    fun automaticUpdatesCoreToo() {
        realCore()
        store.edit { it.copy(mode = UpdateMode.AUTO) }
        late(Member.CORE, byCore = true)
        light(false)
        val work = scope.launch { fleet.work(Fleet.CHECK) }
        settle(Member.CORE)
        work.finish()
        assertEquals("0.2.0", ship(Member.CORE).installed)
    }

    @Test
    fun coreDoesNotCutAnotherOrder() {
        realCore()
        late(Member.NEWS)
        late(Member.CORE)
        check()
        val all = fleet.installAll()
        wait { sessions().any { it.appPackageName == Member.NEWS.pkg && given(it.sessionId) } }
        // Asked for meanwhile: the second one still waits when the turn of Core comes.
        late(Member.EXPLORER)
        late(Member.WALLPAPERS)
        check()
        val others = fleet.installAll()
        settle(Member.NEWS)
        wait { ship(Member.CORE).message != null }
        assertEquals("Pas maintenant : une mise à jour est en cours.", ship(Member.CORE).message)
        settle(Member.EXPLORER)
        settle(Member.WALLPAPERS)
        others.finish()
        all.finish()
        assertEquals(listOf(Member.CORE), fleet.state.value.late)
    }

    // Stopping and starting again

    private val files get() = File(app.noBackupFilesDir, "update").listFiles().orEmpty().map { it.name }

    /** Android asks the user about an app. Gives its session. */
    private fun question(member: Member): Int {
        wait { ship(member).step == Step.INSTALLING && sessions().any { it.appPackageName == pkg(member) && given(it.sessionId) } }
        val id = app.packageManager.packageInstaller.mySessions.last { it.appPackageName == pkg(member) }.sessionId
        fleet.answered(id, PackageInstaller.STATUS_PENDING_USER_ACTION, Intent("confirm"))
        assertEquals(Step.WAITING, ship(member).step)
        return id
    }

    private fun progress(session: Int, value: Float) {
        (Shadow.extract(app.packageManager.packageInstaller) as ShadowPackageInstaller).setSessionProgress(session, value)
        ShadowLooper.idleMainLooper()
    }

    private fun pass(time: Long) = ShadowLooper.idleMainLooper(time, java.util.concurrent.TimeUnit.MILLISECONDS)

    @Test
    fun aMissedQuestionIsStillThereThenLetsTheRestGoOn() {
        late(Member.NEWS)
        late(Member.EXPLORER)
        check()
        val all = fleet.installAll()
        val first = fleet.state.value.queue.first()
        val second = fleet.state.value.queue.last()
        assertEquals("in the queue", first, fleet.state.value.before(second))
        question(first)
        pass(fleet.patience / 2)
        fleet.shown()
        assertEquals("seen when coming back", first, fleet.state.value.waiting)
        fleet.visible = false
        fleet.confirm() // Starts the time again.
        assertEquals("confirm", shadowOf(app).nextStartedActivity.action)
        pass(fleet.patience * 3 / 4)
        assertEquals(Step.WAITING, ship(first).step)
        pass(fleet.patience / 2)
        settle(second)
        all.finish()
        assertEquals("0.2.0", ship(second).installed)
        assertEquals("Pas de réponse à temps. Tu peux relancer.", ship(first).message)
        assertEquals("Android n’a pas eu ta réponse", notices.single { "réponse" in it.extras.getString("android.title")!! }.extras.getString("android.title"))
        val again = fleet.installNow(first)
        settle(first)
        again.finish()
        assertEquals("0.2.0", ship(first).installed)
        assertNull(ship(first).message)
    }

    @Test
    fun leavingWithAQuestionLeavesANotification() {
        late(Member.NEWS)
        check()
        fun titles() = notices.map { it.extras.getString("android.title") }
        fun leave() {
            fleet.hidden()
            assertEquals(listOf("Sindry News est prête"), titles())
            assertEquals("not over the page of Android", Notices.CHANNEL, notices.single().channelId)
        }
        fleet.shown()
        fleet.hidden()
        assertTrue("nothing was asked", notices.isEmpty())
        /** Android removes a session it has answered. */
        fun refuse(id: Int) {
            fleet.answered(id, PackageInstaller.STATUS_FAILURE_ABORTED, null)
            app.packageManager.packageInstaller.abandonSession(id)
        }
        fleet.shown()
        var one = fleet.installNow(Member.NEWS)
        var id = question(Member.NEWS)
        assertTrue("the page of Android is there", notices.isEmpty())
        leave()
        fleet.shown()
        assertTrue("back", notices.isEmpty())
        leave()
        progress(id, .9f)
        assertTrue("the user agreed", notices.isEmpty())
        fleet.shown()
        fleet.hidden()
        assertTrue("nothing left to answer", notices.isEmpty())
        refuse(id)
        one.finish()
        fleet.shown()
        one = fleet.installNow(Member.NEWS)
        id = question(Member.NEWS)
        leave()
        refuse(id)
        one.finish()
        assertTrue("the user refused", notices.isEmpty())
        fleet.shown()
        one = fleet.installNow(Member.NEWS)
        question(Member.NEWS)
        leave()
        fleet.stopAll()
        one.finish()
        assertTrue("stopped", notices.isEmpty())
        fleet.shown()
        one = fleet.installNow(Member.NEWS)
        question(Member.NEWS)
        leave()
        pass(fleet.patience + 1)
        one.finish()
        assertEquals("too late", listOf("Android n’a pas eu ta réponse"), titles())
    }

    @Test
    fun aNewQuestionNeverShowsThePageOfAnOldOne() {
        late(Member.NEWS)
        late(Member.EXPLORER)
        check()
        val fresh = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        fun flags() = shadowOf(app).nextStartedActivity.flags
        fleet.shown()
        var one = fleet.installNow(Member.EXPLORER)
        question(Member.EXPLORER)
        assertEquals("the first time", fresh, flags())
        fleet.hidden()
        fleet.shown()
        fleet.confirm()
        assertEquals("the same page, not closed", Intent.FLAG_ACTIVITY_NEW_TASK, flags())
        pass(fleet.patience + 1)
        one.finish()
        fleet.confirm()
        assertNull("a dead question is not opened", shadowOf(app).nextStartedActivity)
        one = fleet.installNow(Member.NEWS)
        question(Member.NEWS)
        assertEquals("another question", fresh, flags())
        fleet.stop(Member.NEWS)
        one.finish()
        // First opened from the notification.
        fleet.hidden()
        fleet.installNow(Member.NEWS)
        question(Member.NEWS)
        assertNull(shadowOf(app).nextStartedActivity)
        fleet.shown()
        fleet.confirm()
        assertEquals("from the notification", fresh, flags())
        fleet.stopAll()
    }

    @Test
    fun passingGoesToTheNext() {
        late(Member.NEWS)
        late(Member.EXPLORER)
        check()
        val all = fleet.installAll()
        val (first, second) = fleet.state.value.queue
        val id = question(first)
        assertTrue(fleet.stop(first))
        assertEquals(Step.NONE, ship(first).step)
        settle(second)
        all.finish()
        assertTrue("abandoned", sessions().none { it.sessionId == id })
        assertTrue(notices.none { it.extras.getString("android.title") == "${first.title} est prête" })
        assertEquals(listOf(first), fleet.state.value.late)
        assertEquals("0.2.0", ship(second).installed)
    }

    @Test
    fun stoppingWhileItDownloads() {
        late(Member.NEWS)
        late(Member.EXPLORER)
        check()
        slow = true
        val all = fleet.installAll()
        val first = fleet.state.value.queue.first()
        wait { ship(first).step == Step.LOADING && ship(first).percent > 0 }
        assertNull(fleet.stopAll())
        assertFalse("at once", fleet.state.value.busy)
        // Asked for again before the first download has let go.
        slow = false
        val again = fleet.installNow(first)
        settle(first)
        all.finish()
        again.finish()
        assertEquals("0.2.0", ship(first).installed)
        assertEquals("the other one stays", 1, fleet.state.value.late.size)
        assertEquals(emptyList<String>(), files)
        assertFalse(fleet.state.value.busy)
    }

    @Test
    fun nothingIsLeftOfAStoppedDownload() {
        late(Member.NEWS)
        check()
        slow = true
        val one = fleet.installNow(Member.NEWS)
        wait { ship(Member.NEWS).percent > 0 }
        assertTrue(files.isNotEmpty())
        fleet.stopAll()
        one.finish()
        assertEquals(emptyList<String>(), files)
        assertTrue(sessions().isEmpty())
    }

    @Test
    fun stoppingEverythingWhileAndroidAsks() {
        late(Member.NEWS)
        late(Member.EXPLORER)
        check()
        val all = fleet.installAll()
        question(fleet.state.value.queue.first())
        assertNull(fleet.stopAll())
        all.finish()
        assertTrue(sessions().isEmpty())
        assertTrue(notices.isEmpty())
        assertEquals(emptyList<Member>(), fleet.state.value.queue)
        assertEquals(2, fleet.state.value.late.size)
        // The whole series, again.
        val again = fleet.installAll()
        fleet.state.value.queue.forEach { settle(it) }
        again.finish()
        assertTrue(fleet.state.value.late.isEmpty())
    }

    @Test
    fun takingOneOutOfTheQueue() {
        late(Member.NEWS)
        late(Member.EXPLORER)
        check()
        val all = fleet.installAll()
        val (first, second) = fleet.state.value.queue
        assertTrue(fleet.stop(second))
        settle(first)
        all.finish()
        assertEquals("0.2.0", ship(first).installed)
        assertEquals(listOf(second), fleet.state.value.late)
    }

    @Test
    fun whatAndroidInstallsIsNotSaidToStop() {
        late(Member.NEWS)
        late(Member.EXPLORER)
        check()
        val all = fleet.installAll()
        val (first, second) = fleet.state.value.queue
        val id = question(first)
        progress(id, .8f)
        assertTrue("Android still waits", ship(first).stoppable)
        progress(id, .9f) // The user agreed.
        assertEquals(Step.INSTALLING, ship(first).step)
        assertFalse(ship(first).stoppable)
        assertFalse(fleet.stop(first))
        assertEquals("the rest is stopped", first, fleet.stopAll())
        pass(fleet.patience * 2)
        assertTrue("no longer a question of patience", ship(first).given)
        packages.installPackage(info(first, "0.2.0", 2))
        fleet.answered(id, PackageInstaller.STATUS_SUCCESS, null)
        all.finish()
        assertEquals(listOf(second), fleet.state.value.late)
    }

    @Test
    fun aPhoneThatNeverAnswersDoesNotBlock() {
        late(Member.NEWS)
        check()
        val one = fleet.installNow(Member.NEWS)
        wait { ship(Member.NEWS).given && sessions().any { given(it.sessionId) } }
        pass(fleet.most + 1)
        one.finish()
        assertFalse(fleet.state.value.busy)
        assertTrue(ship(Member.NEWS).message!!.startsWith("Android n’a pas dit"))
    }

    @Test
    fun coreShowsItsStepsBeforeItCloses() {
        late(Member.CORE)
        check()
        fleet.shown()
        val seen = java.util.Collections.synchronizedList(mutableListOf<Step>())
        // Without CHECKING: such a small file may be checked before anyone can look. ScreensTest shows that step.
        fun steps() = seen.toList() - setOf(Step.NONE, Step.CHECKING)
        scope.launch(Dispatchers.Unconfined) { fleet.state.collect { now -> now.ship(Member.CORE).step.let { if (it != seen.lastOrNull()) seen += it } } }
        var one = fleet.installNow(Member.CORE)
        wait { ship(Member.CORE).step == Step.INSTALLING && sessions().isNotEmpty() }
        repeat(20) { pass(1); Thread.sleep(5) }
        assertEquals(listOf(Step.QUEUED, Step.LOADING, Step.INSTALLING), steps())
        assertTrue("time to read, and to stop", ship(Member.CORE).stoppable && sessions().none { given(it.sessionId) })
        fleet.stopAll()
        one.finish()
        assertTrue(sessions().isEmpty())
        assertNull(app.getSharedPreferences("fleet", 0).getString("leaving", null))
        seen.clear()
        one = fleet.installNow(Member.CORE)
        wait { ship(Member.CORE).step == Step.INSTALLING && sessions().isNotEmpty() }
        wait { pass(100); ship(Member.CORE).given }
        // The file, already checked, is not downloaded twice.
        assertEquals(listOf(Step.QUEUED, Step.INSTALLING), steps())
        assertEquals("0.2.0", app.getSharedPreferences("fleet", 0).getString("leaving", null))
        assertFalse(one.isCompleted)
    }

    @Test
    fun coreSaysItIsBack() {
        fun back(asked: Boolean) = Fleet(app, scope, store, Links(app, scope), app.notices).also {
            app.getSharedPreferences("fleet", 0).edit().putString("leaving", "0.2.0").putBoolean("leaving-asked", asked).commit()
            it.start()
            it.returned()
        }
        assertNull("the update did not happen", back(true).state.value.renewed)
        packages.installPackage(info(Member.CORE, "0.2.0", 2))
        assertEquals("0.2.0", back(false).state.value.renewed)
        assertTrue("in automatic mode, not a word", notices.isEmpty())
        val here = back(true)
        assertEquals("Sindry Core est à jour", notices.single().extras.getString("android.title"))
        here.shown()
        assertTrue(notices.isEmpty())
        assertEquals("0.2.0", here.state.value.renewed)
        here.forgetRenewed()
        assertNull(here.state.value.renewed)
        assertNull("told once", Fleet(app, scope, store, Links(app, scope), app.notices).also { it.start() }.state.value.renewed)
    }

    @Test
    fun coreWaitsForWallpapersAndSaysIt() {
        late(Member.WALLPAPERS)
        late(Member.CORE)
        check()
        val all = fleet.installAll()
        settle(Member.WALLPAPERS)
        wait { ship(Member.CORE).step == Step.RESTING }
        pass(fleet.rest)
        settle(Member.CORE)
        all.finish()
        assertTrue(fleet.state.value.late.isEmpty())
    }

    @Test
    fun comparesNumbers() {
        assertTrue(Release.newer("0.10.0", "0.9.0"))
        assertTrue(Release.newer("1.0.1", "1.0"))
        assertFalse(Release.newer("0.9.0", "0.9.0"))
        assertFalse(Release.newer("beta", "0.9.0"))
    }
}
