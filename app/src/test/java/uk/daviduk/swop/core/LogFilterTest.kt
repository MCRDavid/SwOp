package uk.daviduk.swop.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LogFilterTest {

    // Lines taken from the first report on the test phone (Android 17).
    private val sample = listOf(
        "--------- beginning of system",
        "11-07 12:01:26.930 I/ImeTracker(17394): uk.daviduk.swop:ff6bbf2f: onCancelled at PHASE_CLIENT_ALREADY_HIDDEN",
        "11-07 12:01:30.433 D/InsetsController(17394): hide(ime())",
        "11-07 12:06:59.882 I/SwOpHop (17394): Hop to Three (23420) on subId 10, slot 2, from FlexiFone (O2) (23410)",
        "11-07 12:06:59.882 W/JavaBinder(17394): ibinderForJavaObject: 0x746bc378c0 is not a Binder object",
        "11-07 12:06:59.882 E/Parcel  (17394): Native binder in markForBinder is null for non-null jobject",
        "11-07 12:07:02.640 I/SwOpHop (17394): setNetworkSelectionModeManual returned true after 2766 ms",
        "11-07 12:07:42.965 W/libc    (17394): Access denied finding property \"vendor.display.enable_optimal_refresh_rate\"",
        "11-07 12:07:42.968 D/VRI[MainActivity]@9112b9e(17394): registerCallbacksForSync syncBuffer=false",
        "11-07 12:07:50.000 W/SomethingElse(17394): a real warning",
        "11-07 12:07:51.000 E/AndroidRuntime(17394): FATAL EXCEPTION: main",
        "11-07 12:07:52.000 D/SwOpTile(17394): tile debug line",
    )

    @Test
    fun keepsSwOpLinesWarningsAndCrashes() {
        assertEquals(
            listOf(
                sample[3],
                sample[6],
                sample[9],
                sample[10],
                sample[11],
                "(2 Shizuku binder warnings left out: \"is not a Binder object\" or \"markForBinder is null\")",
            ),
            LogFilter.filter(sample, 150),
        )
    }

    @Test
    fun keepsOnlyTheLastLines() {
        val lines = (1..10).map { "11-07 12:00:00.000 I/SwOpHop (1): line $it" }
        assertEquals(lines.takeLast(3), LogFilter.filter(lines, 3))
    }
}
