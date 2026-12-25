package com.aploa.prismmail

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic content in the test APK's preferences, not the real mailbox. */
@RunWith(AndroidJUnit4::class)
class CacheRegressionTest {
    @Test fun encryptedCacheIsScopedAndCleared() {
        val prefs = Prefs(InstrumentationRegistry.getInstrumentation().context)
        prefs.clearSession()
        try {
            prefs.username = "synthetic-account-a"
            prefs.sessionCookie = "synthetic-session"
            val epoch = prefs.sessionGeneration
            val content = JSONObject().put("subject", "synthetic mail")
            prefs.writeCache("detail:123", epoch, content)
            assertEquals("synthetic mail", prefs.readCache("detail:123")?.getJSONObject("data")?.getString("subject"))
            assertNull(prefs.readCache("detail:124"))
            prefs.username = "synthetic-account-b"
            assertNull(prefs.readCache("detail:123"))
            prefs.clearSession()
            prefs.sessionCookie = "synthetic-new-session"
            prefs.writeCache("detail:123", epoch, content)
            assertNull(prefs.readCache("detail:123"))
        } finally {
            prefs.clearSession()
        }
    }
}
