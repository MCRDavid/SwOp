package uk.daviduk.swop.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uk.daviduk.swop.core.HopLog
import java.io.File

class HopHistoryTextTest {

    private val words = HopHistoryText.Words(
        noNetwork = "No network",
        unknownTarget = "Next network",
        success = "Success",
        failures = mapOf("TIMEOUT" to "Failed: timed out"),
        failedOther = "Failed",
    )

    private fun entry(t: Long = 0, failure: String? = null, targetName: String = "O2", targetNumeric: String = "23410") =
        HopLog.Entry(t, 10, targetNumeric, targetName, "23430", "EE", "23410", "O2", 4200, true, failure, "Now on O2", null)

    @Test
    fun networkLabel() {
        assertEquals("O2 (23410)", HopHistoryText.network("O2", "23410", words))
        assertEquals("23410", HopHistoryText.network("", "23410", words))
        assertEquals("23410", HopHistoryText.network("23410", "23410", words))
        assertEquals("EE", HopHistoryText.network("EE", "", words))
        assertEquals("No network", HopHistoryText.network(" ", "", words))
    }

    @Test
    fun targetFallsBackWhenUnknown() {
        assertEquals("Next network", HopHistoryText.target(entry(targetName = "", targetNumeric = ""), words))
        assertEquals("O2 (23410)", HopHistoryText.target(entry(), words))
    }

    @Test
    fun outcome() {
        assertEquals("Success", HopHistoryText.outcome(entry(), words))
        assertEquals("Failed: timed out", HopHistoryText.outcome(entry(failure = "TIMEOUT"), words))
        assertEquals("Failed", HopHistoryText.outcome(entry(failure = "SOMETHING_NEW"), words))
    }

    @Test
    fun seconds() {
        assertEquals("4.2 s", HopHistoryText.seconds(4200))
        assertEquals("33.2 s", HopHistoryText.seconds(33_249))
        assertEquals("0.0 s", HopHistoryText.seconds(-5))
    }

    @Test
    fun newestFirst() {
        val sorted = HopHistoryText.newestFirst(listOf(entry(1), entry(3), entry(2)))
        assertEquals(listOf(3L, 2L, 1L), sorted.map { it.startedAtMillis })
    }

    /** Every HopFailure needs its own label on the screen. */
    @Test
    fun everyFailureHasAString() {
        val strings = File("src/main/res/values/strings_history.xml").readText()
        HopHistoryText.failureNames.forEach {
            assertTrue("Missing label for $it", strings.contains("name=\"history_failed_${it.lowercase()}\""))
        }
    }
}
