package io.github.burnout293.core

import android.app.Application
import io.github.burnout293.core.data.Links
import io.github.burnout293.core.data.Store
import io.github.burnout293.core.link.Crashes
import io.github.burnout293.core.link.Hub
import io.github.burnout293.core.system.WallpaperColor
import io.github.burnout293.core.tiles.Tiles
import io.github.burnout293.core.update.Fleet
import io.github.burnout293.core.update.Notices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class CoreApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(this) }
    val links by lazy { Links(this, scope) }
    val notices by lazy { Notices(this) }
    val fleet by lazy { Fleet(this, scope, store, links, notices) }
    val wallpaper by lazy { WallpaperColor(this) }
    val tiles by lazy { Tiles(this) }

    override fun onCreate() {
        super.onCreate()
        Crashes.watch(this, BuildConfig.VERSION_NAME)
        fleet.start()
        scope.launch { store.config.map { it.mode to it.mobile }.distinctUntilChanged().drop(1).collect { fleet.plan() } }
        scope.launch { store.config.map { Triple(it.shared, it.style, it.color) }.distinctUntilChanged().drop(1).collect { contentResolver.notifyChange(Hub.style, null) } }
    }
}
