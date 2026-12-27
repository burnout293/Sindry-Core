package io.github.burnout293.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import io.github.burnout293.core.data.UpdateMode
import io.github.burnout293.core.ui.Root
import java.util.function.Consumer
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val app get() = application as CoreApp

    /** Whether the phone can blur the wallpaper right now: Android turns it off to save energy. */
    val canBlur = MutableStateFlow(false)
    private var blurListener: Any? = null
    private var blurred = false

    /** Grows each time Core comes back, to check again what the user may have changed in Android's settings. */
    val returns = MutableStateFlow(0)

    /** What a notification or the tile asked for, until it is done. */
    val wanted = MutableStateFlow<String?>(null)

    /** An app came or left while Core is shown. */
    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = app.fleet.look()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 31) watchBlur()
        if (savedInstanceState == null) wanted.value = intent.getStringExtra(PAGE)
        setContent { Root(this, app) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(PAGE)?.let { wanted.value = it }
    }

    override fun onStart() {
        super.onStart()
        app.fleet.visible = true
        app.fleet.look()
        returns.value++
        val filter = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packages, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        // Opening Core is asking what is new, but not each time one comes back from another app.
        val now = app.fleet.state.value
        if (app.store.config.value.run { welcomed && mode != UpdateMode.OFF } && !now.checking && System.currentTimeMillis() - now.checked > HOUR) app.fleet.checkNow()
    }

    override fun onStop() {
        app.fleet.visible = false
        unregisterReceiver(packages)
        super.onStop()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 31) unwatchBlur()
        super.onDestroy()
    }

    @RequiresApi(31)
    private fun watchBlur() {
        val listener = Consumer<Boolean> { canBlur.value = it }
        blurListener = listener
        windowManager.addCrossWindowBlurEnabledListener(listener)
    }

    @RequiresApi(31)
    private fun unwatchBlur() {
        @Suppress("UNCHECKED_CAST")
        (blurListener as? Consumer<Boolean>)?.let(windowManager::removeCrossWindowBlurEnabledListener)
    }

    /** Blurs the wallpaper behind Core. */
    fun blur(on: Boolean) {
        if (Build.VERSION.SDK_INT < 31 || on == blurred) return
        blurred = on
        window.attributes = window.attributes.apply {
            blurBehindRadius = if (on) (BLUR_DP * resources.displayMetrics.density).toInt() else 0
            flags = if (on) flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND else flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        }
    }

    companion object {
        const val PAGE = "page"

        /** Update everything. */
        const val ALL = "all"

        /** Show the page of Android that waits. */
        const val CONFIRM = "confirm"
        private const val BLUR_DP = 26
        private const val HOUR = 3_600_000L
    }
}
