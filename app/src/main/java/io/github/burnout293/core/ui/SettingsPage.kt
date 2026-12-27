package io.github.burnout293.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.BuildConfig
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.R
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val FIND = "Chercher un réglage"

/** The list of the pages, each with its state of now. */
@Composable
fun SettingsPage(activity: MainActivity) {
    val shell = LocalShell.current
    Column(Modifier.fillMaxSize()) {
        TopBar("Réglages") { shell.back() }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = bottomRoom())) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(LocalLook.current.card).clickable(role = Role.Button) { shell.go(Screen.Search) }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Glyph(R.drawable.g_search, null, size = 20.dp, tint = LocalLook.current.dim)
                Text(FIND, style = Type.body, color = LocalLook.current.dim)
            }
            Spacer(Modifier.height(10.dp))
            Topic.entries.forEachIndexed { i, topic ->
                val first = topic.common && !Topic.entries[i - 1].common
                if (first) Text("L’appli", Modifier.padding(top = 26.dp, bottom = 8.dp).semantics { heading() }, style = Type.small, color = LocalLook.current.dim)
                PageLine(topic, topic.title, state(topic, activity), line = i > 0 && !first) { shell.go(Screen.Page(topic)) }
            }
        }
    }
}

@Composable
private fun state(topic: Topic, activity: MainActivity): String {
    val app = LocalApp.current
    val config = LocalConfig.current
    val returns by activity.returns.collectAsState()
    val tile by app.tiles.added.collectAsState()
    val now by app.fleet.state.collectAsState()
    return when (topic) {
        Topic.SETUP -> {
            val done = remember(returns, tile) { listOf(app.fleet.allowed, app.notices.on, tile).count { it } }
            if (done == 3) "Tout est fait" else "$done ${if (done > 1) "étapes" else "étape"} sur 3"
        }
        Topic.DIAGNOSTIC -> "État et plantages de chaque appli"
        Topic.LOOK -> config.style.label + if (config.shared) ", pour toutes les applis" else ""
        Topic.TILE -> if (tile) "Dans ton volet" else "Pas encore dans ton volet"
        Topic.UPDATES -> config.mode.label + when (val late = now.late.size) {
            0 -> if (now.checked == 0L) "" else ", tout est à jour"
            1 -> ", 1 nouvelle version"
            else -> ", $late nouvelles versions"
        }
        Topic.BACKUP -> "Exporter ou restaurer"
        Topic.ABOUT -> "Sindry Core ${BuildConfig.VERSION_NAME}"
    }
}

@Composable
private fun PageLine(topic: Topic, name: String, detail: String, line: Boolean, onClick: () -> Unit) {
    if (line) HorizontalDivider(color = LocalLook.current.rule)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 66.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Glyph(topic.glyph, null)
        Column(Modifier.weight(1f)) {
            Text(name, style = Type.strong)
            Text(detail, style = Type.small, color = LocalLook.current.dim)
        }
        Glyph(R.drawable.g_chevron_down, null, Modifier.rotate(-90f), 20.dp, LocalLook.current.dim)
    }
}

@Composable
fun SearchPage() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalFocusManager.current
    val field = rememberTextFieldState()
    val asked = field.text.toString()
    val found = remember(asked) { find(asked) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, end = 18.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            GlyphButton(R.drawable.g_arrow_left, "Fermer la recherche") { shell.back() }
            Row(
                Modifier.weight(1f).heightIn(min = 46.dp).background(look.card, RoundedCornerShape(23.dp)).padding(start = 16.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Glyph(R.drawable.g_search, null, size = 20.dp, tint = look.dim)
                BasicTextField(
                    field, Modifier.weight(1f).padding(vertical = 11.dp).focusRequester(focus).semantics { contentDescription = FIND }, textStyle = Type.body, cursorBrush = SolidColor(look.accent), lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), onKeyboardAction = { keyboard.clearFocus() },
                    decorator = { inside ->
                        Box {
                            if (asked.isEmpty()) Text(FIND, style = Type.body, color = look.dim)
                            inside()
                        }
                    },
                )
                if (asked.isNotEmpty()) GlyphButton(R.drawable.g_x, "Effacer") { field.clearText() }
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = bottomRoom())) {
            if (found.isEmpty()) Hint("Aucun réglage avec ce mot. Essaie par exemple « wifi », « couleur » ou « tuile ».", Modifier.padding(top = 8.dp))
            found.forEachIndexed { i, one ->
                val page = one.topic.title
                val where = if (one.name == page) "Toute la page" else if (one.part == page || one.part == one.name) page else "$page, ${one.part}"
                PageLine(one.topic, one.name, where, line = i > 0) { shell.open(one) }
            }
        }
    }
}

/** Where the search leads in the page being shown. */
private class Goal(val title: String?) {
    /** Where each part begins, once it is laid out. */
    val places = mutableStateMapOf<String, Int>()
    var shown by mutableStateOf(false)
}

private val LocalGoal = staticCompositionLocalOf { Goal(null) }

@Composable
fun TopicPage(topic: Topic, part: String?, activity: MainActivity, runner: Runner) {
    val shell = LocalShell.current
    val scroll = rememberScrollState()
    val goal = remember { Goal(part.takeIf { it != topic.title }) }
    // Coming back to the page finds it where it was left, not where the search had led.
    var reached by rememberSaveable { mutableStateOf(goal.title == null) }
    LaunchedEffect(Unit) {
        if (reached) return@LaunchedEffect
        // Some parts are only there with another choice: the top of the page shows it.
        val place = withTimeoutOrNull(1_000) { snapshotFlow { goal.places[goal.title] }.filterNotNull().first() }
        reached = true
        if (place == null) return@LaunchedEffect
        scroll.scrollTo(place)
        goal.shown = true
        delay(1_400)
        goal.shown = false
    }
    CompositionLocalProvider(LocalGoal provides goal) {
        Column(Modifier.fillMaxSize()) {
            TopBar(topic.title, R.drawable.g_search, FIND, { shell.go(Screen.Search) }) { shell.back() }
            Column(Modifier.verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = bottomRoom())) { TopicParts(topic, activity, runner) }
        }
    }
}

/** A part of a page of settings. The first one has no [title] when it would repeat the one of the page. */
@Composable
fun TopicPart(title: String?, why: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val goal = LocalGoal.current
    val lit by animateColorAsState(if (goal.shown && title != null && goal.title == title) Color.White.copy(alpha = .14f) else Color.Transparent, tween(300), label = "found")
    Column(Modifier.fillMaxWidth().onPlaced { if (title != null) goal.places[title] = it.positionInParent().y.roundToInt() }.background(lit, RoundedCornerShape(12.dp)).padding(bottom = 20.dp)) {
        if (title != null) {
            HorizontalDivider(Modifier.padding(bottom = 16.dp), color = LocalLook.current.rule)
            Text(title, Modifier.padding(bottom = 8.dp).semantics { heading() }, style = Type.strong.copy(fontSize = Type.heading.fontSize * .88f))
        }
        if (why != null) Text(why, Modifier.padding(bottom = 10.dp), style = Type.small, color = LocalLook.current.dim)
        content()
    }
}
