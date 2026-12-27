package io.github.burnout293.core.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.burnout293.core.MainActivity
import io.github.burnout293.core.R
import io.github.burnout293.core.data.Member

/** The one notification for all the apps, and the one of a page of Android that waits. */
class Notices(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    val on: Boolean get() = manager.areNotificationsEnabled()

    fun versions(count: Int, text: String) = show(VERSIONS, if (count > 1) "$count nouvelles versions" else "1 nouvelle version", text, null)

    fun confirm(member: Member) = show(CONFIRM, "${member.title} est prête", "Touche ici pour confirmer l’installation.", MainActivity.CONFIRM)

    fun forget() = manager.cancel(VERSIONS)

    fun forgetConfirm() = manager.cancel(CONFIRM)

    private fun show(id: Int, title: String, text: String, page: String?) {
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Mises à jour", NotificationManager.IMPORTANCE_LOW))
        manager.notify(
            id,
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notice).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open(context, page)).setAutoCancel(true).build(),
        )
    }

    companion object {
        const val CHANNEL = "updates"
        const val VERSIONS = 1
        const val CONFIRM = 2

        fun open(context: Context, page: String?): PendingIntent = PendingIntent.getActivity(
            context, page.hashCode(), Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).putExtra(MainActivity.PAGE, page),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
