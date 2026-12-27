package io.github.burnout293.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.R

@Composable
fun Glyph(@DrawableRes id: Int, label: String?, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = Color.White) =
    Icon(painterResource(id), label, modifier.size(size), tint)

@Composable
fun GlyphButton(@DrawableRes id: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Glyph(id, label) }

@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, @DrawableRes glyph: Int? = null, main: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    val ink = if (main) look.onAccent else Color.White
    Row(
        modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(9.dp)).background(if (main) look.accent else look.card)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) Glyph(glyph, null, size = 19.dp, tint = ink)
        Text(text, style = Type.label, color = ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Flow(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun Chip(text: String, on: Boolean, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.heightIn(min = 44.dp).clip(shape)
            .then(if (on) Modifier.background(look.accent) else Modifier.border(1.dp, look.rule, shape))
            .selectable(on, role = role, onClick = onClick).padding(horizontal = 15.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.small, color = if (on) look.onAccent else Color.White) }
}

@Composable
fun <T> Choices(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) = Flow {
    options.forEach { (value, text) -> Chip(text, value == chosen) { onChoose(value) } }
}

@Composable
fun SwitchLine(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, Modifier.weight(1f), style = Type.body)
        Box(Modifier.size(48.dp, 28.dp).clip(CircleShape).background(if (on) look.accent else look.rule).padding(3.dp)) {
            Box(Modifier.size(22.dp).align(if (on) Alignment.CenterEnd else Alignment.CenterStart).background(if (on) look.onAccent else Color.White, CircleShape))
        }
    }
}

/** A setting whose value opens a list. */
@Composable
fun ValueLine(text: String, value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text(text, Modifier.weight(1f), style = Type.body)
    Box(
        Modifier.weight(1.25f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(LocalLook.current.card)
            .clickable(role = Role.DropdownList, onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        Alignment.CenterStart,
    ) { Text(value, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** What to do, with its drawing: one line of a menu. */
@Composable
fun ActionLine(@DrawableRes glyph: Int, text: String, detail: String? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Glyph(glyph, null)
    Column(Modifier.weight(1f)) {
        Text(text, style = Type.body)
        if (detail != null) Text(detail, style = Type.small, color = LocalLook.current.dim)
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) = Row(
    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 18.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    GlyphButton(R.drawable.g_arrow_left, "Retour", onClick = onBack)
    Text(title, Modifier.padding(start = 4.dp).semantics { heading() }, style = Type.title)
}

@Composable
fun Section(title: String, why: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().padding(bottom = 20.dp)) {
    HorizontalDivider(Modifier.padding(bottom = 16.dp), color = LocalLook.current.rule)
    Text(title, Modifier.padding(bottom = 8.dp).semantics { heading() }, style = Type.strong.copy(fontSize = Type.heading.fontSize * .88f))
    if (why != null) Text(why, Modifier.padding(bottom = 10.dp), style = Type.small, color = LocalLook.current.dim)
    content()
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = Type.small, color = LocalLook.current.dim)
