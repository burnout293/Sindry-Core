package io.github.burnout293.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.R
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.update.FleetState
import io.github.burnout293.core.update.Step

fun mega(bytes: Long) = "${maxOf(1, (bytes + 500_000) / 1_000_000)} Mo"

/** What is happening to an app, in a few words. */
fun FleetState.words(member: Member): String {
    val ship = ship(member)
    val next = next(member)
    return when (ship.step) {
        Step.QUEUED -> before(member)?.let { "Dans la file, après ${it.short}" } ?: "Dans la file"
        Step.RESTING -> "Laisse Wallpapers remettre ton fond d’écran"
        Step.LOADING -> "Téléchargement, ${ship.percent} %"
        Step.CHECKING -> "Contrôle du fichier"
        Step.WAITING -> "Android attend ta réponse"
        Step.INSTALLING -> if (member != Member.CORE) "Installation en cours" else if (ship.given) "Installation en cours, Core va se fermer" else "Prête, Core va se fermer pour s’installer"
        Step.NONE -> ship.message ?: when {
            ship.installed == null -> if (next == null) "Pas encore disponible" else "Pas installée"
            next != null -> "Nouvelle version ${next.first.version}"
            // Nothing was ever read, or nothing is online: "up to date" would be a guess.
            checked == 0L || ship.releases.isEmpty() -> "Version ${ship.installed}"
            else -> "À jour · ${ship.installed}"
        }
    }
}

/** When GitHub last answered. */
fun FleetState.last() = "Dernière recherche : ${ago(System.currentTimeMillis() - checked)}"

/** In French whatever the language of the phone, like the rest of Core. */
internal fun ago(time: Long): String {
    fun some(count: Long, name: String) = "il y a $count $name${if (count > 1) "s" else ""}"
    val minutes = time / 60_000
    return when {
        minutes < 1 -> "à l’instant"
        minutes < 60 -> some(minutes, "minute")
        minutes < 24 * 60 -> some(minutes / 60, "heure")
        else -> some(minutes / (24 * 60), "jour")
    }
}

@Composable
fun AppIcon(member: Member) = Box(Modifier.size(50.dp).clip(CircleShape), Alignment.Center) {
    // The layers of the icon are larger than what is shown of them.
    Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(75.dp))
    Image(painterResource(member.icon), null, Modifier.requiredSize(75.dp))
}

@Composable
fun AppsPage(runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val look = LocalLook.current
    val now by app.fleet.state.collectAsState()
    val late = now.late
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = bottomRoom())) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Sindry Core", Modifier.weight(1f).semantics { heading() }, style = Type.title)
            GlyphButton(R.drawable.g_refresh_cw, "Vérifier maintenant") { app.fleet.checkNow() }
            GlyphButton(R.drawable.g_settings, "Réglages") { shell.go(Screen.Settings) }
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            if (now.renewed != null) RenewedCard(now.renewed!!) { app.fleet.forgetRenewed() }
            val asked = now.waiting
            if (asked != null) QuestionCard(asked, now, runner) else if (now.ship(Member.CORE).step == Step.INSTALLING) LeavingCard()
            val title = when {
                now.busy -> "Mise à jour en cours"
                now.checking -> "Recherche en cours…"
                late.size > 1 -> "${late.size} nouvelles versions"
                late.size == 1 -> "1 nouvelle version"
                now.checked == 0L -> "Pas encore de recherche"
                else -> "Tout est à jour"
            }
            Text(title, Modifier.padding(top = 8.dp), style = Type.strong)
            val detail = now.problem ?: if (now.checked == 0L) "Touche la flèche ronde pour chercher les versions." else now.last()
            Text(detail, Modifier.padding(top = 2.dp, bottom = 14.dp), style = Type.small, color = look.dim)
            if (late.isNotEmpty() && !now.busy) PillButton("Tout mettre à jour (${mega(late.sumOf { now.next(it)!!.second.size })})", Modifier.padding(bottom = 18.dp), R.drawable.g_download, main = true) { runner.installAll() }
            if (now.busy) {
                val stoppable = now.queue.count { now.ship(it).stoppable }
                if (stoppable > 0) PillButton(if (now.queue.size > 1) "Tout arrêter" else "Arrêter", Modifier.padding(bottom = 18.dp), R.drawable.g_x) { runner.stopAll() }
                else Hint("Android installe : ça ne peut plus s’arrêter.", Modifier.padding(bottom = 18.dp))
            }
            Member.entries.forEach { member ->
                HorizontalDivider(color = look.rule)
                Line(member, now, runner)
            }
        }
    }
}

@Composable
private fun Line(member: Member, now: FleetState, runner: Runner) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val ship = now.ship(member)
    val next = now.next(member)
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Row(
            Modifier.weight(1f).heightIn(min = 58.dp).clickable(role = Role.Button) { shell.go(Screen.App(member)) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            AppIcon(member)
            Column(Modifier.weight(1f)) {
                Text(member.title, style = Type.body)
                val quiet = ship.step == Step.NONE && ship.message == null && (next == null || ship.installed == null)
                Text(now.words(member), style = Type.small, color = if (quiet) look.dim else Color.White)
                Advance(ship, Modifier.padding(top = 6.dp))
            }
        }
        val round = Modifier.background(look.card, CircleShape)
        when {
            ship.step == Step.WAITING -> GlyphButton(R.drawable.g_external_link, "Répondre pour ${member.title}", round) { runner.confirm() }
            ship.stoppable -> GlyphButton(R.drawable.g_x, "Arrêter ${member.title}", round) { runner.stop(member) }
            ship.step != Step.NONE -> Unit
            next != null -> GlyphButton(R.drawable.g_download, "${if (ship.installed == null) "Installer" else "Mettre à jour"} ${member.title}", round) { runner.install(member) }
            ship.installed != null && member != Member.CORE -> GlyphButton(R.drawable.g_external_link, "Ouvrir ${member.title}", round) { runner.open(member) }
        }
    }
}
