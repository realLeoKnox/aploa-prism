package com.aploa.prismmail

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AttachmentRegressionTest {
    @Test fun metadataAndAuthenticatedBinaryDownload(): Unit = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val prefs = Prefs(ctx)
        val device = UiDevice.getInstance(inst)
        assertTrue(device.executeShellCommand("getprop ro.kernel.qemu").trim() == "1" ||
            device.executeShellCommand("getprop ro.boot.qemu").trim() == "1" ||
            Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        assertTrue(Prefs.DEFAULT_SERVER.isEmpty() && prefs.sessionCookie.isEmpty())
        val metadata = parseAttachments(JSONArray()
            .put(JSONObject().put("index", 8).put("name", "合同.pdf").put("size", "12 KB")
                .put("content_type", "application/pdf").put("download_url", "https://untrusted.invalid/"))
            .put("legacy.txt")
            .put(JSONObject().put("index", -5).put("name", "invalid")))
        assertEquals(listOf(8, 1), metadata.map { it.index })
        assertEquals("合同.pdf", metadata[0].name)
        assertEquals("application/pdf", metadata[0].mimeType)
        assertEquals("application/octet-stream", metadata[1].mimeType)
        assertFalse(saveAttachmentName("../bad\\name.pdf").contains('/'))
        assertFalse(saveAttachmentName("../bad\\name.pdf").contains('\\'))
        val bytes = byteArrayOf(0, 1, -1, 13, 10, 0, 42)
        val file = File.createTempFile("attachment-regression", ".tmp", ctx.cacheDir)
        try {
            prefs.server = "https://fixture.invalid"
            prefs.username = "synthetic-attachment"
            prefs.sessionCookie = "synthetic-cookie"
            var code = 200
            var disposition = true
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                assertEquals("fixture.invalid", req.url.host)
                assertEquals("/api/mails/123/attachments/8", req.url.encodedPath)
                assertEquals("prism_session=synthetic-cookie", req.header("Cookie"))
                assertEquals("prismmail", req.header("X-Requested-With"))
                val resp = Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .code(code).message("fixture").body(bytes.toResponseBody("application/octet-stream".toMediaType()))
                if (disposition) resp.header("Content-Disposition", "attachment; filename=fixture.bin")
                resp.build()
            }.build()
            val api = Api(prefs, client)
            api.downloadAttachment(123, 8, file)
            assertArrayEquals(bytes, file.readBytes())
            code = 404
            try {
                api.downloadAttachment(123, 8, file)
                fail("Expected HTTP 404")
            } catch (e: ApiException) { assertEquals(404, e.code) }
            assertFalse(file.exists())
            code = 200
            disposition = false
            try {
                api.downloadAttachment(123, 8, file)
                fail("Expected non-attachment response rejection")
            } catch (_: IllegalStateException) {}
            assertFalse(file.exists())
            // A definitive missing mail response must invalidate the old cached detail.
            prefs.writeCache("detail:123", prefs.sessionGeneration, JSONObject()
                .put("id", 123).put("mailbox_id", 1).put("folder", "inbox")
                .put("subject", "Stale fixture").put("body_text", "Old fixture"))
            val missingClient = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                assertEquals("/api/mails/123", req.url.encodedPath)
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(404)
                    .message("fixture missing").body("""{"detail":"Mail not found"}"""
                        .toResponseBody("application/json".toMediaType())).build()
            }.build()
            val missingApi = Api(prefs, missingClient)
            assertNotNull(missingApi.cachedDetail(123))
            try {
                missingApi.mailDetail(123)
                fail("Expected missing mail")
            } catch (e: ApiException) { assertEquals(404, e.code) }
            assertNull(missingApi.cachedDetail(123))
            android.util.Log.i("AploaRegression", "ATTACHMENT_REGRESSION_PASSED")
        } finally {
            file.delete()
            prefs.clearSession()
        }
    }
}
