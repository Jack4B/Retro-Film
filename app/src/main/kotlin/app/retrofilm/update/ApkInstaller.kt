package app.retrofilm.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import app.retrofilm.engine.AppGraph
import java.io.File
import java.io.IOException

/** Instalacja pobranego pliku (w testach podstawiana). */
interface ApkInstaller {
    /** Czy użytkownik pozwolił tej aplikacji instalować pakiety. */
    fun allowed(): Boolean

    /** Otwiera systemowe ustawienie zgody. */
    fun askPermission()

    /** Przekazuje [apk] systemowi, który pokazuje swoje okno potwierdzenia; wynik trafia do [UpdateManager]. */
    @Throws(IOException::class)
    fun install(apk: File)
}

/** Systemowy [PackageInstaller]: zgodność podpisu i numeru wersji sprawdza Android, nie aplikacja. */
class SystemApkInstaller(private val context: Context) : ApkInstaller {
    override fun allowed(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun askPermission() {
        val uri = Uri.fromParts("package", context.packageName, null)
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(apk.length())
        val id = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(id).use { session ->
                write(session, apk)
                session.commit(resultIntent(id).intentSender)
                committed = true
            }
        } finally {
            if (!committed) runCatching { installer.abandonSession(id) }
        }
    }

    private fun write(session: PackageInstaller.Session, apk: File) =
        session.openWrite(APK_NAME, 0, apk.length()).use { out ->
            apk.inputStream().use { it.copyTo(out) }
            session.fsync(out)
        }

    /** Jawny odbiorca w tej aplikacji; mutowalny, bo system dopisuje do niego wynik. */
    private fun resultIntent(id: Int): PendingIntent {
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val intent = Intent(context, InstallResultReceiver::class.java)
        return PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
    }

    private companion object {
        const val APK_NAME = "retrofilm.apk"
    }
}

/** Odpowiedź systemu na instalację: prośba o potwierdzenie otwiera okno systemowe, reszta trafia do stanu. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            AppGraph.get(context).updates.onInstallResult(status)
        }
    }
}
