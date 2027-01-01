package com.vuhpquang.appdepot.android

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vuhpquang.appdepot.MainActivity
import com.vuhpquang.appdepot.R

/** Update notifications. Every one opens Home. Silent no-op while notifications are off or denied. */
object Notifications {
    const val CHANNEL_ID = "updates"
    private const val ID_AVAILABLE = 1001
    private const val ID_FINISH = 1002
    private const val ID_CONFIRM = 1003
    private const val ID_UPDATED_BASE = 2000
    private const val ID_FAILED_BASE = 10_000

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.channel_updates_desc) },
        )
    }

    private fun homeIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    @SuppressLint("MissingPermission") // areNotificationsEnabled() covers the runtime permission
    private fun post(context: Context, id: Int, title: String, text: String): Boolean {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false
        ensureChannel(context)
        nm.notify(
            id,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_depot)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(homeIntent(context))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build(),
        )
        return true
    }

    /** "3 app updates" with the names. Replaces the previous one. */
    fun updatesAvailable(context: Context, names: List<String>): Boolean {
        if (names.isEmpty()) return true
        return post(context, ID_AVAILABLE, context.resources.getQuantityString(R.plurals.notif_updates_title, names.size, names.size), names.joinToString(", "))
    }

    /** "Updated ZenTask to 0.15.2". One per app. */
    fun updated(context: Context, slug: String, name: String, version: String) =
        post(context, ID_UPDATED_BASE + (slug.hashCode() and 0xFFF), context.getString(R.string.notif_updated_title, name, version), "")

    /** Downloads the user started and left: ready, and waiting for them to confirm the install. */
    fun confirmInstall(context: Context, names: List<String>): Boolean {
        val one = names.singleOrNull()
        return post(
            context, ID_CONFIRM,
            if (one != null) context.getString(R.string.notif_confirm_title, one)
            else context.resources.getQuantityString(R.plurals.notif_confirm_title_many, names.size, names.size),
            if (one != null) context.getString(R.string.notif_confirm_text) else names.joinToString(", "),
        )
    }

    /** The user is back: the confirmations open by themselves. */
    fun clearConfirm(context: Context) = NotificationManagerCompat.from(context).cancel(ID_CONFIRM)

    /** An install the user started failed after they left App Depot. One per app; the next try takes it away. */
    fun installFailed(context: Context, slug: String, name: String, message: String) =
        post(context, failedId(slug), context.getString(R.string.notif_failed_title, name), message)

    fun clearFailed(context: Context, slug: String) = NotificationManagerCompat.from(context).cancel(failedId(slug))

    private fun failedId(slug: String) = ID_FAILED_BASE + (slug.hashCode() and 0xFFF)

    /** Installs that need the user: "Tap to finish updating". */
    fun finishUpdating(context: Context, names: List<String>): Boolean {
        if (names.isEmpty()) return true
        return post(context, ID_FINISH, context.getString(R.string.notif_finish_title), context.getString(R.string.notif_finish_text, names.joinToString(", ")))
    }
}
