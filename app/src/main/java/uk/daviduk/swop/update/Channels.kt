package uk.daviduk.swop.update

/**
 * Where updates come from. Android only installs an update signed with the same key as
 * the installed app, so the choice depends on the build:
 *
 * - Release builds (release key): [STABLE] only, the newest v* GitHub release.
 * - Test builds (debug key): [MAIN] (the rolling latest-debug pre-release) or one pull
 *   request's pr-N pre-release.
 */
object Channels {
    const val STABLE = "stable"
    const val MAIN = "main"
    const val MAIN_TAG = "latest-debug"
    private const val PR_PREFIX = "pr-"

    fun isPr(channel: String) = channel.startsWith(PR_PREFIX) && prNumber(channel) != null
    fun prNumber(channel: String): Int? = channel.removePrefix(PR_PREFIX).toIntOrNull()
    fun forPr(number: Int) = "$PR_PREFIX$number"

    /** The default channel for a build: a pull request build follows its own pull request. */
    fun default(isRelease: Boolean, buildSource: String): String = when {
        isRelease -> STABLE
        isPr(buildSource) -> buildSource
        else -> MAIN
    }

    /** Keeps a saved channel valid for this build, so a release build never follows test builds. */
    fun sanitise(saved: String?, isRelease: Boolean, buildSource: String): String = when {
        saved == null -> default(isRelease, buildSource)
        isRelease -> STABLE
        saved == MAIN || isPr(saved) -> saved
        else -> default(isRelease, buildSource)
    }
}

/** What this installed build is. */
data class BuildInfo(val versionName: String, val sha: String, val isRelease: Boolean)

sealed class CheckResult {
    data class UpToDate(val release: Release?) : CheckResult()
    data class Available(val release: Release, val asset: ReleaseAsset) : CheckResult()
    /** The chosen pull request build no longer exists, usually because the PR closed. */
    data class ChannelGone(val channel: String) : CheckResult()
    data class Failed(val message: String) : CheckResult()
}

object UpdateDecision {

    fun decide(releases: List<Release>, channel: String, build: BuildInfo): CheckResult {
        if (channel == Channels.STABLE) {
            val newest = releases
                .filter { !it.prerelease && it.tag.startsWith("v") && it.apk != null }
                .maxWithOrNull { a, b -> compareVersions(a.tag, b.tag) }
                ?: return CheckResult.UpToDate(null)
            return if (ReleaseParser.isNewer(newest.tag, build.versionName)) {
                CheckResult.Available(newest, newest.apk!!)
            } else {
                CheckResult.UpToDate(newest)
            }
        }
        val tag = if (channel == Channels.MAIN) Channels.MAIN_TAG else channel
        val release = releases.firstOrNull { it.tag == tag }
            ?: return if (channel == Channels.MAIN) CheckResult.UpToDate(null) else CheckResult.ChannelGone(channel)
        val apk = release.apk ?: return CheckResult.UpToDate(release)
        // Test builds share one version number, so compare commits. A build that does
        // not know its commit (a local build without git) treats any test build as new.
        val same = build.sha.isNotEmpty() && release.commit.equals(build.sha, ignoreCase = true)
        return if (same) CheckResult.UpToDate(release) else CheckResult.Available(release, apk)
    }

    /** Open pull request test builds, newest PR number first. */
    fun prChannels(releases: List<Release>): List<Int> =
        releases.mapNotNull { r -> Channels.prNumber(r.tag)?.takeIf { Channels.isPr(r.tag) && r.apk != null } }
            .distinct().sortedDescending()

    private fun compareVersions(a: String, b: String): Int = when {
        ReleaseParser.isNewer(a, b) -> 1
        ReleaseParser.isNewer(b, a) -> -1
        else -> 0
    }
}
