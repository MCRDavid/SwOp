package uk.daviduk.swop.update

import org.json.JSONArray

/** One APK attached to a GitHub release. */
data class ReleaseAsset(
    val name: String,
    val url: String,
    val size: Long,
    /** "sha256:<hex>" when GitHub reports it (newer releases), else null. */
    val digest: String?,
)

/** The parts of a GitHub release the updater uses. */
data class Release(
    val tag: String,
    val title: String,
    val prerelease: Boolean,
    /** For SwOp's test releases this is the full commit SHA they were built from. */
    val commit: String,
    /** ISO 8601, for example 2026-11-28T19:20:00Z. */
    val publishedAt: String,
    val apk: ReleaseAsset?,
)

/** Parses the GitHub REST "list releases" response. Kept free of Android calls for unit tests. */
object ReleaseParser {

    /** Only APKs served from this repository's release downloads are accepted. */
    const val DOWNLOAD_PREFIX = "https://github.com/MCRDavid/SwOp/releases/download/"

    fun parse(json: String): List<Release> {
        val array = JSONArray(json)
        val out = ArrayList<Release>(array.length())
        for (i in 0 until array.length()) {
            val r = array.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            val assets = r.optJSONArray("assets") ?: JSONArray()
            var apk: ReleaseAsset? = null
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                val name = a.optString("name")
                val url = a.optString("browser_download_url")
                if (!name.endsWith(".apk") || !url.startsWith(DOWNLOAD_PREFIX)) continue
                apk = ReleaseAsset(
                    name = name,
                    url = url,
                    size = a.optLong("size"),
                    digest = a.optString("digest").takeIf { it.startsWith("sha256:") },
                )
                break
            }
            out += Release(
                tag = r.optString("tag_name"),
                title = r.optString("name"),
                prerelease = r.optBoolean("prerelease"),
                commit = r.optString("target_commitish"),
                publishedAt = r.optString("published_at"),
                apk = apk,
            )
        }
        return out
    }

    /** "1.2.3" or "v1.2.3" to comparable parts; anything after a "-" is ignored. */
    fun versionParts(version: String): List<Int> =
        version.removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = versionParts(candidate)
        val b = versionParts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
