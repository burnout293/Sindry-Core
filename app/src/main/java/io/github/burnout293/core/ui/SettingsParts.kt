package io.github.burnout293.core.ui

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.BuildConfig
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.R
import io.github.burnout293.core.data.LookStyle
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.data.UpdateMode
import io.github.burnout293.core.tiles.UpdateTile

/** What each page of the settings holds. The names and titles are also in [find]. */
@Composable
fun TopicParts(topic: Topic, activity: MainActivity, runner: Runner) = when (topic) {
    Topic.SETUP -> TopicPart(null, "Chaque étape est facultative.") { SetupSteps(activity, runner) }
    Topic.DIAGNOSTIC -> DiagnosticParts(runner)
    Topic.LOOK -> LookParts()
    Topic.TILE -> TileParts(runner)
    Topic.UPDATES -> UpdateParts()
    Topic.BACKUP -> BackupParts(runner)
    Topic.ABOUT -> AboutParts(runner)
}

/** Offered in the place of the colour of the wallpaper. */
private val COLORS = listOf(0xFF5B6CF0 to "Bleu", 0xFF22A9B5 to "Turquoise", 0xFF3FA35B to "Vert", 0xFFE09B2D to "Orange", 0xFFD9506E to "Rose", 0xFF9A5BE0 to "Violet")

@Composable
private fun LookParts() {
    val app = LocalApp.current
    val store = app.store
    val config = LocalConfig.current
    val look = LocalLook.current
    val wallpaper by app.wallpaper.accent.collectAsState()
    TopicPart(null) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LookStyle.entries.forEach { style ->
                val on = style == config.style
                Column(
                    Modifier.weight(1f).selectable(on, role = Role.RadioButton) { store.edit { it.copy(style = style) } }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.border(2.dp, if (on) look.accent else Color.Transparent, RoundedCornerShape(16.dp)).padding(4.dp)) { LookPreview(style, config.color ?: wallpaper) }
                    Text(style.label, style = if (on) Type.small.copy(fontWeight = Type.label.fontWeight) else Type.small, textAlign = TextAlign.Center)
                }
            }
        }
        val what = when (config.style) {
            LookStyle.GLASS -> if (Build.VERSION.SDK_INT >= 31) "Ton fond d’écran, flouté et assombri, derrière Core." else "Ton fond d’écran, assombri, derrière Core."
            LookStyle.INK -> "Un bleu nuit uni. Tes choix ressortent en jaune."
            LookStyle.WALLPAPER -> if (config.color == null) "Des teintes tirées de ton fond d’écran. Elles changent avec lui." else "Des teintes tirées de la couleur choisie."
        }
        Text(what, Modifier.padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.small, color = look.dim)
    }
    if (config.style == LookStyle.WALLPAPER) TopicPart(Part.COLOR) {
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
    TopicPart(Part.SHARED) {
        SwitchLine("Même apparence pour toutes les applis", config.shared) { on -> store.edit { it.copy(shared = on) } }
        Hint("Pour les applis dont la version parle avec Core. Chacune retrouve son apparence quand tu l’éteins.")
    }
}

@Composable
private fun TileParts(runner: Runner) {
    val app = LocalApp.current
    val added by app.tiles.added.collectAsState()
    val now by app.fleet.state.collectAsState()
    val face = UpdateTile.face(now)
    TopicPart(null, "Voici ce qu’elle donne en ce moment dans le volet d’Android.") {
        PanelPreview(face.detail, face.on)
        if (added) Fact("Dans ton volet") else PillButton("Ajouter la tuile", Modifier.padding(top = 8.dp)) { runner.addTile() }
    }
    TopicPart(Part.TILE_DOES) {
        Fact("Allumée quand de nouvelles versions attendent")
        Fact("Un appui : met tout à jour, ou cherche s’il n’y a rien à installer")
        Fact("Core s’ouvre quand Android doit te demander une confirmation")
        Fact("Un appui long : ouvre Core")
    }
}

@Composable
private fun UpdateParts() {
    val app = LocalApp.current
    val store = app.store
    val config = LocalConfig.current
    val now by app.fleet.state.collectAsState()
    TopicPart(null, "Un seul réglage pour toutes les applis Sindry que Core met à jour.") {
        UpdateMode.entries.forEach { mode ->
            val what = when (mode) {
                UpdateMode.AUTO -> if (Build.VERSION.SDK_INT >= 31) "Cherche une fois par jour, puis installe quand l’écran est éteint. Si Android veut une confirmation, Core te prévient." else "Cherche une fois par jour et te prévient : ton Android demande toujours de confirmer."
                UpdateMode.TELL -> "Cherche une fois par jour et te prévient. Rien n’est téléchargé sans toi."
                UpdateMode.OFF -> "Ne cherche que si tu touches « Vérifier maintenant »."
            }
            RadioLine(mode.label, what, mode == config.mode) { store.edit { it.copy(mode = mode) } }
        }
        if (config.mode == UpdateMode.AUTO) SwitchLine("Utiliser les données mobiles", config.mobile) { on -> store.edit { it.copy(mobile = on) } }
    }
    TopicPart(Part.SEARCH) {
        val late = now.late
        val state = when {
            now.checking -> "Recherche en cours…"
            now.problem != null -> now.problem!!
            now.checked == 0L -> "Pas encore de recherche."
            late.isEmpty() -> "${now.last()}. Tout est à jour."
            else -> "${now.last()}. À mettre à jour : ${late.joinToString { it.short }}."
        }
        Text(state, Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.small, color = LocalLook.current.dim)
        PillButton("Vérifier maintenant", glyph = R.drawable.g_refresh_cw) { if (!now.checking) app.fleet.checkNow() }
    }
    TopicPart(Part.RELAY) {
        Fact("Celles qui parlent avec Core lui laissent leurs mises à jour, et gardent leur réglage pour le jour où Core s’en va")
        Fact("Les versions plus anciennes continuent aussi de chercher seules")
        Fact("La première mise à jour d’une appli par Core demande une confirmation")
    }
    val installed = now.ship(Member.CORE).installed ?: BuildConfig.VERSION_NAME
    TopicPart(Part.NEWS, "Sindry Core $installed") {
        val notes = now.ship(Member.CORE).releases.find { it.version == installed }?.notes?.let(::plain).orEmpty()
        Text(notes.ifEmpty { "Rien de noté en ligne pour cette version." }, style = Type.small)
    }
}

@Composable
private fun BackupParts(runner: Runner) {
    val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri: Uri? -> uri?.let(runner::save) }
    val restore = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? -> uri?.let(runner::choose) }
    TopicPart(null, "Un seul fichier pour toutes les applis, à garder où tu veux ou à remettre sur un autre téléphone.") {
        Flow {
            PillButton("Exporter", glyph = R.drawable.g_download) { save.launch("sindry-reglages.json") }
            PillButton("Restaurer", glyph = R.drawable.g_upload) { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            if (runner.saving) Text("En cours…", Modifier.padding(top = 12.dp), style = Type.body)
            runner.report.forEach { Text(it, Modifier.padding(top = 10.dp), style = Type.small) }
        }
    }
    TopicPart(Part.INSIDE) {
        Fact("Les réglages de Core")
        Fact("Ceux de chaque appli installée dont la version sait les donner")
        Fact("Les mots de passe, les clés et les jetons", yes = false)
        Fact("Tes fichiers, tes vidéos et tes articles", yes = false)
    }
}

@Composable
private fun AboutParts(runner: Runner) {
    TopicPart(null) {
        Row(Modifier.padding(top = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            AppIcon(Member.CORE)
            Column {
                Text(Member.CORE.title, style = Type.heading)
                Text("Version ${BuildConfig.VERSION_NAME}", style = Type.small, color = LocalLook.current.dim)
            }
        }
        ActionLine(R.drawable.g_globe, "Page sur GitHub", "Code, versions et nouveautés") { runner.web("https://github.com/${Member.CORE.repository}") }
    }
    TopicPart(Part.PRIVACY) {
        Fact("Aucun compte, aucune publicité, aucune mesure")
        Fact("Internet ne sert qu’à chercher et télécharger les versions sur GitHub, sans rien envoyer sur toi ni sur ton téléphone")
        Fact("Le diagnostic reste ici tant que tu ne le copies pas")
    }
    TopicPart(Part.PARTS) {
        Hint("AndroidX, Kotlin et leurs bibliothèques (Apache 2.0), icônes Lucide (ISC), police Archivo (OFL 1.1). Les licences de Lucide et d’Archivo sont dans le dépôt GitHub.")
    }
}
