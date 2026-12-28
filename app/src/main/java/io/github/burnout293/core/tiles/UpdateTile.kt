package io.github.burnout293.core.tiles

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.burnout293.core.CoreApp
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.R
import io.github.burnout293.core.update.FleetState
import io.github.burnout293.core.update.Notices
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Updates everything. Some phones cut the line below the name after 6 letters: what matters comes first. */
class UpdateTile : TileService() {
    private val app get() = application as CoreApp
    private var watch: Job? = null

    override fun onClick() {
        val now = app.fleet.state.value
        when {
            now.busy -> page(null)
            now.late.isEmpty() -> app.fleet.checkNow()
            // Android will ask nothing: no need to leave what is on screen.
            app.fleet.allowed && now.late.all { now.ship(it).silent } -> app.fleet.installBehind()
            else -> page(MainActivity.ALL)
        }
    }

    private fun page(page: String?) = if (isLocked) unlockAndRun { open(page) } else open(page)

    override fun onTileAdded() {
        app.tiles.mark(true)
        show(face(app.fleet.state.value))
    }

    override fun onTileRemoved() = app.tiles.mark(false)

    override fun onStartListening() {
        app.tiles.mark(true) // Only a tile in the panel is listened to.
        app.fleet.look()
        watch?.cancel()
        watch = app.scope.launch { app.fleet.state.map(::face).distinctUntilChanged().collect(::show) }
    }

    override fun onStopListening() {
        watch?.cancel()
    }

    override fun onDestroy() {
        watch?.cancel()
        super.onDestroy()
    }

    private fun show(face: Face) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile) // Android keeps the old name after an update of Core.
        tile.state = if (face.on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = face.detail
        if (Build.VERSION.SDK_INT >= 30) tile.stateDescription = face.detail
        tile.updateTile()
    }

    private fun open(page: String?) {
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(Notices.open(this, page))
        else collapse(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN).putExtra(MainActivity.PAGE, page))
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun collapse(intent: Intent) = startActivityAndCollapse(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    data class Face(val on: Boolean, val detail: String)

    companion object {
        fun face(now: FleetState): Face {
            val late = now.late.size
            return when {
                now.waiting != null -> Face(true, "Réponse attendue")
                now.busy -> Face(true, "En cours")
                now.checking -> Face(true, "Recherche")
                late > 0 -> Face(true, if (late > 1) "$late nouvelles" else "1 nouvelle")
                now.problem != null -> Face(false, "Échec")
                now.checked == 0L -> Face(false, "À chercher")
                else -> Face(false, "À jour")
            }
        }
    }
}
