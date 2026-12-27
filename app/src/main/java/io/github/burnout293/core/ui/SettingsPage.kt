package io.github.burnout293.core.ui

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.BuildConfig
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.R
import io.github.burnout293.core.data.LookStyle
import io.github.burnout293.core.data.UpdateMode

/** Provisional order: the model shared by all the apps is being chosen. Each part stands alone. */
@Composable
fun SettingsPage(activity: MainActivity, runner: Runner) {
    val shell = LocalShell.current
    Column(Modifier.fillMaxSize()) {
        TopBar("Réglages") { shell.back() }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = bottomRoom())) {
            UpdatesPart()
            LookPart()
            BackupPart(runner)
            Section("Diagnostic", "L’état et les plantages de chaque appli, avec un rapport à copier.") { PillButton("Voir le diagnostic") { shell.go(Screen.Diagnostic) } }
            Section("Mise en route") { SetupSteps(activity, runner) }
            Section("À propos") {
                Text("Version ${BuildConfig.VERSION_NAME}", style = Type.body)
                Hint("Core interroge GitHub et ne lui envoie rien sur toi ni sur ton téléphone. Icônes Lucide (ISC), police Archivo (OFL).", Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun UpdatesPart() {
    val store = LocalApp.current.store
    val config = LocalConfig.current
    Section("Mises à jour", "Un seul réglage pour toutes les applis Sindry.") {
        Choices(UpdateMode.entries.map { it to it.label }, config.mode) { mode -> store.edit { it.copy(mode = mode) } }
        val what = when (config.mode) {
            UpdateMode.AUTO -> if (Build.VERSION.SDK_INT >= 31) "Une fois par jour, Core cherche les nouvelles versions et les installe quand l’écran est éteint. Si Android veut une confirmation, Core te prévient." else "Une fois par jour, Core cherche les nouvelles versions et te prévient : ton Android demande toujours de confirmer."
            UpdateMode.TELL -> "Une fois par jour, Core cherche les nouvelles versions et te prévient. Rien n’est téléchargé sans toi."
            UpdateMode.OFF -> "Core ne cherche rien, sauf si tu le lui demandes."
        }
        Hint(what, Modifier.padding(top = 10.dp, bottom = 6.dp))
        if (config.mode == UpdateMode.AUTO) SwitchLine("Utiliser les données mobiles", config.mobile) { on -> store.edit { it.copy(mobile = on) } }
    }
}

/** Offered in the place of the colour of the wallpaper. */
private val COLORS = listOf(0xFF5B6CF0 to "Bleu", 0xFF22A9B5 to "Turquoise", 0xFF3FA35B to "Vert", 0xFFE09B2D to "Orange", 0xFFD9506E to "Rose", 0xFF9A5BE0 to "Violet")

@Composable
private fun LookPart() {
    val store = LocalApp.current.store
    val config = LocalConfig.current
    val look = LocalLook.current
    Section("Apparence") {
        Choices(LookStyle.entries.map { it to it.label }, config.style) { style -> store.edit { it.copy(style = style) } }
        if (config.style == LookStyle.WALLPAPER) {
            Text("Couleur", Modifier.padding(top = 18.dp, bottom = 8.dp), style = Type.label)
            Flow {
                Chip("Du fond d’écran", config.color == null) { store.edit { it.copy(color = null) } }
                COLORS.forEach { (color, name) ->
                    val on = config.color == color.toInt()
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).selectable(on, role = Role.RadioButton) { store.edit { it.copy(color = color.toInt()) } }.semantics { contentDescription = name }
                            .then(if (on) Modifier.border(2.dp, look.accent, CircleShape) else Modifier),
                        Alignment.Center,
                    ) { Box(Modifier.size(32.dp).background(Color(color), CircleShape)) }
                }
            }
        }
        SwitchLine("Même apparence pour toutes les applis", config.shared) { on -> store.edit { it.copy(shared = on) } }
        Hint("Chaque appli retrouve la sienne quand tu l’éteins.")
    }
}

@Composable
private fun BackupPart(runner: Runner) {
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri: Uri? -> uri?.let(runner::save) }
    val restore = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? -> uri?.let(runner::restore) }
    Section("Sauvegarde", "Les réglages de toutes les applis dans un seul fichier, sans mot de passe ni clé.") {
        Flow {
            PillButton("Enregistrer", glyph = R.drawable.g_download) { save.launch("sindry-reglages.json") }
            PillButton("Remettre", glyph = R.drawable.g_upload) { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
        }
        if (runner.saving) Text("En cours…", Modifier.padding(top = 12.dp), style = Type.body)
        runner.report.forEach { Text(it, Modifier.padding(top = 10.dp), style = Type.small) }
    }
}
