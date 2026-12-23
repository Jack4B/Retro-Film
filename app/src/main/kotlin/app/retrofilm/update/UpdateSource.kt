package app.retrofilm.update

import app.retrofilm.core.engine.pack.DownloadResult
import app.retrofilm.core.engine.pack.PackDownloader
import app.retrofilm.core.engine.pack.UrlPolicy
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Skąd biorą się wydania i pliki (w testach podstawiane bez sieci). Wywołania blokują wątek. */
interface UpdateSource {
    /** Lista wydań; bez [testing] tylko ostatnie stabilne. */
    @Throws(IOException::class)
    fun releases(testing: Boolean): String

    fun download(
        release: AppRelease,
        dest: File,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ): DownloadResult
}

/**
 * GitHub Releases repozytorium aplikacji (D8): tylko HTTPS i hosty z listy, stały User-Agent, bez identyfikatorów i
 * telemetrii. Plik jest przyjmowany dopiero po zgodności rozmiaru i SHA-256.
 */
class GitHubUpdateSource : UpdateSource {
    private val downloader = PackDownloader(UrlPolicy(FILE_HOSTS))

    override fun releases(testing: Boolean): String {
        val conn = URL(if (testing) "$API?per_page=$PAGE" else "$API/latest").openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", PackDownloader.USER_AGENT)
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.use(::readText)
        } finally {
            conn.disconnect()
        }
    }

    private fun readText(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(BUFFER)
        while (true) {
            val n = input.read(buf)
            if (n < 0) return out.toString("UTF-8")
            out.write(buf, 0, n)
            if (out.size() > MAX_BYTES) throw IOException("Za duża odpowiedź")
        }
    }

    override fun download(
        release: AppRelease,
        dest: File,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ): DownloadResult =
        downloader.download(release.apkUrl, dest, release.sha256, release.bytes, isCancelled, onProgress)

    companion object {
        const val PAGE_URL = "https://github.com/Jack4B/Retro-Film/releases"
        private const val API = "https://api.github.com/repos/Jack4B/Retro-Film/releases"
        private const val PAGE = 30
        private const val TIMEOUT_MS = 15_000
        private const val BUFFER = 16 * 1024
        private const val MAX_BYTES = 2 * 1024 * 1024

        // github.com przekierowuje plik wydania na jeden z hostów zasobów
        private val FILE_HOSTS =
            setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
    }
}
