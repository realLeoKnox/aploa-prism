package com.aploa.prismmail

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import android.view.accessibility.AccessibilityNodeInfo

/** Synthetic content only, never run with embedded production configuration. */
@RunWith(AndroidJUnit4::class)
class ReaderLayoutRegressionTest {
    @Test fun toolbarDrawerAndUnifiedReader() {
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
        fun launch(id: Long? = null) {
            val intent = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            id?.let { intent.putExtra("mail_id", it.toString()) }
            ctx.startActivity(intent)
        }
        fun waitText(value: String) = device.wait(Until.hasObject(By.textContains(value)), 15_000)
        // A successfully scrolled-off title can become stale between the lookup and reading its bounds.
        // Re-query the hierarchy; never turn an unresolved stale node into a false success.
        fun boundsOf(selector: BySelector): android.graphics.Rect? {
            repeat(5) {
                try {
                    return device.findObject(selector)?.visibleBounds
                } catch (_: StaleObjectException) {
                    SystemClock.sleep(100)
                }
            }
            error("Could not obtain fresh bounds for $selector")
        }
        fun readerScrollBounds(): android.graphics.Rect? {
            return device.findObjects(By.scrollable(true)).mapNotNull {
                try { it.visibleBounds } catch (_: StaleObjectException) { null }
            }.maxByOrNull { it.width() * it.height() }
        }
        val outputDir = "/data/local/tmp/dot-layout"
        device.executeShellCommand("mkdir -p $outputDir")
        fun shot(name: String) {
            // Save under shell ownership: Gradle uninstalls app/test APKs before host-side adb pull.
            val stem = "$outputDir/layout-${device.displayWidth}x${device.displayHeight}-$name"
            device.executeShellCommand("screencap -p $stem.png")
            val xml = ByteArrayOutputStream()
            device.dumpWindowHierarchy(xml)
            val encoded = android.util.Base64.encodeToString(xml.toByteArray(), android.util.Base64.NO_WRAP)
            device.executeShellCommand("printf '%s' '' > $stem.b64")
            for (chunk in encoded.chunked(4000)) device.executeShellCommand("printf '%s' '$chunk' >> $stem.b64")
            device.executeShellCommand("base64 -d $stem.b64 > $stem.xml; rm -f $stem.b64")
            android.util.Log.i("AploaLayout", "Saved $name on ${device.displayWidth}x${device.displayHeight}")
        }
        fun scrollNode(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (n == null) return null
            if (n.isScrollable && n.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD }) return n
            for (i in 0 until n.childCount) scrollNode(n.getChild(i))?.let { return it }
            return null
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
                var lastGesture = "none"
                repeat(5) { attempt ->
                    val before = boundsOf(subject)
                    if (before != null && !before.isEmpty) {
                        val web = if (id == 2L) boundsOf(By.clazz("android.webkit.WebView")) else null
                        val bounds = web?.takeIf { it.height() > 80 } ?: readerScrollBounds()
                        val x = bounds?.centerX() ?: device.displayWidth / 2
                        val barBottom = boundsOf(By.text("邮件详情"))?.bottom ?: 0
                        val actionsTop = boundsOf(By.text("回复"))?.top ?: device.displayHeight
                        val top = maxOf(bounds?.top ?: device.displayHeight / 5, barBottom + 8)
                        val bottom = minOf(bounds?.bottom ?: device.displayHeight * 4 / 5, actionsTop - 8)
                        assertTrue("No reader gesture space: $top..$bottom", bottom - top > 50)
                        lastGesture = "$x,${bottom - 12} to $x,${top + 12}"
                        // First use UiAutomator, then an independent shell touch injection if no motion.
                        if (attempt < 3) device.swipe(x, bottom - 12, x, top + 12, 45)
                        else device.executeShellCommand("input swipe $x ${bottom - 12} $x ${top + 12} 420")
                        SystemClock.sleep(350)
                        android.util.Log.i("AploaLayout", "Reader $id attempt $attempt $lastGesture; subject before=$before after=${boundsOf(subject)}; scroll=$bounds")
                    }
                }
                shot("reader-$id-scrolled")
                val remaining = boundsOf(subject)
                if (remaining != null && !remaining.isEmpty) {
                    // Accessibility scroll is a diagnostic contrast, not a substitute for touch acceptance.
                    val node = scrollNode(inst.uiAutomation.rootInActiveWindow)
                    val acted = node?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) ?: false
                    SystemClock.sleep(500)
                    android.util.Log.i("AploaLayout", "Reader $id accessibility action=$acted subject after=${boundsOf(subject)}")
                    shot("reader-$id-accessibility")
                    fail("Reader $id header still visible after touch gestures ($lastGesture); accessibility scroll=$acted")
                }
                assertTrue("Static reader app bar disappeared", waitText("邮件详情"))
                if (id == 1L) assertTrue("Plain body not available after scrolling", waitText("Plain paragraph"))
                else {
                    val web = device.findObject(By.clazz("android.webkit.WebView"))
                    assertNotNull("HTML WebView not visible", web)
                    assertTrue("HTML WebView has no visible height", web!!.visibleBounds.height() > 30)
                }
            }
            android.util.Log.i("AploaLayout", "LAYOUT_REGRESSION_PASSED")
        } finally {
            prefs.clearSession()
            prefs.onboardingDone = false
        }
    }
}
