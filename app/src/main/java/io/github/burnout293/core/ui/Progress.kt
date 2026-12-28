package io.github.burnout293.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.R
import io.github.burnout293.core.data.Member
import io.github.burnout293.core.update.FleetState
import io.github.burnout293.core.update.Ship
import io.github.burnout293.core.update.Step

/** Android closes an app that it replaces, and does not promise to bring it back. */
const val CLOSING = "Core va se fermer. Si elle ne se rouvre pas seule, rouvre-la après quelques secondes."

/** How far an app is: measured while it downloads, only moving otherwise. */
@Composable
fun Advance(ship: Ship, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    when (ship.step) {
        Step.NONE, Step.QUEUED, Step.WAITING -> Unit
        Step.LOADING -> LinearProgressIndicator({ ship.percent / 100f }, modifier.fillMaxWidth(), look.accent, look.rule)
        Step.RESTING, Step.CHECKING, Step.INSTALLING -> LinearProgressIndicator(modifier.fillMaxWidth(), look.accent, look.rule)
    }
}

/** What must not be missed, above the list. */
@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.padding(top = 4.dp, bottom = 12.dp).fillMaxWidth().background(LocalLook.current.card, RoundedCornerShape(12.dp)).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
    content = content,
)

@Composable
fun QuestionCard(member: Member, now: FleetState, runner: Runner) = Card {
    Text("Android attend ta réponse", style = Type.strong)
    val version = now.next(member)?.first?.version.orEmpty()
    val after = if (member == Member.CORE) " $CLOSING" else if (now.queue.size > 1) " La suite attend." else ""
    Text("Pour installer ${member.title} $version.$after", Modifier.padding(top = 2.dp, bottom = 12.dp), style = Type.small)
    Flow {
        PillButton("Répondre", main = true) { runner.confirm() }
        PillButton(if (now.queue.size > 1) "Passer" else "Annuler") { runner.stop(member) }
    }
}

@Composable
fun LeavingCard() = Card {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(28.dp), LocalLook.current.accent, 3.dp)
        Column(Modifier.weight(1f)) {
            Text("Core s’installe", style = Type.strong)
            Text(CLOSING, Modifier.padding(top = 2.dp), style = Type.small)
        }
    }
}

@Composable
fun RenewedCard(version: String, onClose: () -> Unit) = Card {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(R.drawable.g_check, null)
        Text("Sindry Core est à jour, version $version", Modifier.weight(1f), style = Type.strong)
        GlyphButton(R.drawable.g_x, "Fermer ce message", onClick = onClose)
    }
}
