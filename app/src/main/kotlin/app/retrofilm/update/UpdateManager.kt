package app.retrofilm.update

import android.content.pm.PackageInstaller
import app.retrofilm.core.engine.pack.DownloadFailure
import app.retrofilm.core.engine.pack.DownloadResult
import app.retrofilm.core.engine.pack.PackDownloader
import app.retrofilm.feature.settings.UpdateFailure
import app.retrofilm.feature.settings.UpdateStatus
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException

/**
 * Aktualizacja z poziomu aplikacji: sprawdzenie wydań, pobranie z kontrolą SHA-256 i oddanie pliku systemowi. Jedna
 * operacja naraz; nic nie instaluje się bez dotknięcia i potwierdzenia w oknie Androida.
 */
class UpdateManager(
    val installed: InstalledApp,
    private val source: UpdateSource,
    private val installer: ApkInstaller,
    private val dir: File,
    private val scope: CoroutineScope
) {
    private val state = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    val status: StateFlow<UpdateStatus> = state.asStateFlow()

    private var found: AppRelease? = null
    private var job: Job? = null

    @Volatile
    private var cancelled = false

    /** [quiet] = sprawdzenie w tle: brak sieci nie zostawia komunikatu o błędzie. */
    fun check(testing: Boolean, quiet: Boolean = false) = start {
        val unreachable = if (quiet) UpdateStatus.Idle else UpdateStatus.Failed(UpdateFailure.Network)
        found = null
        state.value = UpdateStatus.Checking
        state.value = try {
            val releases = ReleaseFeed.parse(withContext(Dispatchers.IO) { source.releases(testing) })
            found = ReleaseFeed.newest(releases, installed.versionCode, testing)
            if (found == null) withContext(Dispatchers.IO) { dir.deleteRecursively() }
            found?.let(::available) ?: UpdateStatus.UpToDate
        } catch (_: IOException) {
            unreachable
        } catch (_: JSONException) {
            unreachable
        }
    }

    fun install() {
        val release = found ?: return
        if (!installer.allowed()) {
            state.value = UpdateStatus.Failed(UpdateFailure.Permission)
            installer.askPermission()
            return
        }
        start {
            cancelled = false
            state.value = UpdateStatus.Downloading(release.versionName, 0)
            withContext(Dispatchers.IO) { downloadAndInstall(release) }?.let { state.value = it }
        }
    }

    /** Ponawia to, co się nie udało: instalację znalezionej wersji albo samo sprawdzenie. */
    fun retry(testing: Boolean) = if (found != null) install() else check(testing)

    fun cancel() {
        cancelled = true
    }

    /** Zmiana kanału wydań: znaleziona wcześniej wersja mogła pochodzić z drugiego. */
    fun reset() {
        if (job?.isActive == true) return
        found = null
        state.value = UpdateStatus.Idle
    }

    /** Wynik okna instalacji; po udanej instalacji system sam zamyka starą wersję. */
    fun onInstallResult(status: Int) {
        state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> UpdateStatus.UpToDate
            PackageInstaller.STATUS_FAILURE_ABORTED -> found?.let(::available) ?: UpdateStatus.Idle
            PackageInstaller.STATUS_FAILURE_STORAGE -> UpdateStatus.Failed(UpdateFailure.Storage)
            else -> UpdateStatus.Failed(UpdateFailure.Install)
        }
    }

    private fun start(block: suspend CoroutineScope.() -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch(block = block)
    }

    private fun available(r: AppRelease) = UpdateStatus.Available(
        r.versionName,
        (r.bytes / BYTES_PER_MB).roundToInt(),
        r.notes,
        reinstall = !installed.officialKey
    )

    /** Nowy stan albo `null`, gdy plik przejął system (dalszy stan ustawia [onInstallResult]). */
    private fun downloadAndInstall(release: AppRelease): UpdateStatus? {
        val apk = File(dir, "RetroFilm-${release.versionCode}.apk")
        // pliki innych wersji nie są już potrzebne; .part tej samej wersji zostaje do wznowienia
        dir.listFiles().orEmpty().filterNot { it.name.startsWith(apk.name) }.forEach { it.delete() }
        if (apk.length() == release.bytes && PackDownloader.sha256(apk) == release.sha256) return handOver(apk)
        val result = source.download(release, apk, { cancelled }) {
            state.value = UpdateStatus.Downloading(release.versionName, (it * PERCENT).toInt())
        }
        return when {
            result is DownloadResult.Ok -> handOver(result.file)
            cancelled -> available(release)
            else -> UpdateStatus.Failed((result as DownloadResult.Failed).reason.toFailure())
        }
    }

    private fun handOver(apk: File): UpdateStatus? = try {
        state.value = UpdateStatus.Installing
        installer.install(apk)
        null
    } catch (_: IOException) {
        UpdateStatus.Failed(UpdateFailure.Install)
    } catch (_: SecurityException) {
        UpdateStatus.Failed(UpdateFailure.Install)
    }

    private companion object {
        const val BYTES_PER_MB = 1_000_000f
        const val PERCENT = 100
    }
}

private fun DownloadFailure.toFailure() = when (this) {
    DownloadFailure.NETWORK -> UpdateFailure.Network
    DownloadFailure.CHECKSUM -> UpdateFailure.Checksum
    DownloadFailure.STORAGE -> UpdateFailure.Storage
}
