package io.github.burnout293.core.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.burnout293.core.data.Backup
import io.github.burnout293.core.data.Member
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Whole pages, on top of each other. */
sealed interface Screen {
    data object Apps : Screen
    data class App(val member: Member) : Screen
    data object Settings : Screen
    data object Search : Screen

    /** One page of the settings. [part]: where the search leads. */
    data class Page(val topic: Topic, val part: String? = null) : Screen
}

/** Panels that rise from the bottom of the screen. */
sealed interface Sheet {
    data object Welcome : Sheet

    /** Android wants an agreement before the first installation. */
    data object Agree : Sheet

    /** Which file, for an app that exists in two editions. */
    data class Edition(val member: Member) : Sheet

    /** Before the settings of the apps are replaced. */
    data class Restore(val backup: Backup) : Sheet
}

/** Where one is in the app, and what it says. */
@Stable
class Shell(private val scope: CoroutineScope) {
    val screens = mutableStateListOf<Screen>(Screen.Apps)
    val screen: Screen get() = screens.last()
    val sheets = mutableStateListOf<Sheet>()

    var message by mutableStateOf<String?>(null)
        private set
    private var messageJob: Job? = null

    fun go(next: Screen) {
        sheets.clear()
        if (screen != next) screens.add(next)
    }

    /** From the search to a page, straight above the list: going back must not cross the search again. */
    fun open(found: Found) {
        while (screens.size > 1 && screen != Screen.Settings) screens.removeAt(screens.lastIndex)
        go(Screen.Page(found.topic, found.part))
    }

    fun home() {
        sheets.clear()
        while (screens.size > 1) screens.removeAt(screens.lastIndex)
    }

    fun show(sheet: Sheet) {
        sheets.add(sheet)
    }

    fun closeSheet() {
        sheets.removeLastOrNull()
    }

    val canGoBack: Boolean get() = sheets.isNotEmpty() || screens.size > 1

    fun back() {
        if (sheets.isNotEmpty()) closeSheet() else if (screens.size > 1) screens.removeAt(screens.lastIndex)
    }

    fun say(text: String) {
        messageJob?.cancel()
        message = text
        messageJob = scope.launch {
            delay(3_500)
            message = null
        }
    }
}
