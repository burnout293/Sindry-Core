package io.github.burnout293.core.tiles

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the tile of Core is in the user's panel. */
class Tiles(context: Context) {
    private val notes = context.getSharedPreferences("tiles", Context.MODE_PRIVATE)
    private val _added = MutableStateFlow(notes.getBoolean(THERE, false))

    /** As far as Android said. */
    val added: StateFlow<Boolean> = _added.asStateFlow()

    fun mark(there: Boolean) {
        _added.value = there
        notes.edit { putBoolean(THERE, there) }
    }

    /** Lets Android offer to add the tile. [onAnswer] gets false when the user or the phone did not. */
    @RequiresApi(33)
    fun ask(activity: MainActivity, onAnswer: (Boolean) -> Unit) {
        try {
            activity.getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(activity, UpdateTile::class.java), activity.getString(R.string.tile), Icon.createWithResource(activity, R.drawable.t_refresh), activity.mainExecutor,
            ) { answer -> onAnswer(answer == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || answer == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) }
        } catch (_: RuntimeException) {
            onAnswer(false) // Some phones changed their panel and do not answer.
        }
    }

    private companion object {
        const val THERE = "there"
    }
}
