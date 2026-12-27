package io.github.burnout293.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.burnout293.core.CoreApp
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.data.LookStyle

@Composable
fun Root(activity: MainActivity, app: CoreApp) {
    val config by app.store.config.collectAsState()
    val accent by app.wallpaper.accent.collectAsState()
    val canBlur by activity.canBlur.collectAsState()
    val returns by activity.returns.collectAsState()
    val scope = rememberCoroutineScope()
    val shell = remember { Shell(scope) }
    val runner = remember { Runner(activity, app, shell) }
    val look = remember(config.style, config.color, accent, canBlur) { Look.of(config.style, config.color ?: accent, canBlur) }

    LaunchedEffect(config.style, canBlur) { activity.blur(config.style == LookStyle.GLASS && canBlur) }
    LaunchedEffect(Unit) { if (!config.welcomed) shell.show(Sheet.Welcome) }
    LaunchedEffect(returns) { runner.returned() }
    val wanted by activity.wanted.collectAsState()
    LaunchedEffect(wanted) {
        val page = wanted ?: return@LaunchedEffect
        activity.wanted.value = null
        runner.visit(page)
    }
    BackHandler(shell.canGoBack) { if (shell.sheets.isNotEmpty()) dismiss(app, shell, runner) else shell.back() }

    CompositionLocalProvider(LocalApp provides app, LocalConfig provides config, LocalLook provides look, LocalShell provides shell) {
        MaterialTheme(darkColorScheme(primary = look.accent, onPrimary = look.onAccent, surface = look.sheet)) {
            BoxWithConstraints(Modifier.fillMaxSize().background(if (config.style == LookStyle.GLASS) look.veil else look.page)) {
                val height = maxHeight
                val kept = rememberSaveableStateHolder()
                var before by remember { mutableStateOf(emptyList<Screen>()) }
                val open = shell.screens.toList()
                // A page that was closed starts afresh the next time.
                LaunchedEffect(open) {
                    (before - open.toSet()).forEach { kept.removeState(it.toString()) }
                    before = open
                }
                AnimatedContent(
                    shell.screen,
                    transitionSpec = { (fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 24 }) togetherWith fadeOut(tween(120)) },
                    label = "screen",
                ) { screen ->
                    // Coming back to a page finds it where it was left.
                    kept.SaveableStateProvider(screen.toString()) {
                        when (screen) {
                            Screen.Apps -> AppsPage(runner)
                            is Screen.App -> AppPage(screen.member, runner)
                            Screen.Settings -> Opaque { SettingsPage(activity) }
                            Screen.Search -> Opaque { SearchPage() }
                            is Screen.Page -> Opaque { TopicPage(screen.topic, screen.part, activity, runner) }
                        }
                    }
                }
                Sheets(height, activity, runner)
                Message(Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** Closing the first page by any way counts: it is not shown twice. */
private fun dismiss(app: CoreApp, shell: Shell, runner: Runner) {
    if (shell.sheets.lastOrNull() == Sheet.Welcome) app.store.edit { it.copy(welcomed = true) }
    runner.forget()
    shell.closeSheet()
}

/** Pages with long texts or many controls hide the wallpaper. */
@Composable
private fun Opaque(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(LocalLook.current.sheet)) { content() }

/** Room to leave under the lists. */
@Composable
fun bottomRoom(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp

@Composable
private fun Sheets(height: Dp, activity: MainActivity, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val look = LocalLook.current
    val top = shell.sheets.lastOrNull()
    // Still shown while it slides away.
    var last by remember { mutableStateOf<Sheet?>(null) }
    if (top != null) last = top
    AnimatedVisibility(top != null, enter = fadeIn(tween(140)), exit = fadeOut(tween(140))) {
        Box(Modifier.fillMaxSize().background(Color(0xFF05080E).copy(alpha = .5f)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Fermer") { dismiss(app, shell, runner) })
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(top != null, enter = slideInVertically(tween(220)) { it }, exit = slideOutVertically(tween(180)) { it }) {
            Box(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(max = height * .84f).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(look.sheet)
                    // Touches between the controls must not close the sheet.
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding(),
            ) {
                when (val sheet = last) {
                    Sheet.Welcome -> WelcomeSheet(activity, runner)
                    Sheet.Agree -> AgreeSheet(runner)
                    is Sheet.Edition -> EditionSheet(sheet.member, runner)
                    is Sheet.Restore -> RestoreSheet(sheet.backup, runner)
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun Message(modifier: Modifier) {
    val shell = LocalShell.current
    var last by remember { mutableStateOf("") }
    shell.message?.let { last = it }
    AnimatedVisibility(shell.message != null, modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 28.dp), enter = fadeIn(), exit = fadeOut()) {
        Text(
            last, Modifier.background(Color(0xFFF4F6F8), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp, vertical = 11.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = Type.label, color = Color(0xFF16202B),
        )
    }
}
