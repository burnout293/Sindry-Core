package io.github.burnout293.core

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import io.github.burnout293.core.data.Backup
import io.github.burnout293.core.data.LookStyle
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.data.UpdateMode
import io.github.burnout293.core.link.Crashes
import io.github.burnout293.core.update.Fleet
import io.github.burnout293.core.update.FleetState
import io.github.burnout293.core.update.Step
import io.github.burnout293.core.ui.Part
import io.github.burnout293.core.ui.Topic
import io.github.burnout293.core.ui.find
import io.github.burnout293.core.ui.promised
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Goes through the real screens, without a connection. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w411dp-h914dp-xxhdpi", application = CoreApp::class)
class ScreensTest {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app get() = RuntimeEnvironment.getApplication() as CoreApp
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun there(member: Member, version: String) = shadowOf(app.packageManager).installPackage(PackageInfo().apply {
        packageName = member.pkg
        versionName = version
        applicationInfo = ApplicationInfo().apply { packageName = member.pkg }
    })

    private fun open(welcomed: Boolean = true, allowed: Boolean = true) {
        there(Member.LAUNCHER, "0.3.0-legere")
        there(Member.WALLPAPERS, "0.3.2")
        there(Member.NEWS, "0.4.0")
        shadowOf(app.packageManager).setCanRequestPackageInstalls(allowed)
        val releases = listOf(Member.LAUNCHER to "0.3.0", Member.WALLPAPERS to "0.4.0", Member.NEWS to "0.4.1", Member.EXPLORER to "1.3.0", Member.CORE to "0.1.0").joinToString(",") { (member, version) ->
            fun one(version: String, day: String, notes: String) = """{"version":"$version","day":"$day","notes":"$notes","files":[{"name":"sindry-${member.id}-$version.apk","address":"https://github.com/${member.repository}/releases/download/v$version/a.apk","size":5400000,"sha256":null}]}"""
            """"${member.id}":[${one(version, "2026-12-27", "- Mises à jour depuis GitHub.\\n- Une deuxième nouveauté, **inventée** pour les essais, qui tient sur deux lignes.")},${one("0.0.9", "2026-12-26", "Avant.")}]"""
        }
        File(app.noBackupFilesDir, "releases.json").writeText("{$releases}")
        app.getSharedPreferences("fleet", 0).edit().putLong("checked", System.currentTimeMillis() - 1_200_000).commit()
        app.store.edit { it.copy(welcomed = welcomed) }
        // Read when Core starts.
        CoreApp::class.java.getDeclaredField("fleet\$delegate").apply { isAccessible = true }.set(app, lazy { io.github.burnout293.core.update.Fleet(app, app.scope, app.store, app.links, app.notices).also { it.start() } })
        scenario = ActivityScenario.launch(MainActivity::class.java)
        screen.waitForIdle()
    }

    @After
    fun close() {
        scenario?.close()
    }

    /** Keeps a picture with -Pshots=folder; a gradient stands for the wallpaper. */
    private fun shot(name: String) {
        val folder = System.getProperty("shots") ?: return
        screen.waitForIdle()
        scenario!!.onActivity { activity ->
            val view = activity.window.decorView
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(picture)
            canvas.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, view.width.toFloat(), view.height.toFloat(), intArrayOf(0xFF1B2A6B.toInt(), 0xFF7B5CFF.toInt(), 0xFF22A9B5.toInt()), null, Shader.TileMode.CLAMP) })
            view.draw(canvas)
            File(folder).mkdirs()
            File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun touch(text: String) = screen.onNodeWithText(text).performClick()

    @Test
    fun apps() {
        open()
        screen.onNodeWithText("2 nouvelles versions").assertIsDisplayed()
        screen.onNodeWithText("Tout mettre à jour (11 Mo)").assertIsDisplayed()
        screen.onNodeWithText("Pas installée").assertIsDisplayed()
        shot("1-liste")
        screen.onNodeWithContentDescription("Installer Sindry Explorer").assertIsDisplayed()
        touch("Sindry Icon Pack")
        screen.onNodeWithText("Aucune version en ligne pour l’instant.").assertIsDisplayed()
        assertTrue("nothing to install yet", screen.onAllNodesWithText("Installer", substring = true).fetchSemanticsNodes().isEmpty())
        shot("19-icon-pack")
        screen.onNodeWithContentDescription("Retour").performClick()
        screen.waitForIdle()
        touch("Sindry News")
        screen.onNodeWithText("Mettre à jour (5 Mo)").assertIsDisplayed()
        shot("2-fiche")
        touch("Propriétés Android")
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, shadowOf(app).nextStartedActivity.action)
        touch("0.0.9")
        screen.onNodeWithText("Avant.").performScrollTo().assertIsDisplayed()
        screen.onNodeWithContentDescription("Retour").performClick()
        screen.onNodeWithText("2 nouvelles versions").assertIsDisplayed()
    }

    /** Puts the fleet in a state that only Android can give. */
    private fun during(member: Member, step: Step, queue: List<Member> = listOf(member), percent: Int = 0, given: Boolean = false) {
        val flow = Fleet::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(app.fleet)
        @Suppress("UNCHECKED_CAST")
        (flow as MutableStateFlow<FleetState>).update { now ->
            val ships = now.ships.mapValues { (one, ship) ->
                if (one == member) ship.copy(step = step, percent = percent, given = given) else ship.copy(step = if (one in queue) Step.QUEUED else Step.NONE)
            }
            now.copy(ships = ships, queue = queue)
        }
        screen.waitForIdle()
    }

    @Test
    fun aSeriesSaysWhereItIs() {
        open()
        val queue = listOf(Member.NEWS, Member.WALLPAPERS, Member.CORE)
        during(Member.NEWS, Step.LOADING, queue, percent = 42)
        screen.onNodeWithText("Téléchargement, 42 %").assertIsDisplayed()
        screen.onNodeWithText("Dans la file, après News").assertIsDisplayed()
        screen.onNodeWithText("Tout arrêter").assertIsDisplayed()
        screen.onNodeWithContentDescription("Arrêter Sindry Wallpapers").assertIsDisplayed()
        shot("13-serie")
        during(Member.NEWS, Step.CHECKING, queue)
        screen.onNodeWithText("Contrôle du fichier").assertIsDisplayed()
        during(Member.NEWS, Step.WAITING, queue)
        screen.onNodeWithText("Répondre").assertIsDisplayed()
        shot("14-question")
        touch("Passer")
        assertEquals(Step.NONE, app.fleet.state.value.ship(Member.NEWS).step)
        during(Member.NEWS, Step.WAITING, queue)
        touch("Tout arrêter")
        screen.waitForIdle()
        assertTrue(!app.fleet.state.value.busy)
        screen.onNodeWithText("Tout mettre à jour (11 Mo)").assertIsDisplayed()
    }

    @Test
    fun coreSaysThatItCloses() {
        open()
        during(Member.CORE, Step.INSTALLING)
        screen.onNodeWithText("Core s’installe").assertIsDisplayed()
        screen.onNodeWithText("Arrêter").assertIsDisplayed()
        during(Member.CORE, Step.INSTALLING, given = true)
        screen.onNodeWithText("Android installe : ça ne peut plus s’arrêter.").assertIsDisplayed()
        assertTrue(screen.onAllNodesWithText("Arrêter").fetchSemanticsNodes().isEmpty())
        shot("15-core")
        screen.onAllNodesWithText("Sindry Core")[1].performClick()
        screen.waitForIdle()
        shot("16-core-fiche")
    }

    @Test
    fun coreSaysThatItIsBack() {
        app.getSharedPreferences("fleet", 0).edit().putString("leaving", BuildConfig.VERSION_NAME).commit()
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).versionName = BuildConfig.VERSION_NAME
        open()
        screen.onNodeWithText("Sindry Core est à jour, version ${BuildConfig.VERSION_NAME}").assertIsDisplayed()
        shot("17-core-revenue")
        screen.onNodeWithContentDescription("Fermer ce message").performClick()
        screen.waitForIdle()
        assertTrue(app.fleet.state.value.renewed == null)
    }

    @Test
    fun aSeriesFitsWithLargeText() {
        RuntimeEnvironment.setFontScale(2f)
        open()
        during(Member.NEWS, Step.WAITING, listOf(Member.NEWS, Member.WALLPAPERS))
        shot("18-question-grand-texte")
        screen.onNodeWithText("Passer").performScrollTo().assertIsDisplayed()
        screen.onNodeWithText("Tout arrêter").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theLightLauncherSaysSo() {
        open()
        touch("Sindry Launcher")
        screen.onNodeWithText("Version 0.3.0 installée · édition légère").assertIsDisplayed()
    }

    @Test
    fun welcome() {
        open(welcomed = false, allowed = false)
        screen.onNodeWithText("Mise en route").assertIsDisplayed()
        shot("3-premier-lancement")
        screen.onAllNodesWithText("Activer")[0].performClick()
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, shadowOf(app).nextStartedActivity.action)
        touch("Terminé")
        screen.waitForIdle()
        assertTrue(app.store.config.value.welcomed)
    }

    @Test
    fun asksForTheAgreementFirst() {
        open(allowed = false)
        touch("Tout mettre à jour (11 Mo)")
        screen.onNodeWithText("Ton accord d’abord").assertIsDisplayed()
        shot("4-accord")
        touch("Donner mon accord")
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, shadowOf(app).nextStartedActivity.action)
        assertTrue(!app.fleet.state.value.busy)
    }

    private fun settings(page: String? = null) {
        screen.onNodeWithContentDescription("Réglages").performClick()
        if (page != null) screen.onNodeWithText(page).performScrollTo().performClick()
        screen.waitForIdle()
    }

    private fun back() {
        screen.onNodeWithContentDescription("Retour").performClick()
        screen.waitForIdle()
    }

    @Test
    fun settingsShowTheirState() {
        open()
        settings()
        screen.onNodeWithText("Prévenir, 2 nouvelles versions").performScrollTo().assertIsDisplayed()
        shot("5-reglages")
        screen.onNodeWithText("Mises à jour").performScrollTo().performClick()
        touch("Automatique")
        assertEquals(UpdateMode.AUTO, app.store.config.value.mode)
        screen.onNodeWithText("Utiliser les données mobiles").performScrollTo().performClick()
        assertTrue(app.store.config.value.mobile)
        shot("8-mises-a-jour")
        back()
        screen.onNodeWithText("Automatique, 2 nouvelles versions").assertIsDisplayed()
        back()
        screen.onNodeWithText("2 nouvelles versions").assertIsDisplayed()
    }

    @Test
    fun look() {
        open()
        settings("Apparence")
        shot("6-apparence")
        touch("Couleurs du fond")
        screen.onNodeWithContentDescription("Vert").performScrollTo().performClick()
        assertEquals(LookStyle.WALLPAPER, app.store.config.value.style)
        assertEquals(0xFF3FA35B.toInt(), app.store.config.value.color)
        screen.onNodeWithText("Même apparence pour toutes les applis").performScrollTo().performClick()
        assertTrue(app.store.config.value.shared)
        shot("6-apparence-couleur")
        back()
        screen.onNodeWithText("Couleurs du fond, pour toutes les applis").assertIsDisplayed()
    }

    @Test
    fun everyPageOpens() {
        open()
        settings()
        Topic.entries.forEach { topic ->
            screen.onNodeWithText(topic.title).performScrollTo().performClick()
            screen.waitForIdle()
            if (topic != Topic.LOOK && topic != Topic.UPDATES && topic != Topic.DIAGNOSTIC) shot("9-${topic.name.lowercase()}")
            screen.onNodeWithContentDescription("Chercher un réglage").assertIsDisplayed()
            back()
        }
    }

    /** What the search promises must be on the page, whatever is renamed later. */
    @Test
    fun theSearchTellsTheTruth() {
        open()
        app.store.edit { it.copy(mode = UpdateMode.AUTO, style = LookStyle.WALLPAPER) }
        settings()
        Topic.entries.forEach { topic ->
            screen.onNodeWithText(topic.title).performScrollTo().performClick()
            screen.waitForIdle()
            // The title of the page, and the first part, which has none of its own.
            promised(topic).filter { it.name != topic.title && it.name != Part.MODE }.forEach { one ->
                val there = screen.onAllNodesWithText(one.name).fetchSemanticsNodes().isNotEmpty() || (one.name == "Copier le rapport" || one.name == "Effacer les plantages" || one.name == "Ajouter la tuile rapide")
                assertTrue("${topic.title} : ${one.name}", there)
            }
            back()
        }
    }

    @Test
    fun searchLeadsToTheRightPlace() {
        open()
        settings()
        screen.onNodeWithText("Chercher un réglage").performClick()
        screen.onNodeWithContentDescription("Chercher un réglage").performTextInput("licence")
        screen.waitForIdle()
        shot("10-recherche")
        touch("Composants et licences")
        screen.onNodeWithText("Composants et licences").assertIsDisplayed()
        back()
        // Neither the search nor its words come back.
        screen.onNodeWithText("L’appli").performScrollTo().assertIsDisplayed()
        screen.onNodeWithText("Chercher un réglage").performScrollTo().performClick()
        screen.onNodeWithText("Mise en route").assertIsDisplayed()
        screen.onNodeWithContentDescription("Chercher un réglage").performTextInput("zzz")
        screen.onNodeWithText("Aucun réglage avec ce mot. Essaie par exemple « wifi », « couleur » ou « tuile ».").assertIsDisplayed()
    }

    @Test
    fun searchForgivesAccentsAndHyphens() {
        assertEquals(Topic.entries.toList(), find("  ").map { it.topic })
        assertEquals(Topic.UPDATES, find("wifi").first().topic)
        assertEquals(find("MISES À JOUR"), find("mises a jour"))
        assertEquals("a page comes first", "Apparence", find("apparence").first().name)
        assertEquals("Exporter", find("export").first().name)
        assertTrue(find("zzz").isEmpty())
    }

    @Test
    fun largeTextStillFits() {
        RuntimeEnvironment.setFontScale(2f)
        open()
        settings()
        shot("11-grand-texte")
        screen.onNodeWithText("À propos").performScrollTo().performClick()
        screen.onNodeWithText("Page sur GitHub").performScrollTo().performClick()
        assertEquals("https://github.com/burnout293/Sindry-Core", shadowOf(app).nextStartedActivity.dataString)
        back()
        screen.onNodeWithText("Apparence").performScrollTo().performClick()
        shot("11-grand-texte-apparence")
    }

    @Test
    fun askedBeforeReplacing() {
        Robolectric.buildContentProvider(CoreLink::class.java).create("${app.packageName}.core")
        open()
        val file = android.net.Uri.parse("content://files/a.json")
        val backup = Backup(mapOf(Member.CORE to Backup.Part("0.1.0", "{\"style\":\"INK\"}"), Member.EXPLORER to Backup.Part("1.3.0", "{}")))
        shadowOf(app.contentResolver).registerInputStream(file, backup.toJson(java.time.LocalDate.of(2026, 12, 27)).byteInputStream())
        settings("Sauvegarde")
        touch("Restaurer")
        answer(file)
        screen.waitUntil(10_000) { screen.onAllNodesWithText("Remplacer les réglages ?").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(LookStyle.GLASS, app.store.config.value.style)
        shot("12-restaurer")
        touch("Remplacer")
        screen.waitUntil(10_000) { screen.onAllNodesWithText("Core : réglages remis.").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(LookStyle.INK, app.store.config.value.style)
        screen.onNodeWithText("Explorer : pas installée, laissée de côté.").performScrollTo().assertIsDisplayed()
    }

    /** The file the user picks in Android's page. */
    private fun answer(file: android.net.Uri) {
        scenario!!.onActivity { activity ->
            val asked = shadowOf(activity).nextStartedActivityForResult
            shadowOf(activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, android.content.Intent().setData(file))
        }
    }

    @Test
    fun diagnostic() {
        Robolectric.buildContentProvider(CoreLink::class.java).create("${app.packageName}.core")
        Crashes.write(app, "0.1.0", IllegalStateException("x"))
        open()
        settings("Diagnostic")
        screen.waitUntil(15_000) { screen.onAllNodesWithText("Copier le rapport").fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText("1 plantage").performScrollTo().assertIsDisplayed()
        shot("7-diagnostic")
        screen.onNodeWithText("Copier le rapport").performScrollTo().performClick()
        val copied = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text
        assertTrue(copied.contains("Sindry Launcher : 0.3.0 (légère)") && copied.contains("Ne parle pas encore avec Core."))
    }
}
