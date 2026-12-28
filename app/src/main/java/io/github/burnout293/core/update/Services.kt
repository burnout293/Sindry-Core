package io.github.burnout293.core.update

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import io.github.burnout293.core.CoreApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Looks once a day, installs what waited for a good moment, and does what the tile asked for. */
class FleetWork : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val running = HashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        running[params.jobId] = scope.launch {
            (application as CoreApp).fleet.work(params.jobId)
            jobFinished(params, false)
        }
        return true
    }

    /** The network left, for instance: Android calls again when it is back. */
    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** Hears what Android made of a file, and wakes Core after its own update, which cleans up behind it. */
class FleetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) return (context.applicationContext as CoreApp).fleet.returned()
        if (intent.action != ANSWER) return
        val question = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
        (context.applicationContext as CoreApp).fleet.answered(
            intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1), intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE), question,
        )
    }

    companion object {
        const val ANSWER = "fleet.ANSWER"
    }
}
