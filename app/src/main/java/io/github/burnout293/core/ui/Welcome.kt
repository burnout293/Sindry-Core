package io.github.burnout293.core.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.R
import io.github.burnout293.core.data.Backup
import io.github.burnout293.core.data.Member

@Composable
private fun Scrolling(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp), content = content)

@Composable
private fun Head(title: String, text: String) {
    Text(title, Modifier.semantics { heading() }, style = Type.heading)
    Text(text, Modifier.padding(top = 4.dp, bottom = 8.dp), style = Type.small, color = LocalLook.current.dim)
}

@Composable
fun WelcomeSheet(activity: MainActivity, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val now by app.fleet.state.collectAsState()
    val found = Member.entries.count { it != Member.CORE && now.ship(it).installed != null }
    Scrolling {
        val apps = when (found) {
            0 -> "Aucune autre appli Sindry sur ce téléphone pour l’instant."
            1 -> "Core a trouvé 1 appli Sindry sur ce téléphone."
            else -> "Core a trouvé $found applis Sindry sur ce téléphone."
        }
        Head("Mise en route", "$apps Chaque étape est facultative, et se retrouve dans les réglages.")
        SetupSteps(activity, runner)
        PillButton("Terminé", Modifier.padding(top = 16.dp), main = true) {
            app.store.edit { it.copy(welcomed = true) }
            shell.closeSheet()
            app.fleet.checkNow()
        }
    }
}

@Composable
fun SetupSteps(activity: MainActivity, runner: Runner) {
    val app = LocalApp.current
    val returns by activity.returns.collectAsState()
    val tile by app.tiles.added.collectAsState()
    var asked by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { ok ->
        asked++
        // Android no longer shows its question after two refusals.
        if (!ok && !activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) runner.notifications()
    }
    val allowed = remember(returns) { app.fleet.allowed }
    val notices = remember(returns, asked) { app.notices.on }
    StepLine(R.drawable.g_shield_check, "Installer des applis", "Android demande ton accord une seule fois", allowed) { runner.agree() }
    StepLine(R.drawable.g_bell, "Notifications", "Pour annoncer les nouvelles versions", notices) {
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else runner.notifications()
    }
    StepLine(R.drawable.g_refresh_cw, "Tuile rapide", "« MàJ Sindry », dans le volet", tile) { runner.addTile() }
}

@Composable
private fun StepLine(@DrawableRes glyph: Int, title: String, why: String, done: Boolean, action: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 66.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
) {
    Box(Modifier.width(52.dp), Alignment.Center) { Box(Modifier.size(42.dp).background(LocalLook.current.card, RoundedCornerShape(13.dp)), Alignment.Center) { Glyph(glyph, null) } }
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.body)
        Text(why, style = Type.small, color = LocalLook.current.dim)
    }
    if (done) Glyph(R.drawable.g_check, "Fait", Modifier.padding(end = 12.dp)) else PillButton("Activer", onClick = action)
}

@Composable
fun AgreeSheet(runner: Runner) = Scrolling {
    Text("Ton accord d’abord", Modifier.semantics { heading() }, style = Type.heading)
    Text("Android veut ton accord pour que Core installe des applis. Active « Autoriser cette source », puis reviens ici : l’installation continue toute seule.", Modifier.padding(top = 8.dp, bottom = 16.dp), style = Type.body)
    PillButton("Donner mon accord", glyph = R.drawable.g_settings, main = true) { runner.agree() }
}

@Composable
fun EditionSheet(member: Member, runner: Runner) = Scrolling {
    val now by LocalApp.current.fleet.state.collectAsState()
    Head("Quelle édition de ${member.short} ?", "Les deux ont la même signature. Core ne passe jamais de l’une à l’autre sans toi.")
    ActionLine(R.drawable.g_package, "Complète", "Avec le verrouillage par geste et les pastilles. Certains téléphones la refusent.") { runner.install(member, light = false) }
    if (now.next(member, light = true) != null) ActionLine(R.drawable.g_package, "Légère", "Sans ces deux fonctions, tout le reste y est.") { runner.install(member, light = true) }
}

@Composable
fun RestoreSheet(backup: Backup, runner: Runner) = Scrolling {
    val shell = LocalShell.current
    val now by LocalApp.current.fleet.state.collectAsState()
    val (here, gone) = backup.parts.keys.partition { now.ship(it).installed != null }
    Head("Remplacer les réglages ?", if (here.isEmpty()) "Aucune appli de ce fichier n’est sur ce téléphone." else "Ceux du fichier prennent la place des réglages actuels de : ${here.joinToString { it.short }}.")
    if (here.isNotEmpty() && gone.isNotEmpty()) Hint("Pas sur ce téléphone, laissées de côté : ${gone.joinToString { it.short }}.", Modifier.padding(bottom = 8.dp))
    Flow(Modifier.padding(top = 8.dp)) {
        if (here.isNotEmpty()) PillButton("Remplacer", glyph = R.drawable.g_upload, main = true) { runner.restore(backup) }
        PillButton("Annuler") { shell.closeSheet() }
    }
}
