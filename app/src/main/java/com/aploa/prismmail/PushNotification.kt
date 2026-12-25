package com.aploa.prismmail

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import java.util.UUID

/** Per-mail presentation and tap identity for notifications built by the app.
 * Android may still impose a group on some OS/device versions; the group summary
 * is not a mail, and the user must expand it to pick an individual child.
 */
internal object PushNotification {
    fun build(
        context: Context, channel: String, title: String, body: String,
        result: MailIdResult, account: String?, nonce: String = UUID.randomUUID().toString(),
    ): Notification {
        val pending = PendingIntent.getActivity(
            context, 0, PushIntent.create(context, result, account, nonce),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // minSdk 26: native Builder has channels, grouping and BigTextStyle.
        // Unique explicit groups avoid the Android 7–14 automatic summary when supported,
        // whose launcher Intent cannot distinguish the mail selected in a collapsed preview.
        return Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title).setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setGroup("aploa-mail:$nonce")
            .setAutoCancel(true).setContentIntent(pending).build()
    }
}
