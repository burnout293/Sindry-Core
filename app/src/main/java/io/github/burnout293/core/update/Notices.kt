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

/** The one notification for all the apps, the one of a page of Android that waits, and the one that leads back to Core after its own update. */
class Notices(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    val on: Boolean get() = manager.areNotificationsEnabled()

    fun versions(count: Int, text: String) = show(VERSIONS, if (count > 1) "$count nouvelles versions" else "1 nouvelle version", text, null)

    /** [high]: in sight, over what is on screen. Otherwise only in the panel. */
    fun confirm(member: Member, high: Boolean) = show(CONFIRM, "${member.title} est prête", "Android attend ta réponse. Touche ici pour confirmer l’installation.", MainActivity.CONFIRM, high)

    fun missed(members: List<Member>) = show(CONFIRM, "Android n’a pas eu ta réponse", "Pas installé : ${members.joinToString { it.short }}. Touche ici pour relancer.", null)

    fun renewed(version: String) = show(RENEWED, "Sindry Core est à jour", "Version $version. Touche ici pour la rouvrir.", null)

    fun forgetRenewed() = manager.cancel(RENEWED)

    fun forget() = manager.cancel(VERSIONS)

    fun forgetConfirm() = manager.cancel(CONFIRM)

    private fun show(id: Int, title: String, text: String, page: String?, high: Boolean = false) {
        manager.createNotificationChannel(
            if (high) NotificationChannel(ANSWER, "Réponses attendues", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) }
            else NotificationChannel(CHANNEL, "Mises à jour", NotificationManager.IMPORTANCE_LOW),
        )
        manager.notify(
            id,
            Notification.Builder(context, if (high) ANSWER else CHANNEL).setSmallIcon(R.drawable.ic_notice).setContentTitle(title).setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open(context, page)).setAutoCancel(true).build(),
        )
    }

    companion object {
        const val CHANNEL = "updates"
        const val ANSWER = "answers"
        const val VERSIONS = 1
        const val CONFIRM = 2
        const val RENEWED = 3

        fun open(context: Context, page: String?): PendingIntent = PendingIntent.getActivity(
            context, page.hashCode(), Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).putExtra(MainActivity.PAGE, page),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
