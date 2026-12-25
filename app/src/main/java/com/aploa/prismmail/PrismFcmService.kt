package com.aploa.prismmail

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID

/** FCM data/foreground receiver; background notification+data may be displayed by Firebase. */
class PrismFcmService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val prefs = Prefs(applicationContext)
        prefs.fcmToken = token
        CoroutineScope(Dispatchers.IO).launch { Api(prefs).registerDevice(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val prefs = Prefs(applicationContext)
        val result = parsePushMailId(message.data["mail_id"])
        PushTrace.record(this, "receive callback type=${if (message.notification == null) "data" else "notification_data"} id=${result.status}")
        if (prefs.sessionCookie.isEmpty()) {
            PushTrace.record(this, "receive ignored no_session")
            return
        }
        prefs.lastPushReceivedAt = System.currentTimeMillis()
        val title = message.notification?.title ?: message.data["title"] ?: "AploaMail 新邮件"
        val body = message.notification?.body ?: message.data["body"]
            ?: message.data["subject"] ?: ""
        showNotification(title, body, result, PushIntent.account(prefs))
    }

    private fun showNotification(title: String, body: String, result: MailIdResult, account: String?) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "新邮件", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val nonce = UUID.randomUUID().toString()
        val intent = PushIntent.create(this, result, account, nonce)
        val pending = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true).setContentIntent(pending).build()
        nm.notify("mail:$nonce", 0, notif)
        PushTrace.record(this, "notification posted id=${result.status}")
    }

    companion object {
        const val CHANNEL = "prism_mail"

        /** Fetch current token (no-op/failure without google-services.json) and register it. */
        fun fetchAndRegister(context: Context) {
            try {
                FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val token = task.result ?: return@addOnCompleteListener
                        val prefs = Prefs(context.applicationContext)
                        prefs.fcmToken = token
                        CoroutineScope(Dispatchers.IO).launch { Api(prefs).registerDevice(token) }
                    } else {
                        val prefs = Prefs(context.applicationContext)
                        if (prefs.sessionCookie.isNotEmpty()) prefs.pushRegistrationStatus = "FCM token 获取失败"
                    }
                }
            } catch (_: Exception) {
                // Firebase not configured: no raw token or private address gets displayed.
                val prefs = Prefs(context.applicationContext)
                if (prefs.sessionCookie.isNotEmpty()) prefs.pushRegistrationStatus = "FCM 未配置或不可用"
            }
        }
    }
}

