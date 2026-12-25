package com.aploa.prismmail

import org.junit.Assert.*
import org.junit.Test

class LoadRegressionTest {
    @Test fun oldQueryCannotReplaceNewQuery() {
        val a = BulkScope("inbox", "alpha", "one.example")
        val b = BulkScope("inbox", "beta", "one.example")
        assertFalse(shouldApplyLoad(1, 2, a, b))
        assertFalse(shouldApplyLoad(2, 2, a, b))
        assertFalse(shouldApplyLoad(1, 2, b, b))
        assertTrue(shouldApplyLoad(2, 2, b, b))
    }
    @Test fun filtersAndFoldersRemainPartOfRequestIdentity() {
        val a = BulkScope("inbox", "", "one.example", "a@one.example")
        assertFalse(shouldApplyLoad(1, 1, a, a.copy(folder = "sent")))
        assertFalse(shouldApplyLoad(1, 1, a, a.copy(recipientAddress = "b@one.example")))
        assertFalse(shouldApplyLoad(1, 1, a, a.copy(recipientDomain = "two.example")))
    }
    @Test fun unicodeDecodeCellsPreserveUtf16Offsets() {
        val cells = decodeCells("A🚀邮件")
        assertEquals(listOf("A", "🚀", "邮", "件"), cells.map { it.text })
        assertEquals(listOf(0, 1, 3, 4), cells.map { it.offset })
    }
}
