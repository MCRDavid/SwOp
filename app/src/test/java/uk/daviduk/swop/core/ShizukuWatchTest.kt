package uk.daviduk.swop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuWatchTest {

    @Test
    fun roundTrips() {
        val events = listOf(
            ShizukuWatch.Event(ShizukuWatch.Kind.STARTED, 1_000L, 0L),
            ShizukuWatch.Event(ShizukuWatch.Kind.STOPPED, 2_000L, 1_500L),
            ShizukuWatch.Event(ShizukuWatch.Kind.FOUND_STOPPED, 9_000L, 3_000L),
        )
        assertEquals(events, ShizukuWatch.decode(ShizukuWatch.encode(events)))
    }

    @Test
    fun skipsBadLines() {
        val text = "STARTED,1,0\nnonsense\nUNKNOWN,1,2\nSTOPPED,x,2\nSTOPPED,5,4"
        assertEquals(
            listOf(
                ShizukuWatch.Event(ShizukuWatch.Kind.STARTED, 1L, 0L),
                ShizukuWatch.Event(ShizukuWatch.Kind.STOPPED, 5L, 4L),
            ),
            ShizukuWatch.decode(text),
        )
        assertTrue(ShizukuWatch.decode("").isEmpty())
    }

    @Test
    fun keepsOnlyTheNewest() {
        var list = emptyList<ShizukuWatch.Event>()
        repeat(ShizukuWatch.MAX_EVENTS + 5) {
            list = ShizukuWatch.add(list, ShizukuWatch.Event(ShizukuWatch.Kind.STARTED, it.toLong(), 0L))
        }
        assertEquals(ShizukuWatch.MAX_EVENTS, list.size)
        assertEquals(5L, list.first().atMillis)
    }
}
