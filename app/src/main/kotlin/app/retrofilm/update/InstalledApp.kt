package app.retrofilm.update

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.security.MessageDigest

/** Zainstalowana kopia aplikacji: wersja i czy jest podpisana kluczem oficjalnych wydań. */
data class InstalledApp(val versionName: String, val versionCode: Long, val officialKey: Boolean) {
    /** Zainstalowane wydanie testowe (np. `1.2.0-test.1`). */
    val isTesting: Boolean get() = '-' in versionName

    companion object {
        /** SHA-256 certyfikatu wydań z CI; kopie z innym kluczem (np. debug) trzeba raz przeinstalować. */
        private const val RELEASE_CERT = "f3b98db5de203244a4a380f2a37e98e17bfce6db9c14a4db806af7576e78bd02"

        fun of(context: Context): InstalledApp {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val official = signatures(context).any { sha256(it.toByteArray()) == RELEASE_CERT }
            return InstalledApp(info.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(info), official)
        }

        private fun signatures(context: Context): List<Signature> {
            val pm = context.packageManager
            val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                    .signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION") // jedyna droga przed API 28
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            return found.orEmpty().filterNotNull()
        }

        private fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
