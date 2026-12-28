package io.github.burnout293.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.R
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.update.Release
import io.github.burnout293.core.update.Step
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

@Composable
fun AppPage(member: Member, runner: Runner) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val now by LocalApp.current.fleet.state.collectAsState()
    val ship = now.ship(member)
    val next = now.next(member)
    Column(Modifier.fillMaxSize()) {
        TopBar(member.short) { shell.back() }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = bottomRoom())) {
            Row(Modifier.padding(top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                AppIcon(member)
                Column(Modifier.weight(1f)) {
                    Text(member.what, style = Type.body)
                    val edition = if (member.light) if (ship.light) " · édition légère" else " · édition complète" else ""
                    Text(if (ship.installed != null) "Version ${ship.installed} installée$edition" else now.words(member), style = Type.small, color = look.dim)
                }
            }
            when (ship.step) {
                Step.NONE -> {
                    if (ship.message != null) Text(ship.message, Modifier.padding(bottom = 12.dp), style = Type.body)
                    Flow {
                        if (next != null) PillButton("${if (ship.installed == null) "Installer" else "Mettre à jour"} (${mega(next.second.size)})", glyph = R.drawable.g_download, main = true) { runner.install(member) }
                        if (ship.installed != null && member != Member.CORE) PillButton("Ouvrir", glyph = R.drawable.g_external_link, main = next == null) { runner.open(member) }
                    }
                }
                Step.WAITING -> {
                    Text("Android attend ta réponse pour installer cette version." + if (member == Member.CORE) " $CLOSING" else "", Modifier.padding(bottom = 12.dp), style = Type.body)
                    Flow {
                        PillButton("Répondre", main = true) { runner.confirm() }
                        PillButton(if (now.queue.size > 1) "Passer" else "Annuler") { runner.stop(member) }
                    }
                }
                else -> {
                    Text(now.words(member), Modifier.padding(top = 4.dp, bottom = 8.dp), style = Type.strong)
                    Advance(ship, Modifier.padding(bottom = 14.dp))
                    if (member == Member.CORE && ship.step == Step.INSTALLING) Hint(CLOSING, Modifier.padding(bottom = 12.dp))
                    if (ship.stoppable) PillButton("Arrêter", glyph = R.drawable.g_x) { runner.stop(member) } else Hint("Android installe : ça ne peut plus s’arrêter.")
                }
            }
            if (ship.installed != null) ActionLine(R.drawable.g_info, "Propriétés Android", "Autorisations, stockage, notifications, désinstaller") { runner.properties(member) }
            Section("Nouveautés", modifier = Modifier.padding(top = 12.dp)) {
                if (ship.releases.isEmpty()) Hint("Aucune version en ligne pour l’instant.")
                ship.releases.forEachIndexed { i, release ->
                    if (i > 0) HorizontalDivider(color = look.rule)
                    News(release, release.version == ship.installed, i == 0)
                }
            }
        }
    }
}

@Composable
private fun News(release: Release, here: Boolean, first: Boolean) {
    val look = LocalLook.current
    var open by rememberSaveable(release.version) { mutableStateOf(first) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable(role = Role.Button) { open = !open }.semantics { stateDescription = if (open) "Ouvert" else "Fermé" },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(release.version, style = Type.strong)
        Text(listOfNotNull(day(release.day), if (here) "installée" else null).joinToString(" · "), Modifier.weight(1f), style = Type.small, color = look.dim)
        Glyph(if (open) R.drawable.g_chevron_up else R.drawable.g_chevron_down, null)
    }
    if (open) Text(plain(release.notes).ifEmpty { "Rien de noté pour cette version." }, Modifier.padding(bottom = 14.dp), style = Type.small, color = look.dim)
}

private fun day(text: String): String? = try {
    LocalDate.parse(text).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH))
} catch (_: DateTimeParseException) {
    null
}

/** The notes are written for GitHub: its marks mean nothing here. */
internal fun plain(notes: String): String = notes.lineSequence().map { line ->
    line.replace(Regex("^#+\\s*"), "").replace(Regex("^(\\s*)[-*]\\s+"), "$1• ").replace("**", "").replace("`", "").replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1").trimEnd()
}.joinToString("\n").trim()
