package com.aploa.prismmail

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

/** Explicit app notification and Firebase system notification share the same mail_id contract. */
internal object PushIntent {
    const val ACTION = "com.aploa.prismmail.OPEN_MAIL"
    const val MAIL_ID = "mail_id"
    private const val ACCOUNT = "aploa_push_account"

    fun account(prefs: Prefs): String? {
        if (prefs.username.isBlank() || prefs.server.isBlank()) return null
        return MessageDigest.getInstance("SHA-256")
            .digest((prefs.server + "\u0000" + prefs.username).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun create(context: Context, result: MailIdResult, account: String?, nonce: String = UUID.randomUUID().toString()): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = ACTION
            // Intent identity includes data, not extras. A unique opaque nonce prevents
            // collisions between notifications even for large IDs or identical hash codes.
            data = Uri.parse("aploa-notification://tap/$nonce")
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            result.id?.let { putExtra(MAIL_ID, it.toString()) }
            if (result.status == MailIdStatus.INVALID) putExtra(MAIL_ID, "invalid")
            account?.let { putExtra(ACCOUNT, it) }
        }

    data class Read(val result: MailIdResult, val source: String, val account: String?)

    @Suppress("DEPRECATION")
    fun read(intent: Intent?, prefs: Prefs): Read? {
        if (intent == null) return null
        return runCatching {
            val extras = intent.extras
            val own = intent.action == ACTION && intent.data?.scheme == "aploa-notification"
            val firebase = listOf("google.message_id", "gcm.message_id", "google.sent_time", "gcm.n.e")
                .any { extras?.containsKey(it) == true }
            val containsId = extras?.containsKey(MAIL_ID) == true
            if (!own && !firebase && !containsId && intent.action != ACTION) return@runCatching null
            val source = if (own) "app" else if (firebase) "system_fcm" else "intent"
            val result = parsePushMailId(extras?.get(MAIL_ID))
            val current = account(prefs)
            val bound = if (own) extras?.getString(ACCOUNT) else current
            val checked = if (bound != null && current != null && bound != current)
                MailIdResult(null, MailIdStatus.ACCOUNT_CHANGED) else result
            Read(checked, source, bound)
        }.getOrElse {
            Read(MailIdResult(null, MailIdStatus.INVALID), "unreadable_intent", null)
        }
    }
}

/** Only fixed stage/status codes, never raw IDs, tokens, addresses, subjects or payload. */
internal object PushTrace {
    private const val TAG = "AploaPushRoute"
    private const val PREFS = "push_navigation_diagnostics"
    @Synchronized fun record(context: Context, stage: String) {
        Log.i(TAG, stage)
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lines = p.getString("events", "").orEmpty().lineSequence().filter { it.isNotBlank() }.toList()
        p.edit().putString("events", (lines + "${Instant.now()} $stage").takeLast(20).joinToString("\n")).apply()
    }
    @Synchronized fun recent(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("events", "").orEmpty()
}
