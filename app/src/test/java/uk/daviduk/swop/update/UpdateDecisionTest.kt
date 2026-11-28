package uk.daviduk.swop.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateDecisionTest {

    private fun asset(name: String) =
        ReleaseAsset(name, ReleaseParser.DOWNLOAD_PREFIX + "x/$name", 3_000_000, null)

    private fun release(tag: String, prerelease: Boolean, commit: String = "abc", apk: Boolean = true) =
        Release(tag, tag, prerelease, commit, "2026-11-28T19:00:00Z", if (apk) asset("swop-$tag.apk") else null)

    private val releases = listOf(
        release("latest-debug", true, commit = "main2"),
        release("pr-52", true, commit = "pr52b"),
        release("pr-49", true, commit = "pr49a"),
        release("v1.0.0", false),
        release("v1.0.10", false),
        release("v1.0.9", false),
        release("v2.0.0", false, apk = false),
    )

    @Test
    fun versionsCompareNumerically() {
        assertTrue(ReleaseParser.isNewer("v1.0.10", "1.0.9"))
        assertTrue(ReleaseParser.isNewer("1.1", "1.0.5"))
        assertFalse(ReleaseParser.isNewer("v1.0.0", "1.0.0"))
        assertFalse(ReleaseParser.isNewer("1.0", "1.0.0"))
        assertFalse(ReleaseParser.isNewer("0.9.9", "1.0.0"))
    }

    @Test
    fun stablePicksNewestReleaseWithAnApk() {
        val result = UpdateDecision.decide(releases, Channels.STABLE, BuildInfo("1.0.0", "", isRelease = true))
        assertTrue(result is CheckResult.Available)
        assertEquals("v1.0.10", (result as CheckResult.Available).release.tag)
    }

    @Test
    fun stableUpToDate() {
        val result = UpdateDecision.decide(releases, Channels.STABLE, BuildInfo("1.0.10", "", isRelease = true))
        assertTrue(result is CheckResult.UpToDate)
    }

    @Test
    fun mainComparesCommits() {
        val same = UpdateDecision.decide(releases, Channels.MAIN, BuildInfo("1.0.0", "MAIN2", isRelease = false))
        assertTrue(same is CheckResult.UpToDate)
        val other = UpdateDecision.decide(releases, Channels.MAIN, BuildInfo("1.0.0", "main1", isRelease = false))
        assertTrue(other is CheckResult.Available)
        val unknown = UpdateDecision.decide(releases, Channels.MAIN, BuildInfo("1.0.0", "", isRelease = false))
        assertTrue(unknown is CheckResult.Available)
    }

    @Test
    fun closedPullRequestIsReported() {
        val result = UpdateDecision.decide(releases, "pr-40", BuildInfo("1.0.0", "x", isRelease = false))
        assertEquals(CheckResult.ChannelGone("pr-40"), result)
    }

    @Test
    fun listsPullRequestBuilds() {
        assertEquals(listOf(52, 49), UpdateDecision.prChannels(releases))
    }

    @Test
    fun channelsFollowTheBuild() {
        assertEquals(Channels.STABLE, Channels.default(isRelease = true, buildSource = "pr-52"))
        assertEquals("pr-52", Channels.default(isRelease = false, buildSource = "pr-52"))
        assertEquals(Channels.MAIN, Channels.default(isRelease = false, buildSource = "local"))
        // A release build never follows test builds, even if one was saved.
        assertEquals(Channels.STABLE, Channels.sanitise("main", isRelease = true, buildSource = "release"))
        assertEquals("pr-7", Channels.sanitise("pr-7", isRelease = false, buildSource = "main"))
        assertEquals(Channels.MAIN, Channels.sanitise("stable", isRelease = false, buildSource = "main"))
        assertFalse(Channels.isPr("pr-x"))
    }
}
