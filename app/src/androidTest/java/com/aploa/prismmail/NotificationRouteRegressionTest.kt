package com.aploa.prismmail

import android.Manifest
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Notification
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic only: tests actual PendingIntent identity/delivery and system-style extras, never FCM itself. */
@RunWith(AndroidJUnit4::class)
class NotificationRouteRegressionTest {
    @Test fun coldWarmBackgroundMultipleAndMissingTarget() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(inst)
        val ctx = inst.targetContext
        val prefs = Prefs(ctx)
        assertTrue(device.executeShellCommand("getprop ro.kernel.qemu").trim() == "1" ||
            device.executeShellCommand("getprop ro.boot.qemu").trim() == "1" ||
            Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        assertTrue(Prefs.DEFAULT_SERVER.isEmpty() && prefs.sessionCookie.isEmpty())
        if (Build.VERSION.SDK_INT >= 33) inst.uiAutomation.grantRuntimePermission(
            ctx.packageName, Manifest.permission.POST_NOTIFICATIONS)
        fun waitText(text: String) {
            assertTrue("Missing $text", device.wait(Until.hasObject(By.textContains(text)), 15_000))
        }
        fun backToInbox() { device.pressBack(); waitText("收件箱") }
        try {
            prefs.onboardingDone = true
            prefs.decodeFx = false
            prefs.server = "https://aploa-route.invalid"
            prefs.username = "synthetic-route"
            prefs.sessionCookie = "synthetic-session"
            val generation = prefs.sessionGeneration
            // Deliberately omit the list entirely and seed only detail entries.
            val ids = listOf(4294967297L, 8589934594L, 3L)
            for ((i, id) in ids.withIndex()) {
                prefs.writeCache("detail:$id", generation, JSONObject()
                    .put("id", id).put("mailbox_id", 1).put("folder", "inbox")
                    .put("sender", "Fixture <sender@example.invalid>")
                    .put("recipient_address", "fixture@example.invalid")
                    .put("subject", "Route fixture ${i+1}").put("body_text", "Route body ${i+1}")
                    .put("is_read", true).put("created_at", "2026-12-25T00:00:00Z"))
            }
            fun pending(id: Long) = PendingIntent.getActivity(ctx, 0,
                PushIntent.create(ctx, parsePushMailId(id), PushIntent.account(prefs)),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            assertEquals(MailIdStatus.ACCOUNT_CHANGED,
                PushIntent.read(PushIntent.create(ctx, parsePushMailId(ids[0]), "different-account"), prefs)?.result?.status)
            assertEquals(MailIdStatus.INVALID,
                PushIntent.read(PushIntent.create(ctx, parsePushMailId("invalid"), PushIntent.account(prefs)), prefs)?.result?.status)
            val first = pending(ids[0])
            val second = pending(ids[1])
            assertNotEquals(first, second)
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("route_fixture", "Route fixture", NotificationManager.IMPORTANCE_DEFAULT))
            fun post(tag: String, title: String, pi: PendingIntent) {
                nm.notify(tag, 0, Notification.Builder(ctx, "route_fixture")
                    .setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle(title)
                    .setContentText("Synthetic fixture").setContentIntent(pi).setAutoCancel(true).build())
            }
            fun tapNotification(title: String) {
                assertTrue(device.openNotification())
                waitText(title)
                device.findObject(By.text(title)).click()
            }
            // Both actual tray notifications coexist before any Activity is started.
            post("fixture-1", "Route notification one", first)
            post("fixture-2", "Route notification two", second)
            tapNotification("Route notification one")
            waitText("Route body 1")
            backToInbox()
            // Foreground Activity routes via onNewIntent, second pending remains independent.
            tapNotification("Route notification two")
            waitText("Route body 2")
            backToInbox()
            device.pressHome()
            // Simulate Firebase's launcher Intent extras in a backgrounded task.
            val launcher = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("google.message_id", "synthetic-fcm")
                .putExtra("mail_id", ids[2])
            ctx.startActivity(launcher)
            waitText("Route body 3")
            backToInbox()
            val missing = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("google.message_id", "synthetic-no-id")
            ctx.startActivity(missing)
            waitText("通知没有携带邮件 ID")
            device.findObject(By.text("知道了")).click()
            waitText("收件箱")
            val trace = PushTrace.recent(ctx)
            assertTrue(trace.contains("activity onCreate source=app id=VALID"))
            assertTrue(trace.contains("activity onNewIntent source=app id=VALID"))
            assertTrue(trace.contains("source=system_fcm id=VALID"))
            assertTrue(trace.contains("source=system_fcm id=MISSING"))
            assertTrue(trace.contains("detail request_by_id"))
            assertFalse(trace.contains("synthetic-fcm"))
            assertFalse(trace.contains(ids[0].toString()))
            // Uncached direct route: open the reader and attempt fetch by ID, not a list lookup.
            post("fixture-uncached", "Route uncached notification", pending(999L))
            tapNotification("Route uncached notification")
            waitText("邮件详情")
            val deadline = SystemClock.elapsedRealtime() + 10_000L
            while (SystemClock.elapsedRealtime() < deadline &&
                !PushTrace.recent(ctx).contains("detail cache_miss")) SystemClock.sleep(150)
            assertTrue(PushTrace.recent(ctx).contains("detail cache_miss"))
            assertTrue(PushTrace.recent(ctx).contains("detail request_by_id"))
            backToInbox()
            android.util.Log.i("AploaRegression", "NOTIFICATION_ROUTE_REGRESSION_PASSED")
        } finally {
            ctx.getSystemService(NotificationManager::class.java).cancelAll()
            prefs.clearSession()
            prefs.onboardingDone = false
        }
    }
}
