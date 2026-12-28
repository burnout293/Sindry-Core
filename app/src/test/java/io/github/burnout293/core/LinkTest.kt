package io.github.burnout293.core

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import io.github.burnout293.core.data.Backup
import io.github.burnout293.core.data.Links
import io.github.burnout293.core.data.LookStyle
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.data.Report
import io.github.burnout293.core.link.AppLink
import io.github.burnout293.core.link.AppLink.Companion.text
import io.github.burnout293.core.link.Crashes
import io.github.burnout293.core.link.Hub
import io.github.burnout293.core.ui.ago
import io.github.burnout293.core.ui.plain
import io.github.burnout293.core.ui.written
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowBinder

/** Never ready. */
class SlowHub : AppLink() {
    override fun busy(): String? {
        Thread.sleep(20_000)
        return null
    }
    override fun lines(): List<String> = emptyList()
    override fun export() = ""
    override fun restore(text: String) = false
}

/** Robolectric says yes to everyone: here, only an app is of its own family. */
@Implements(className = "android.app.ApplicationPackageManager")
class Signed : ShadowApplicationPackageManager() {
    @Implementation
    override fun checkSignatures(one: Int, other: Int) = if (one == other) PackageManager.SIGNATURE_MATCH else PackageManager.SIGNATURE_NO_MATCH

    @Implementation
    override fun checkSignatures(one: String, other: String) = if (impostor) PackageManager.SIGNATURE_NO_MATCH else PackageManager.SIGNATURE_MATCH

    companion object {
        /** The app that has the name of Core is signed by someone else. */
        var impostor = false
    }
}

/** What the apps say to each other. */
@RunWith(RobolectricTestRunner::class)
@Config(application = CoreApp::class, shadows = [Signed::class])
class LinkTest {
    private val app get() = RuntimeEnvironment.getApplication() as CoreApp
    private val links get() = Links(app, app.scope)

    private fun <T> run(what: suspend () -> T): T = runBlocking(Dispatchers.Default) { what() }

    private fun core(on: Boolean) = shadowOf(app.packageManager).installPackage(PackageInfo().apply {
        packageName = Hub.CORE
        applicationInfo = ApplicationInfo().apply {
            packageName = Hub.CORE
            enabled = on
        }
    })

    /** Another app, signed by someone else, is the one that calls. */
    private fun stranger() = ShadowBinder.setCallingUid(12345)

    @After
    fun close() {
        ShadowBinder.reset()
        Signed.impostor = false
    }

    @Before
    fun prepare() {
        core(true)
        app.store.edit { it.copy(welcomed = true) }
        Robolectric.buildContentProvider(PretendLink::class.java).create("${Member.NEWS.pkg}.core")
        Robolectric.buildContentProvider(HubProvider::class.java).create(Hub.AUTHORITY)
        PretendLink.settings = "{\"a\":1}"
        PretendLink.doing = null
    }

    @Test
    fun strangersAreSentAway() {
        val link = Robolectric.buildContentProvider(PretendLink::class.java).create("x.core").get()
        val hub = Robolectric.buildContentProvider(HubProvider::class.java).create("x.hub").get()
        assertTrue(hub.call("relay", null, null).getBoolean("on"))
        stranger()
        assertThrows(SecurityException::class.java) { link.call("export", null, null) }
        assertThrows(SecurityException::class.java) { hub.call("relay", null, null) }
        assertNull(link.query(Uri.EMPTY, null, null, null, null))
        assertThrows(FileNotFoundException::class.java) { link.openFile(Uri.EMPTY, "r") }
    }

    @Test
    fun theLastAnswerOfCoreStands() {
        assertFalse("never asked", Hub.relayed(app))
        assertTrue(Hub.relays(app))
        stranger() // Core refuses to answer.
        assertTrue(Hub.relays(app))
        assertTrue(Hub.relayed(app))
        core(false)
        assertFalse("turned off", Hub.relays(app))
        core(true)
        assertFalse("what it said left with it", Hub.relayed(app))
        ShadowBinder.reset()
        assertTrue(Hub.relays(app))
        shadowOf(app.packageManager).deletePackage(Hub.CORE)
        assertFalse(Hub.relayed(app))
        assertNull(Hub.looked(app))
    }

    @Test
    fun coreTakesOverOnlyOnceStarted() {
        app.store.edit { it.copy(welcomed = false) }
        assertFalse(Hub.relays(app))
        app.store.edit { it.copy(welcomed = true) }
        assertTrue(Hub.relays(app))
    }

    @Test
    fun anImpostorIsNotCore() {
        app.store.edit { it.copy(shared = true) }
        assertTrue(Hub.relays(app))
        Signed.impostor = true
        assertFalse(Hub.relayed(app))
        assertFalse(Hub.relays(app))
        assertNull(Hub.look(app))
    }

    @Test
    fun saysWhen() {
        assertEquals(listOf("à l’instant", "à l’instant", "il y a 1 minute", "il y a 20 minutes", "il y a 1 heure", "il y a 3 jours"), listOf(-5_000L, 59_000, 60_000, 1_200_000, 3_600_000, 3 * 86_400_000L).map(::ago))
    }

    @Test
    fun aSlowCoreIsNotWaitedFor() {
        Robolectric.buildContentProvider(SlowHub::class.java).create(Hub.AUTHORITY)
        val start = System.nanoTime()
        assertFalse(Hub.relays(app))
        assertTrue(System.nanoTime() - start < 7_000_000_000)
    }

    @Test
    fun tooLongIsRefused() {
        assertEquals("abc", "abc".byteInputStream().text(3))
        assertNull("abcd".byteInputStream().text(3))
    }

    @Test
    fun anUnknownQuestionGetsAnAnswer() {
        val link = Robolectric.buildContentProvider(PretendLink::class.java).create("x.core").get()
        assertFalse(link.call("dance", null, null).getBoolean("ok"))
        assertFalse("a file is missing", link.call("export", null, Bundle()).getBoolean("ok"))
    }

    @Test
    fun settingsGoAndComeBack() {
        assertEquals("{\"a\":1}", run { links.export(Member.NEWS) })
        assertTrue(run { links.restore(Member.NEWS, "{\"a\":2}") } is Links.Answer.Yes)
        assertEquals("{\"a\":2}", PretendLink.settings)
        assertTrue(run { links.restore(Member.NEWS, "autre chose") } is Links.Answer.No)
        assertEquals("{\"a\":2}", PretendLink.settings)
        assertNull("not there", run { links.export(Member.EXPLORER) })
        assertTrue(app.cacheDir.listFiles().orEmpty().none { it.name.startsWith("link-") })
    }

    @Test
    fun coreAnswersToo() {
        val saved = run { links.export(Member.CORE) }!!
        app.store.edit { it.copy(style = LookStyle.INK) }
        assertTrue(run { links.restore(Member.CORE, saved) } is Links.Answer.Yes)
        assertEquals(LookStyle.GLASS, app.store.config.value.style)
        app.store.edit { it.copy(style = LookStyle.INK) }
        listOf("pas du JSON", "{}", "[]", "{\"theme\":1}").forEach { assertFalse(it, app.store.restore(it)) }
        assertEquals("nothing changed", LookStyle.INK, app.store.config.value.style)
    }

    @Test
    fun oneFileForAll() {
        val backup = Backup(mapOf(Member.NEWS to Backup.Part("0.4.1", "{\"texte\":\"é \\\"\"}"), Member.CORE to Backup.Part("0.1.0", "{}")))
        assertEquals(backup, Backup.read(backup.toJson(LocalDate.of(2026, 12, 27))))
        // Made before the icon pack came: the rest is still there, and nothing is invented for it.
        assertFalse(Member.ICON_PACK in Backup.read(backup.toJson(LocalDate.of(2026, 12, 27)))!!.parts)
        // An app that this version of Core does not know is passed over.
        val later = Backup(mapOf(Member.NEWS to Backup.Part("0.4.1", "{}"), Member.ICON_PACK to Backup.Part("0.1.0", "{\"a\":1}"))).toJson(LocalDate.of(2026, 12, 28))
        assertEquals("{\"a\":1}", Backup.read(later)!!.parts.getValue(Member.ICON_PACK).settings)
        assertEquals(setOf(Member.NEWS), Backup.read(later.replace("icon-pack", "appli-future"))!!.parts.keys)
        assertNull(Backup.read("{}"))
        assertNull(Backup.read("texte"))
        assertNull(Backup.read("{\"format\":\"sindry\",\"version\":2,\"apps\":{}}"))
    }

    @Test
    fun theLookIsSharedOnlyWhenAsked() {
        assertTrue(Hub.relays(app))
        assertNull(Hub.look(app))
        app.store.edit { it.copy(shared = true, style = LookStyle.INK, color = 5) }
        assertEquals(Hub.Common("INK", null), Hub.look(app))
        app.store.edit { it.copy(style = LookStyle.WALLPAPER) }
        assertEquals(Hub.Common("WALLPAPER", 5), Hub.look(app))
    }

    @Test
    fun crashesKeepNoMessage() {
        repeat(7) { Crashes.write(app, "0.1.$it", IllegalStateException("/storage/secret.txt", RuntimeException("adresse"))) }
        val report = run { links.report(Member.CORE) }
        assertEquals(5, report.crashes.size)
        assertEquals("0.1.6", report.crashes.first().version)
        val text = written(app.fleet.state.value, mapOf(Member.CORE to report, Member.NEWS to Report(false)))
        assertTrue(text.contains("java.lang.IllegalStateException") && text.contains("Causé par java.lang.RuntimeException") && text.contains("5 plantages"))
        assertFalse(text.contains("secret") || text.contains("adresse"))
        run { links.clear(Member.CORE) }
        assertEquals(0, run { links.report(Member.CORE) }.crashes.size)
        File(app.noBackupFilesDir, "crashes.json").writeText("abîmé")
        assertEquals(0, run { links.report(Member.CORE) }.crashes.size)
    }

    @Test
    fun notesLoseTheirMarks() = assertEquals("Titre\n• Un lien et du gras", plain("## Titre\n- Un [lien](https://a.b) et du **gras**\n"))
}
