package com.aploa.prismmail

import org.junit.Assert.*
import org.junit.Test

class NotificationRoutingTest {
    @Test fun validPositiveLongsAndNumericExtras() {
        for (value in listOf<Any>(" 123 ", 123, 123L, "9223372036854775807")) {
            val expected = value.toString().trim().toLong()
            assertEquals(MailIdResult(expected, MailIdStatus.VALID), parsePushMailId(value))
        }
    }
    @Test fun rejectMissingMalformedOverflowAndNonInteger() {
        for (value in listOf(null, "", "  ")) assertEquals(MailIdStatus.MISSING, parsePushMailId(value).status)
        for (value in listOf<Any>("0", "-1", "1.2", "1e5", "9223372036854775808", "abc", true, 1.0)) {
            assertEquals(MailIdResult(null, MailIdStatus.INVALID), parsePushMailId(value))
        }
    }
}
