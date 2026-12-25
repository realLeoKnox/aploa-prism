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
import java.io.File

/** Synthetic content only, never run with embedded production configuration. */
@RunWith(AndroidJUnit4::class)
class ReaderLayoutRegressionTest {
    @Test fun toolbarDrawerAndUnifiedReader() {
        assumeTrue(Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("sdk_gphone"))
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val prefs = Prefs(ctx)
        assumeTrue(Prefs.DEFAULT_SERVER.isEmpty() && prefs.sessionCookie.isEmpty())
        val device = UiDevice.getInstance(inst)
        if (Build.VERSION.SDK_INT >= 33) inst.uiAutomation.grantRuntimePermission(
            ctx.packageName, Manifest.permission.POST_NOTIFICATIONS)
        fun launch(id: Long? = null) {
            val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            id?.let { intent.putExtra("mail_id", it.toString()) }
            ctx.startActivity(intent)
        }
        fun waitText(value: String) = device.wait(Until.hasObject(By.textContains(value)), 15_000)
        fun shot(name: String) {
            val dir = ctx.getExternalFilesDir(null) ?: return
            device.takeScreenshot(File(dir, "layout-${device.displayWidth}x${device.displayHeight}-$name.png"))
        }
        try {
            prefs.onboardingDone = false
            prefs.appearanceKey = "dark"
            prefs.decodeFx = true
            launch()
            assertTrue(waitText("Welcome to AploaMail"))
            shot("onboarding")
            val start = By.text("开始使用")
            if (!device.hasObject(start)) {
                repeat(4) {
                    if (!device.hasObject(start)) device.swipe(device.displayWidth / 2,
                        device.displayHeight * 3 / 4, device.displayWidth / 2,
                        device.displayHeight / 3, 40)
                }
            }
            assertTrue(device.hasObject(start))
            device.findObject(start).click()
            assertTrue(waitText("登录你的 AploaMail 服务器"))
            shot("login")
            prefs.server = "https://aploa-regression.invalid"
            prefs.username = "synthetic-layout"
            prefs.sessionCookie = "layout-session"
            val generation = prefs.sessionGeneration
            val items = JSONArray()
            for (id in 1L..2L) {
                val item = JSONObject().put("id", id).put("mailbox_id", 1).put("folder", "inbox")
                    .put("sender", "Layout sender <layout@example.invalid>")
                    .put("recipient_address", "fixture@one.example").put("recipient_domain", "one.example")
                    .put("subject", "Reader fixture $id").put("preview", "Preview")
                    .put("is_read", true).put("created_at", "2026-12-25T00:00:00Z")
                items.put(item)
                val mail = JSONObject(item.toString())
                if (id == 1L) mail.put("body_text", (1..45).joinToString("\n\n") { "Plain paragraph $it" })
                else mail.put("body_html", (1..45).joinToString("") { "<p>HTML paragraph $it</p>" })
                prefs.writeCache("detail:$id", generation, mail)
            }
            prefs.writeCache(JSONArray(listOf("page", "inbox", "", "", "")).toString(),
                generation, JSONObject().put("total", 2).put("items", items))
            launch()
            assertTrue(waitText("Reader fixture 1"))
            SystemClock.sleep(900)
            val title = device.findObject(By.text("收件箱"))
            assertNotNull("Inbox title missing", title)
            val titleWidth = title!!.visibleBounds.width()
            assertTrue("Inbox title clipped to one character: $titleWidth px",
                titleWidth >= android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
                    40f, ctx.resources.displayMetrics).toInt())
            shot("inbox")
            val drawer = By.descContains("打开菜单")
            assertTrue(device.wait(Until.hasObject(drawer), 5_000))
            device.findObject(drawer).click()
            assertTrue(waitText("全部域名"))
            SystemClock.sleep(400)
            val panel = device.findObject(By.desc("导航侧栏"))
            assertNotNull("Drawer panel not found", panel)
            assertTrue("Drawer occupies too much of the screen",
                panel!!.visibleBounds.width() <= device.displayWidth * 0.80f)
            shot("drawer")
            device.pressBack()

            for (id in 1L..2L) {
                launch(id)
                val subject = By.text("Reader fixture $id")
                assertTrue("Subject $id not found", device.wait(Until.hasObject(subject), 15_000))
                SystemClock.sleep(1000)
                shot("reader-$id-top")
                // Start the gesture inside the actual reader viewport (after toolbar, before bottom actions).
                // For HTML, swipe inside the WebView itself, not the native header.
                repeat(5) {
                    if (device.hasObject(subject)) {
                        val web = if (id == 2L) device.findObject(By.clazz("android.webkit.WebView")) else null
                        val scroll = device.findObject(By.scrollable(true))
                        val bounds = web?.visibleBounds ?: scroll?.visibleBounds
                        val x = bounds?.centerX() ?: device.displayWidth / 2
                        val top = bounds?.top ?: device.displayHeight / 5
                        val bottom = bounds?.bottom ?: device.displayHeight * 4 / 5
                        assertTrue("No reader gesture space", bottom - top > 30)
                        device.swipe(x, bottom - 10, x, top + 10, 55)
                        SystemClock.sleep(300)
                    }
                }
                shot("reader-$id-scrolled")
                assertFalse("Reader $id header stayed fixed", device.hasObject(subject))
                assertTrue("Static reader app bar disappeared", waitText("邮件详情"))
                if (id == 1L) assertTrue("Plain body not available after scrolling", waitText("Plain paragraph"))
                else {
                    val web = device.findObject(By.clazz("android.webkit.WebView"))
                    assertNotNull("HTML WebView not visible", web)
                    assertTrue("HTML WebView has no visible height", web!!.visibleBounds.height() > 30)
                }
            }
        } finally {
            prefs.clearSession()
            prefs.onboardingDone = false
        }
    }
}
