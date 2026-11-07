package uk.daviduk.swop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogTest {

    @Test
    fun keepsTheLastLinesWithLevelTagAndError() {
        repeat(AppLog.MAX_LINES + 5) { AppLog.i("SwOpTest", "line $it") }
        AppLog.w("SwOpTest", "failed", IllegalStateException("boom"))

        val recent = AppLog.recent()
        assertEquals(AppLog.MAX_LINES, recent.size)
        assertTrue(recent.first().endsWith("I/SwOpTest: line 6"))
        assertTrue(recent.last().endsWith("W/SwOpTest: failed (java.lang.IllegalStateException: boom)"))
    }
}
