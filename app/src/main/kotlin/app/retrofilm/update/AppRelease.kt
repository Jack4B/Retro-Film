package app.retrofilm.update

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Wydanie aplikacji na GitHubie z plikiem APK, którego sumę SHA-256 znamy przed pobraniem. */
data class AppRelease(
    val versionName: String,
    val versionCode: Long,
    val prerelease: Boolean,
    val notes: String,
    val apkUrl: String,
    val bytes: Long,
    val sha256: String
)

/**
 * Odpowiedź GitHub Releases API. Numer wersji pochodzi z wiersza `versionCode=…` w opisie, który dopisuje workflow
 * Release. Wydania bez niego (budowane poza CI, podpisane innym kluczem) i bez sumy SHA-256 są pomijane.
 */
object ReleaseFeed {
    private val CODE = Regex("""^versionCode=(\d+)\s*$""", RegexOption.MULTILINE)
    private const val DIGEST = "sha256:"
    private const val NOTES_MAX = 600

    /** Jedno wydanie (`/releases/latest`) albo lista (`/releases`); niepoprawny JSON rzuca [JSONException]. */
    @Throws(JSONException::class)
    fun parse(json: String): List<AppRelease> {
        val all = if (json.trimStart().startsWith("[")) JSONArray(json) else JSONArray().put(JSONObject(json))
        return (0 until all.length()).mapNotNull { release(all.getJSONObject(it)) }
    }

    /** Najnowsze wydanie nowsze niż [installed]; wersje testowe tylko przy [testing]. */
    fun newest(releases: List<AppRelease>, installed: Long, testing: Boolean): AppRelease? =
        releases.filter { it.versionCode > installed && (testing || !it.prerelease) }.maxByOrNull { it.versionCode }

    private fun release(o: JSONObject): AppRelease? {
        val body = o.optString("body")
        val code = CODE.find(body)?.groupValues?.get(1)?.toLongOrNull()
        val assets = o.optJSONArray("assets") ?: JSONArray()
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull {
            it.optString("name").endsWith(".apk") && it.optString("digest").startsWith(DIGEST)
        }
        if (code == null || apk == null || o.optBoolean("draft")) return null
        return AppRelease(
            versionName = o.getString("tag_name").removePrefix("v"),
            versionCode = code,
            prerelease = o.optBoolean("prerelease"),
            notes = body.replace(CODE, "").trim().take(NOTES_MAX),
            apkUrl = apk.getString("browser_download_url"),
            bytes = apk.getLong("size"),
            sha256 = apk.getString("digest").removePrefix(DIGEST)
        )
    }
}
