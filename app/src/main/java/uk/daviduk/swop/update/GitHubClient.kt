package uk.daviduk.swop.update

import uk.daviduk.swop.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The updater's only network access: GitHub's public REST API for this repository's
 * releases, and the release APK downloads. No account, token or identifier is sent;
 * GitHub sees an ordinary anonymous request (IP address and a generic User-Agent).
 * Blocking calls: use a background thread.
 */
object GitHubClient {

    // 30 is plenty: open pull requests, latest-debug and recent stable releases.
    private const val RELEASES_URL = "https://api.github.com/repos/MCRDavid/SwOp/releases?per_page=30"
    private const val USER_AGENT = "SwOp-updater"
    private const val TIMEOUT_MS = 20_000
    /** SwOp is about 3 MB; refuse anything absurdly large. */
    private const val MAX_APK_BYTES = 60L * 1024 * 1024

    fun releases(): List<Release> {
        val conn = open(RELEASES_URL)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        try {
            val code = conn.responseCode
            if (code == 403 || code == 429) throw IOException("GitHub is limiting requests. Try again in an hour.")
            if (code != 200) throw IOException("GitHub answered $code")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return ReleaseParser.parse(body)
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads [asset] to [target], reporting progress 0 to 100, and checks its SHA-256 when GitHub gives one. */
    fun download(asset: ReleaseAsset, target: File, onProgress: (Int) -> Unit) {
        require(asset.url.startsWith(ReleaseParser.DOWNLOAD_PREFIX)) { "Unexpected download address" }
        if (asset.size > MAX_APK_BYTES) throw IOException("The APK is unexpectedly large")
        target.parentFile?.mkdirs()
        val conn = open(asset.url)
        // Release downloads redirect to GitHub's file host; HTTPS to HTTPS redirects are followed.
        conn.instanceFollowRedirects = true
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            if (conn.responseCode != 200) throw IOException("Download failed (${conn.responseCode})")
            if (!conn.url.protocol.equals("https", ignoreCase = true)) throw IOException("Download was not over HTTPS")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.size
            var done = 0L
            var lastPercent = -1
            conn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        done += n
                        if (done > MAX_APK_BYTES) throw IOException("The APK is unexpectedly large")
                        digest.update(buf, 0, n)
                        output.write(buf, 0, n)
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            conn.disconnect()
        }
        val expected = asset.digest?.removePrefix("sha256:")
        if (expected != null) {
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(expected, ignoreCase = true)) {
                target.delete()
                throw IOException("The download is damaged (checksum does not match)")
            }
        }
    }

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.setRequestProperty("User-Agent", "$USER_AGENT/${BuildConfig.VERSION_NAME}")
        return conn
    }
}
