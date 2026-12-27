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
import androidx.test.core.app.ActivityScenario
import io.github.burnout293.core.data.LookStyle
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.data.UpdateMode
import io.github.burnout293.core.link.AppLink
import io.github.burnout293.core.link.Crashes
import java.io.File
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
        shadowOf(app).grantPermissions(AppLink.PERMISSION)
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

    @Test
    fun settings() {
        open()
        screen.onNodeWithContentDescription("Réglages").performClick()
        touch("Automatique")
        assertEquals(UpdateMode.AUTO, app.store.config.value.mode)
        screen.onNodeWithText("Utiliser les données mobiles").assertIsDisplayed()
        shot("5-reglages")
        screen.onNodeWithText("Couleurs du fond").performScrollTo().performClick()
        screen.onNodeWithContentDescription("Vert").performScrollTo().performClick()
        assertEquals(LookStyle.WALLPAPER, app.store.config.value.style)
        assertEquals(0xFF3FA35B.toInt(), app.store.config.value.color)
        screen.onNodeWithText("Même apparence pour toutes les applis").performScrollTo().performClick()
        assertTrue(app.store.config.value.shared)
        shot("6-apparence")
    }

    @Test
    fun diagnostic() {
        Robolectric.buildContentProvider(CoreLink::class.java).create("${RuntimeEnvironment.getApplication().packageName}.core")
        Crashes.write(app, "0.1.0", IllegalStateException("x"))
        open()
        screen.onNodeWithContentDescription("Réglages").performClick()
        screen.onNodeWithText("Voir le diagnostic").performScrollTo().performClick()
        screen.waitUntil(15_000) { screen.onAllNodesWithText("Copier le rapport").fetchSemanticsNodes().isNotEmpty() }
        screen.onNodeWithText("1 plantage").performScrollTo().assertIsDisplayed()
        shot("7-diagnostic")
        screen.onNodeWithText("Copier le rapport").performScrollTo().performClick()
        val copied = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text
        assertTrue(copied.contains("Sindry Launcher : 0.3.0 (légère)") && copied.contains("Ne parle pas encore avec Core."))
    }
}
