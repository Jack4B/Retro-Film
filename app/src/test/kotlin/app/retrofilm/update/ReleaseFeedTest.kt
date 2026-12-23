package app.retrofilm.update

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Odczyt wydań z GitHub API: tylko te z numerem wersji i sumą SHA-256, testowe na życzenie. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReleaseFeedTest {
    private fun release(tag: String, body: String, prerelease: Boolean = false, digest: String? = "sha256:ab12") = """
        {"tag_name":"$tag","draft":false,"prerelease":$prerelease,"body":"$body","assets":[
          {"name":"notes.txt","size":3,"digest":"sha256:00","browser_download_url":"https://github.com/n"},
          {"name":"app-release.apk","size":31164457,"digest":${digest?.let { "\"$it\"" }},
           "browser_download_url":"https://github.com/$tag.apk"}]}
    """

    @Test fun latestReleaseIsASingleObject() {
        val r = ReleaseFeed.parse(release("v1.1.12", "versionCode=10112038")).single()
        assertEquals("1.1.12", r.versionName)
        assertEquals(10112038L, r.versionCode)
        assertEquals("ab12", r.sha256)
        assertEquals("https://github.com/v1.1.12.apk", r.apkUrl)
        assertEquals("", r.notes)
    }

    @Test fun notesComeWithoutTheVersionLine() {
        val r = ReleaseFeed.parse(release("v1.2.0", "Nowe ustawienia\\nversionCode=10200001")).single()
        assertEquals("Nowe ustawienia", r.notes)
    }

    @Test fun releasesWithoutVersionCodeOrDigestAreSkipped() {
        val list = "[" + release("v-test-2026-11-06-S", "Ziarno S", prerelease = true) + "," +
            release("v1.0.0", "versionCode=10000001", digest = null) + "]"
        assertTrue(ReleaseFeed.parse(list).isEmpty())
    }

    @Test fun newestRespectsInstalledVersionAndTestingChoice() {
        val list = ReleaseFeed.parse(
            "[" + release("v1.3.0-test.1", "versionCode=10300002", prerelease = true) + "," +
                release("v1.2.0", "versionCode=10200001") + "," + release("v1.1.12", "versionCode=10112038") + "]"
        )
        assertEquals("1.2.0", ReleaseFeed.newest(list, 10112000, testing = false)?.versionName)
        assertEquals("1.3.0-test.1", ReleaseFeed.newest(list, 10112000, testing = true)?.versionName)
        assertNull(ReleaseFeed.newest(list, 10200001, testing = false))
    }

    @Test fun garbageIsAnErrorNotACrashLater() {
        assertThrows(JSONException::class.java) { ReleaseFeed.parse("<html>") }
    }
}
