package io.github.burnout293.core.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.data.Report
import io.github.burnout293.core.update.FleetState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun DiagnosticPage(runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val now by app.fleet.state.collectAsState()
    val scope = rememberCoroutineScope()
    var again by remember { mutableIntStateOf(0) }
    val here = Member.entries.filter { now.ship(it).installed != null }
    val reports by produceState<Map<Member, Report>>(emptyMap(), again, here) { here.forEach { value = value + (it to app.links.report(it)) } }
    Column(Modifier.fillMaxSize()) {
        TopBar("Diagnostic") { shell.back() }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = bottomRoom())) {
            Hint("Le rapport ne contient ni nom de fichier, ni adresse, ni rien de personnel.", Modifier.padding(top = 4.dp, bottom = 12.dp))
            Flow(Modifier.padding(bottom = 20.dp)) {
                if (reports.size == here.size) PillButton("Copier le rapport", main = true) { runner.copy(written(now, reports)) }
                if (reports.values.any { it.crashes.isNotEmpty() }) PillButton("Effacer les plantages") {
                    scope.launch {
                        here.forEach { app.links.clear(it) }
                        again++
                    }
                }
            }
            here.forEach { member ->
                val report = reports[member]
                Section(member.title) {
                    Text("Version ${now.ship(member).installed}${if (now.ship(member).light) ", édition légère" else ""}", style = Type.body)
                    when {
                        report == null -> Hint("Lecture en cours…")
                        !report.known -> Hint("Cette version ne parle pas encore avec Core.", Modifier.padding(top = 4.dp))
                        else -> {
                            report.lines.forEach { Text(it, Modifier.padding(top = 4.dp), style = Type.small, color = LocalLook.current.dim) }
                            Text(count(report), Modifier.padding(top = 8.dp), style = Type.body)
                            report.crashes.forEach { crash ->
                                Text("${moment(crash.time)}, version ${crash.version}", Modifier.padding(top = 8.dp), style = Type.small)
                                Text(crash.trace.lineSequence().take(4).joinToString("\n"), style = Type.caption.copy(fontFamily = FontFamily.Monospace), color = LocalLook.current.dim)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun count(report: Report) = when (report.crashes.size) {
    0 -> "Aucun plantage gardé"
    1 -> "1 plantage"
    else -> "${report.crashes.size} plantages"
}

private fun moment(time: Long) = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.FRENCH))

/** The report, as it is copied. */
internal fun written(now: FleetState, reports: Map<Member, Report>): String = buildString {
    appendLine("Diagnostic Sindry")
    appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
    Member.entries.forEach { member ->
        val ship = now.ship(member)
        appendLine()
        appendLine("${member.title} : ${ship.installed ?: "pas installée"}${if (ship.light) " (légère)" else ""}")
        val report = reports[member] ?: return@forEach
        if (!report.known) return@forEach appendLine("Ne parle pas encore avec Core.").let {}
        report.lines.forEach(::appendLine)
        appendLine(count(report))
        report.crashes.forEach { crash ->
            appendLine("- ${moment(crash.time)}, version ${crash.version}, API ${crash.android}")
            appendLine(crash.trace.trimEnd())
        }
    }
}.trim()
