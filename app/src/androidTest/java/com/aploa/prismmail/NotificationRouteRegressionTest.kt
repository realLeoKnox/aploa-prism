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
            fun notification(id: Long, title: String, nonce: String) = PushNotification.build(
                ctx, "route_fixture", title, "Synthetic fixture", parsePushMailId(id), PushIntent.account(prefs), nonce)
            assertEquals(MailIdStatus.ACCOUNT_CHANGED,
                PushIntent.read(PushIntent.create(ctx, parsePushMailId(ids[0]), "different-account"), prefs)?.result?.status)
            assertEquals(MailIdStatus.INVALID,
                PushIntent.read(PushIntent.create(ctx, parsePushMailId("invalid"), PushIntent.account(prefs)), prefs)?.result?.status)
            val firstNote = notification(ids[0], "Route notification one", "fixture-1")
            val secondNote = notification(ids[1], "Route notification two", "fixture-2")
            val first = requireNotNull(firstNote.contentIntent)
            val second = requireNotNull(secondNote.contentIntent)
            assertNotEquals(first, second)
            assertNotEquals(firstNote.group, secondNote.group)
            assertEquals("aploa-mail:fixture-1", firstNote.group)
            assertEquals("aploa-mail:fixture-2", secondNote.group)
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("route_fixture", "Route fixture", NotificationManager.IMPORTANCE_DEFAULT))
            fun post(tag: String, note: Notification) {
                nm.notify(tag, 0, note)
            }
            fun snapshot(name: String) {
                // Only a disposable emulator with synthetic data reaches this code.
                device.executeShellCommand("mkdir -p /data/local/tmp/dot-layout")
                device.executeShellCommand("screencap -p /data/local/tmp/dot-layout/$name.png")
                val tree = java.io.ByteArrayOutputStream()
                device.dumpWindowHierarchy(tree)
                val encoded = android.util.Base64.encodeToString(tree.toByteArray(), android.util.Base64.NO_WRAP)
                device.executeShellCommand("printf '%s' '$encoded' | base64 -d > /data/local/tmp/dot-layout/$name.xml")
            }
            fun bindings(stage: String) {
                val active = nm.activeNotifications
                active.forEach { n ->
                    android.util.Log.i("AploaRouteFixture", "$stage tag=${n.tag} id=${n.id} group=${n.groupKey} " +
                        "summary=${n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0} " +
                        "content=${n.notification.contentIntent} first=${n.notification.contentIntent == first} second=${n.notification.contentIntent == second}")
                }
                val pending = device.executeShellCommand("dumpsys activity intents | grep -A 5 -B 1 com.aploa.prismmail")
                pending.lineSequence().forEach { android.util.Log.i("AploaRouteFixture", "$stage PI $it") }
            }
            fun locateTitle(title: String): androidx.test.uiautomator.UiObject2 {
                repeat(4) {
                    val node = device.wait(Until.findObject(By.text(title)), 2_000)
                    if (node != null) return node
                    device.swipe(device.displayWidth / 2, device.displayHeight * 4 / 5,
                        device.displayWidth / 2, device.displayHeight / 2, 20)
                }
                error("Missing visible notification title $title")
            }
            fun expandGroupIfNeeded(title: String, sibling: String, tag: String) {
                // Collapsed SystemUI group renders both child titles in the same group row,
                // and touching a preview can send the summary's launcher intent instead.
                // Use the nearest common ancestor expander, never another app's group.
                val titleNode = locateTitle(title)
                var node = titleNode.parent
                val expand = By.res(java.util.regex.Pattern.compile(".*:id/expand_button"))
                while (node != null) {
                    if (node.findObject(By.text(sibling)) != null) {
                        // A whole shade/scroll container is not a single group row.
                        if (node.visibleBounds.height() > device.displayHeight / 2) break
                        val button = node.findObjects(expand).filter {
                            it.visibleBounds.height() > 0 && it.visibleBounds.width() > 0
                        }.minByOrNull { it.visibleBounds.top }
                        if (button != null && !button.contentDescription.orEmpty().contains("collapse", ignoreCase = true)) {
                            android.util.Log.i("AploaRouteFixture", "expand candidate group tag=$tag bounds=${button.visibleBounds}")
                            button.click()
                            device.waitForIdle()
                            snapshot("expanded-$tag")
                        }
                        break
                    }
                    node = node.parent
                }
            }
            fun tapNotification(title: String, tag: String, expected: PendingIntent, body: String, sibling: String? = null) {
                val until = SystemClock.elapsedRealtime() + 5_000
                while (nm.activeNotifications.none { it.tag == tag } && SystemClock.elapsedRealtime() < until)
                    SystemClock.sleep(100)
                bindings("before-$tag")
                val posted = nm.activeNotifications.singleOrNull { it.tag == tag }
                assertNotNull("Notification $tag absent", posted)
                assertEquals("System notification contentIntent differs from created PendingIntent", expected, posted?.notification?.contentIntent)
                assertTrue(device.openNotification())
                locateTitle(title)
                device.waitForIdle()
                snapshot("before-$tag")
                if (sibling != null) expandGroupIfNeeded(title, sibling, tag)
                val titleNode = locateTitle(title)
                android.util.Log.i("AploaRouteFixture", "tap title=$title bounds=${titleNode.visibleBounds}")
                titleNode.click()
                if (!device.wait(Until.hasObject(By.textContains(body)), 15_000)) {
                    snapshot("after-failed-$tag")
                    bindings("after-failed-$tag")
                    // This supplemental diagnostic must NEVER turn a failed tray tap into a pass.
                    // Sending exactly the same token while the now-visible app is foreground
                    // distinguishes PendingIntent creation/delivery from the SystemUI click boundary.
                    val direct = runCatching {
                        expected.send()
                        device.wait(Until.hasObject(By.textContains(body)), 15_000)
                    }.getOrDefault(false)
                    android.util.Log.i("AploaRouteFixture", "direct_same_pending_intent_route=$direct tag=$tag")
                    snapshot("after-direct-$tag")
                    fail("Tray tap did not route to $body; direct same PendingIntent=$direct")
                }
            }
            // Both actual tray notifications coexist before any Activity is started.
            post("fixture-1", firstNote)
            post("fixture-2", secondNote)
            tapNotification("Route notification one", "fixture-1", first, "Route body 1", "Route notification two")
            backToInbox()
            // Foreground Activity routes via onNewIntent, second pending remains independent.
            tapNotification("Route notification two", "fixture-2", second, "Route body 2")
            backToInbox()
            device.pressHome()
            // Simulate Firebase's launcher Intent extras in a backgrounded task.
            // Shell starts the synthetic launcher Intent from the background instead
            // of relying on foreground privileges of the instrumentation process.
            val launched = device.executeShellCommand("am start -W -a android.intent.action.MAIN " +
                "-c android.intent.category.LAUNCHER -n ${ctx.packageName}/.MainActivity " +
                "-f 0x34000000 --es google.message_id synthetic-fcm --el mail_id ${ids[2]}")
            assertFalse("Synthetic background start failed: $launched", launched.contains("Error:"))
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
            val uncachedNote = notification(999L, "Route uncached notification", "fixture-uncached")
            val uncached = requireNotNull(uncachedNote.contentIntent)
            post("fixture-uncached", uncachedNote)
            tapNotification("Route uncached notification", "fixture-uncached", uncached, "邮件详情")
            val deadline = SystemClock.elapsedRealtime() + 10_000L
            while (SystemClock.elapsedRealtime() < deadline &&
                !PushTrace.recent(ctx).contains("detail cache_miss")) SystemClock.sleep(150)
            assertTrue(PushTrace.recent(ctx).contains("detail cache_miss"))
            assertTrue(PushTrace.recent(ctx).contains("detail request_by_id"))
            backToInbox()
            // Deliberately construct a group with a generic summary. This represents
            // an OS/server-grouped notification: expand it and tap the child, not its preview.
            nm.cancelAll()
            val group = "fixture-explicit-group"
            val groupedOne = Notification.Builder.recoverBuilder(ctx,
                notification(ids[0], "Grouped mail one", "group-child-1")).setGroup(group).build()
            val groupedTwo = Notification.Builder.recoverBuilder(ctx,
                notification(ids[1], "Grouped mail two", "group-child-2")).setGroup(group).build()
            val summaryIntent = PendingIntent.getActivity(ctx, 73,
                ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val summary = Notification.Builder(ctx, "route_fixture")
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle("Mail group summary").setContentText("Two new mails")
                .setGroup(group).setGroupSummary(true).setContentIntent(summaryIntent).build()
            post("group-child-1", groupedOne)
            post("group-child-2", groupedTwo)
            post("group-summary", summary)
            tapNotification("Grouped mail one", "group-child-1", requireNotNull(groupedOne.contentIntent),
                "Route body 1", "Grouped mail two")
            backToInbox()
            android.util.Log.i("AploaRegression", "NOTIFICATION_ROUTE_REGRESSION_PASSED")
        } finally {
            ctx.getSystemService(NotificationManager::class.java).cancelAll()
            prefs.clearSession()
            prefs.onboardingDone = false
        }
    }
}
