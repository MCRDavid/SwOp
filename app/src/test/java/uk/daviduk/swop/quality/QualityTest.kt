package uk.daviduk.swop.quality

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityTest {

    private fun sig(dbm: Int?, level: Int = 3, radio: String = "4G") = SignalReading(level, radio, dbm)

    @Test fun median() {
        assertNull(QualityMath.median(emptyList()))
        assertEquals(5L, QualityMath.median(listOf(9, 5, 1)))
        assertEquals(4L, QualityMath.median(listOf(1, 3, 5, 9)))
    }

    @Test fun signalRatingUsesRsrpOn4gAnd5g() {
        assertEquals(Rating.GOOD, Assess.signal(sig(-90)))
        assertEquals(Rating.FAIR, Assess.signal(sig(-105)))
        assertEquals(Rating.POOR, Assess.signal(sig(-118, level = 4)))
        assertEquals(Rating.GOOD, Assess.signal(sig(-80, radio = "5G")))
    }

    @Test fun signalRatingFallsBackToBars() {
        assertEquals(Rating.POOR, Assess.signal(sig(null, level = 1)))
        assertEquals(Rating.FAIR, Assess.signal(sig(-70, level = 2, radio = "3G")))
        assertEquals(Rating.UNKNOWN, Assess.signal(sig(null, level = -1)))
        assertEquals(Rating.UNKNOWN, Assess.signal(null))
    }

    @Test fun latencyAndSpeedRatings() {
        assertEquals(Rating.GOOD, Assess.latency(LatencyResult(listOf(40, 50, 60), 0)))
        assertEquals(Rating.POOR, Assess.latency(LatencyResult(listOf(400), 0)))
        assertEquals(Rating.POOR, Assess.latency(LatencyResult(emptyList(), 5)))
        assertEquals(Rating.UNKNOWN, Assess.latency(null))
        assertEquals(Rating.FAIR, Assess.speed(SpeedResult(1, 1, 5.0, null)))
    }

    @Test fun overallIsTheWorstMeasured() {
        val r = QualityResult("23410", "O2", signal = sig(-85), latency = LatencyResult(listOf(300), 0))
        assertEquals(Rating.POOR, Assess.overall(r))
        assertEquals(Rating.UNKNOWN, Assess.overall(QualityResult("1", "x")))
        assertEquals(Rating.POOR, Assess.overall(QualityResult("1", "x", hopFailed = true)))
    }

    @Test fun bestPrefersFasterNetwork() {
        val slow = QualityResult("23410", "O2", signal = sig(-85), latency = LatencyResult(listOf(40), 0),
            speed = SpeedResult(500_000, 3000, 1.5, 100))
        val fast = QualityResult("23420", "Three", signal = sig(-100), latency = LatencyResult(listOf(60), 0),
            speed = SpeedResult(500_000, 300, 30.0, 80))
        val failed = QualityResult("23430", "EE", hopFailed = true)
        assertEquals("23420", Assess.best(listOf(slow, failed, fast))?.numeric)
        assertNull(Assess.best(listOf(failed)))
    }

    @Test fun failedDownloadRanksBelowASlowOne() {
        // Phone log, 28 November 2026: O2 download timed out, EE gave 21 Mbit/s, yet O2 won
        // because the missing speed was left out of its score.
        val o2 = QualityResult("23410", "O2", signal = sig(-80), latency = LatencyResult(listOf(203, 60, 349, 47), 1),
            speed = SpeedResult.failed(6000))
        val ee = QualityResult("23430", "EE", signal = sig(-100), latency = LatencyResult(listOf(58, 58, 57, 50, 67), 0),
            speed = SpeedResult(2_000_000, 1312, 21.0, 309))
        assertEquals("23430", Assess.best(listOf(o2, ee))?.numeric)
        assertEquals(Rating.POOR, Assess.speed(o2.speed))
    }

    @Test fun rankModeChangesTheWinner() {
        // Phone, 28 November 2026 18:55: EE faster with better ping, O2 stronger signal.
        val o2 = QualityResult("23410", "O2", signal = sig(-84), latency = LatencyResult(listOf(107), 0),
            speed = SpeedResult(2_000_000, 1343, 31.0, 486))
        val ee = QualityResult("23430", "EE", signal = sig(-102), latency = LatencyResult(listOf(39), 0),
            speed = SpeedResult(2_000_000, 825, 41.0, 223))
        val both = listOf(o2, ee)
        assertEquals("23430", Assess.best(both, RankMode.SPEED_FIRST)?.numeric)
        assertEquals("23410", Assess.best(both, RankMode.BALANCED)?.numeric)
        assertEquals("23410", Assess.best(both, RankMode.SIGNAL_FIRST)?.numeric)
        val p = Assess.pick(both, RankMode.SPEED_FIRST)!!
        assertEquals("23410", p.runnerUp?.numeric)
        assertTrue(p.bestScore > p.runnerUpScore!!)
    }

    @Test fun scoreParts() {
        assertEquals(1.0, Assess.speedScore(SpeedResult(1, 1, 100.0, null))!!, 0.0)
        assertEquals(0.5, Assess.speedScore(SpeedResult(1, 1, 25.0, null))!!, 0.001)
        assertEquals(0.0, Assess.speedScore(SpeedResult.failed(10))!!, 0.0)
        assertEquals(1.0, Assess.pingScore(LatencyResult(listOf(20), 0))!!, 0.0)
        assertEquals(0.5, Assess.pingScore(LatencyResult(listOf(20), 1))!!, 0.001)
        assertEquals(0.0, Assess.pingScore(LatencyResult(emptyList(), 5))!!, 0.0)
        assertNull(Assess.pingScore(null))
        assertEquals(1.0, Assess.signalScore(sig(-70))!!, 0.0)
        assertNull(Assess.total(QualityResult("1", "x", signal = sig(-90), hopFailed = true), RankMode.BALANCED))
        assertEquals(72, Assess.percent(0.724))
    }

    @Test fun bestOnSignalOnly() {
        val a = QualityResult("1", "A", signal = sig(-112))
        val b = QualityResult("2", "B", signal = sig(-92))
        assertEquals("2", Assess.best(listOf(a, b))?.numeric)
    }

    @Test fun speedUsesSecondHalf() {
        // First half slow (250 KB in 900 ms), second half fast (250 KB in 100 ms).
        val samples = listOf(0L to 16_000L, 900L to 250_000L, 1000L to 500_000L)
        assertEquals(20.0, QualityMath.estimateMbps(samples), 0.01)
    }

    @Test fun speedFallsBackToWholeTransfer() {
        val samples = listOf(0L to 10_000L, 50L to 20_000L, 200L to 40_000L)
        assertEquals(1.6, QualityMath.estimateMbps(samples), 0.01)
        assertEquals(0.0, QualityMath.estimateMbps(emptyList()), 0.0)
        assertEquals(0.0, QualityMath.estimateMbps(listOf(0L to 1000L)), 0.0)
    }

    @Test fun serverUrl() {
        val ok = ServerUrl.parse(" https://speed.example.org/backend/garbage.php?ckSize=1 ")
        assertTrue(ok is ServerUrl.Parsed.Ok)
        ok as ServerUrl.Parsed.Ok
        assertEquals("speed.example.org", ok.host)
        assertEquals(443, ok.port)
        assertEquals(8080, (ServerUrl.parse("http://192.168.1.2:8080/f.bin") as ServerUrl.Parsed.Ok).port)
        assertEquals(ServerUrl.Parsed.Bad(ServerUrl.Reason.EMPTY), ServerUrl.parse("  "))
        assertEquals(ServerUrl.Parsed.Bad(ServerUrl.Reason.NOT_HTTP), ServerUrl.parse("ftp://x.org/f"))
        assertEquals(ServerUrl.Parsed.Bad(ServerUrl.Reason.NOT_A_LINK), ServerUrl.parse("speed test"))
    }

    @Test fun libreSpeedServersAreValidHttpsLinks() {
        assertTrue(LibreSpeedServers.LIST.first().name.contains("UK"))
        LibreSpeedServers.LIST.forEach {
            val p = ServerUrl.parse(it.url)
            assertTrue(it.url, p is ServerUrl.Parsed.Ok && p.https)
        }
    }

    @Test fun dataUsageResetsEachMonth() {
        val u = DataUsage("2026-11", 1000)
        assertEquals(DataUsage("2026-11", 1500), u.plus("2026-11", 500))
        assertEquals(DataUsage("2026-12", 500), u.plus("2026-12", 500))
        assertEquals(0L, u.forMonth("2027-01").bytes)
    }

    @Test fun levels() {
        assertEquals(TestLevel.SIGNAL, TestLevel.fromName(null))
        assertEquals(TestLevel.LIGHT, TestLevel.fromName("LIGHT"))
        assertTrue(!TestLevel.SIGNAL.usesData)
        assertTrue(TestLevel.PING.needsServer)
    }
}
