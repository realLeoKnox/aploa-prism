package com.aploa.prismmail

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run only on a disposable emulator with a clean account and a non-routable synthetic server. */
@RunWith(AndroidJUnit4::class)
class StartupDetailRegressionTest {
    @Test fun firstRunThenCachedListAndTenDetails() {
        assumeTrue(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone"))
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val prefs = Prefs(ctx)
        assumeTrue(prefs.sessionCookie.isEmpty() && Prefs.DEFAULT_SERVER.isEmpty())
        val device = UiDevice.getInstance(inst)
        if (Build.VERSION.SDK_INT >= 33) inst.uiAutomation.grantRuntimePermission(
            ctx.packageName, Manifest.permission.POST_NOTIFICATIONS)
        fun launch() {
            val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ctx.startActivity(intent)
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
                repeat(12) {
                    if (!device.hasObject(target)) {
                        val list = device.findObject(By.scrollable(true))
                            ?: error("No scrollable list")
                        val bounds = list.visibleBounds
                        device.swipe(bounds.centerX(), bounds.bottom - bounds.height() / 6,
                            bounds.centerX(), bounds.bottom - bounds.height() / 2, 55)
                        SystemClock.sleep(250)
                    }
                }
                if (!device.hasObject(target)) {
                    device.dumpWindowHierarchy(java.io.File(ctx.getExternalFilesDir(null), "list-failure.xml"))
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
                repeat(6) {
                    if (!device.hasObject(target)) device.swipe(device.displayWidth / 2,
                        device.displayHeight * 4 / 5, device.displayWidth / 2, device.displayHeight / 4, 25)
                }
                tap(text)
            }
            scrollTo("关于 AploaMail")
            assertTrue(waitText("构建日期 (UTC)"))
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
        } finally {
            prefs.clearSession()
            prefs.onboardingDone = false
        }
    }
}
