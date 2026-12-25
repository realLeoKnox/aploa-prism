package com.aploa.prismmail

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Run only on a disposable emulator with a clean account and a non-routable synthetic server. */
@RunWith(AndroidJUnit4::class)
class StartupDetailRegressionTest {
    @Test fun firstRunThenCachedListAndTenDetails() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(inst)
        // Do not mutate accounts on physical devices. Recognize actual emulator boot flags,
        // not just the Google API image's model/fingerprint spelling.
        val kernelQemu = device.executeShellCommand("getprop ro.kernel.qemu").trim()
        val bootQemu = device.executeShellCommand("getprop ro.boot.qemu").trim()
        val virtualHardware = Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish"
        assertTrue("Synthetic regression requires an Android emulator: hardware=${Build.HARDWARE}",
            kernelQemu == "1" || bootQemu == "1" || virtualHardware)
        val ctx = inst.targetContext
        val prefs = Prefs(ctx)
        assertTrue("Synthetic regression requires empty embedded server and no existing session",
            Prefs.DEFAULT_SERVER.isEmpty() && prefs.sessionCookie.isEmpty())
        if (Build.VERSION.SDK_INT >= 33) inst.uiAutomation.grantRuntimePermission(
            ctx.packageName, Manifest.permission.POST_NOTIFICATIONS)
        fun launch() {
            val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ctx.startActivity(intent)
        }
        val evidenceDir = "/data/local/tmp/dot-layout"
        device.executeShellCommand("mkdir -p $evidenceDir")
        fun evidence(name: String) {
            device.executeShellCommand("screencap -p $evidenceDir/$name.png")
            val xml = java.io.ByteArrayOutputStream()
            device.dumpWindowHierarchy(xml)
            val b64 = android.util.Base64.encodeToString(xml.toByteArray(), android.util.Base64.NO_WRAP)
            device.executeShellCommand("printf '%s' '' > $evidenceDir/$name.b64")
            for (chunk in b64.chunked(4000)) device.executeShellCommand("printf '%s' '$chunk' >> $evidenceDir/$name.b64")
            device.executeShellCommand("base64 -d $evidenceDir/$name.b64 > $evidenceDir/$name.xml; rm -f $evidenceDir/$name.b64")
        }
        fun waitText(text: String) = device.wait(Until.hasObject(By.textContains(text)), 12_000)
        fun tap(text: String) {
            assertTrue("Missing UI text: $text", waitText(text))
            device.findObject(By.textContains(text)).click()
        }
        try {
            prefs.onboardingDone = false
            prefs.appearanceKey = "dark"
            prefs.decodeFx = false
            launch()
            assertTrue(waitText("Welcome to AploaMail"))
            tap("开始使用")
            assertTrue(waitText("登录你的 AploaMail 服务器"))
            assertTrue(prefs.onboardingDone)

            prefs.server = "https://aploa-regression.invalid"
            prefs.username = "synthetic-ui"
            prefs.sessionCookie = "synthetic-session"
            val generation = prefs.sessionGeneration
            val items = JSONArray()
            for (i in 1..10) {
                val item = JSONObject()
                    .put("id", i).put("mailbox_id", 1).put("folder", "inbox")
                    .put("sender", "Sender $i <sender$i@example.invalid>")
                    .put("recipient_address", "fixture@one.example")
                    .put("recipient_domain", "one.example")
                    .put("subject", "Synthetic subject $i")
                    .put("preview", "Synthetic preview $i")
                    .put("is_read", true)
                    .put("created_at", "2026-12-25T00:00:00Z")
                items.put(item)
                val detail = JSONObject(item.toString()).put("body_text", "Synthetic body $i")
                prefs.writeCache("detail:$i", generation, detail)
            }
            prefs.writeCache(JSONArray(listOf("page", "inbox", "", "", "")).toString(),
                generation, JSONObject().put("total", 10).put("items", items))
            val start = SystemClock.elapsedRealtime()
            launch()
            assertTrue(waitText("Synthetic subject 1"))
            android.util.Log.i("AploaRegression", "activity relaunch to first cached row: "
                + (SystemClock.elapsedRealtime() - start) + " ms")
            assertFalse(device.hasObject(By.textContains("Welcome to AploaMail")))
            // Use repeated openings of distinct cached messages, with no live mail server.
            // Rows below the fold are scrolled into view rather than assumed visible.
            for (i in 1..10) {
                val target = By.text("Synthetic subject $i")
                repeat(24) {
                    if (!device.hasObject(target)) {
                        // The failure screenshot showed subjects 7–10 after overshooting subject 5.
                        // Derive direction from the visible subjects and use a small controlled drag.
                        val visible = device.findObjects(By.textStartsWith("Synthetic subject ")).mapNotNull { row ->
                            try {
                                if (row.visibleBounds.isEmpty) null
                                else row.text?.removePrefix("Synthetic subject ")?.toIntOrNull()
                            } catch (_: StaleObjectException) { null }
                        }.sorted()
                        if (visible.isEmpty()) {
                            SystemClock.sleep(150)
                        } else {
                            val bounds = device.findObjects(By.scrollable(true)).mapNotNull {
                                try { it.visibleBounds } catch (_: StaleObjectException) { null }
                            }.maxByOrNull { it.width() * it.height() }
                                ?: error("No scrollable list")
                            val moveEarlier = i < visible.first()
                            val distance = (bounds.height() / 7).coerceAtLeast(24)
                            val y = bounds.centerY()
                            val endY = if (moveEarlier) y + distance else y - distance
                            android.util.Log.i("AploaRegression", "Locate $i visible=$visible; earlier=$moveEarlier; scroll=$bounds")
                            device.swipe(bounds.centerX(), y, bounds.centerX(), endY, 65)
                            SystemClock.sleep(350)
                        }
                    }
                }
                if (!device.hasObject(target)) {
                    evidence("list-failure")
                }
                assertTrue("Missing exact cached subject $i", device.hasObject(target))
                device.findObject(target).click()
                assertTrue(waitText("Synthetic body $i"))
                assertTrue(device.hasObject(target))
                if (i == 1) {
                    tap("回复")
                    assertTrue(waitText("写信"))
                    assertTrue(waitText("sender1@example.invalid"))
                    device.pressBack()
                    assertTrue(waitText("Synthetic body 1"))
                }
                android.util.Log.i("AploaRegression", "Verified exact detail $i")
                device.pressBack()
                assertTrue(waitText("收件箱"))
            }
            val direct = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("mail_id", "10")
            ctx.startActivity(direct)
            assertTrue(waitText("Synthetic body 10"))
            device.pressBack()
            assertTrue(waitText("收件箱"))
            val settings = By.descContains("设置")
            if (device.hasObject(settings)) device.findObject(settings).click()
            else {
                val overflow = By.descContains("更多操作")
                assertTrue(device.wait(Until.hasObject(overflow), 12_000))
                device.findObject(overflow).click()
                tap("设置")
            }
            fun scrollTo(text: String) {
                val target = By.textContains(text)
                repeat(12) {
                    if (!device.hasObject(target)) {
                        val bounds = device.findObjects(By.scrollable(true)).maxByOrNull {
                            it.visibleBounds.width() * it.visibleBounds.height()
                        }?.visibleBounds ?: android.graphics.Rect(0, device.displayHeight / 5,
                            device.displayWidth, device.displayHeight * 4 / 5)
                        device.swipe(bounds.centerX(), bounds.bottom - bounds.height() / 6,
                            bounds.centerX(), bounds.bottom - bounds.height() / 2, 55)
                        SystemClock.sleep(250)
                    }
                }
                assertTrue("Missing setting $text", waitText(text))
                val targetNode = device.findObject(target)
                var clickable = targetNode
                while (clickable != null && !clickable.isClickable) clickable = clickable.parent
                android.util.Log.i("AploaRegression", "Tap $text visible=${targetNode.visibleBounds}; clickable=${clickable?.visibleBounds}")
                (clickable ?: targetNode).click()
                SystemClock.sleep(600)
            }
            scrollTo("关于 AploaMail")
            if (!waitText("构建日期 (UTC)")) {
                evidence("about-date-missing")
                // The about body is scrollable on short screens. Look for the actual date, not just the title.
                repeat(5) {
                    if (!device.hasObject(By.textContains("构建日期 (UTC)"))) {
                        val bounds = device.findObjects(By.scrollable(true)).maxByOrNull {
                            it.visibleBounds.width() * it.visibleBounds.height()
                        }?.visibleBounds
                        if (bounds != null) device.swipe(bounds.centerX(), bounds.bottom - 16,
                            bounds.centerX(), bounds.top + 16, 45)
                        SystemClock.sleep(250)
                    }
                }
            }
            if (!waitText("构建日期 (UTC)")) evidence("about-date-final")
            assertTrue("About build date not visible", device.hasObject(By.textContains("构建日期 (UTC)")))
            assertTrue(waitText("提交："))
            val logo = By.descContains("点击回看粒子球")
            assertTrue(device.wait(Until.hasObject(logo), 12_000))
            device.findObject(logo).click()
            assertFalse(device.hasObject(By.textContains("Welcome to AploaMail")))
            device.pressBack()
            device.pressBack()
            scrollTo("推送诊断")
            assertTrue(waitText("通知权限"))
            assertTrue(waitText("FCM 注册"))
            assertTrue(waitText("最近应用接收"))
            assertFalse(device.hasObject(By.textContains("synthetic-session")))
            android.util.Log.i("AploaRegression", "STARTUP_DETAIL_REGRESSION_PASSED")
        } finally {
            prefs.clearSession()
            prefs.onboardingDone = false
        }
    }
}
