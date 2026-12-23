package app.retrofilm.update

import android.content.pm.PackageInstaller
import app.retrofilm.core.engine.pack.DownloadFailure
import app.retrofilm.core.engine.pack.DownloadResult
import app.retrofilm.feature.settings.UpdateFailure
import app.retrofilm.feature.settings.UpdateStatus
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Przebieg aktualizacji bez sieci i bez systemowego instalatora. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateManagerTest {
    private val dir: File = Files.createTempDirectory("updates").toFile()

    private class FakeSource(var json: String? = RELEASE, var result: DownloadFailure? = null) : UpdateSource {
        override fun releases(testing: Boolean) = json ?: throw IOException("brak sieci")

        override fun download(
            release: AppRelease,
            dest: File,
            isCancelled: () -> Boolean,
            onProgress: (Float) -> Unit
        ): DownloadResult {
            onProgress(0.5f)
            result?.let { return DownloadResult.Failed(it) }
            dest.parentFile?.mkdirs()
            dest.writeText("apk")
            return DownloadResult.Ok(dest)
        }
    }

    private class FakeInstaller(var allowed: Boolean = true) : ApkInstaller {
        var asked = 0
        val installed = mutableListOf<String>()
        override fun allowed() = allowed

        override fun askPermission() {
            asked++
        }

        override fun install(apk: File) {
            installed += apk.name
        }
    }

    private val source = FakeSource()
    private val installer = FakeInstaller()

    /** [steps] po kolei; każdy czeka na koniec poprzedniej operacji. */
    private fun run(official: Boolean = true, vararg steps: (UpdateManager) -> Unit): UpdateManager = runBlocking {
        val app = InstalledApp("1.1.12", 10112000, official)
        val scope = CoroutineScope(coroutineContext)
        val manager = UpdateManager(app, source, installer, dir, scope)
        for (step in steps) {
            step(manager)
            scope.coroutineContext.job.children.forEach { it.join() }
        }
        manager
    }

    @Test fun findsDownloadsAndHandsOverToTheSystem() {
        val m = run(steps = arrayOf({ it.check(false) }))
        assertEquals(UpdateStatus.Available("1.2.0", 31, "Nowe", reinstall = false), m.status.value)
        val done = run(steps = arrayOf({ it.check(false) }, { it.install() }))
        assertEquals(UpdateStatus.Installing, done.status.value)
        assertEquals(listOf("RetroFilm-10200001.apk"), installer.installed)
    }

    @Test fun differentSigningKeyAsksForReinstall() {
        val m = run(official = false, { it.check(false) })
        assertTrue((m.status.value as UpdateStatus.Available).reinstall)
    }

    @Test fun noPermissionOpensTheSystemSettingAndCanBeRetried() {
        installer.allowed = false
        val m = run(
            steps = arrayOf(
                { it.check(false) },
                { it.install() },
                {
                    assertEquals(UpdateStatus.Failed(UpdateFailure.Permission), it.status.value)
                    assertEquals(1, installer.asked)
                    installer.allowed = true
                    it.retry(false)
                }
            )
        )
        assertEquals(UpdateStatus.Installing, m.status.value)
    }

    @Test fun offlineIsReportedOnlyWhenTheUserAsked() {
        source.json = null
        assertEquals(
            UpdateStatus.Failed(UpdateFailure.Network),
            run(steps = arrayOf({ it.check(false) })).status.value
        )
        assertEquals(UpdateStatus.Idle, run(steps = arrayOf({ it.check(false, quiet = true) })).status.value)
    }

    @Test fun damagedFileIsNeverInstalled() {
        source.result = DownloadFailure.CHECKSUM
        val m = run(steps = arrayOf({ it.check(false) }, { it.install() }))
        assertEquals(UpdateStatus.Failed(UpdateFailure.Checksum), m.status.value)
        assertTrue(installer.installed.isEmpty())
    }

    @Test fun closingTheSystemDialogReturnsToTheOffer() {
        val m = run(
            steps = arrayOf(
                { it.check(false) },
                { it.install() },
                { it.onInstallResult(PackageInstaller.STATUS_FAILURE_ABORTED) }
            )
        )
        assertTrue(m.status.value is UpdateStatus.Available)
    }

    @Test fun leftoverFilesOfOtherVersionsAreRemoved() {
        val old = File(dir, "RetroFilm-10112038.apk").apply { writeText("stary") }
        run(steps = arrayOf({ it.check(false) }, { it.install() }))
        assertFalse(old.exists())
    }

    private companion object {
        const val RELEASE = """{"tag_name":"v1.2.0","draft":false,"prerelease":false,
            "body":"Nowe\nversionCode=10200001","assets":[{"name":"app-release.apk","size":31164457,
            "digest":"sha256:ab12","browser_download_url":"https://github.com/a.apk"}]}"""
    }
}
