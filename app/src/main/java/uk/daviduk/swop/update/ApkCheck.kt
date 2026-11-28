package uk.daviduk.swop.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.io.File
import java.security.MessageDigest

/**
 * Checks a downloaded APK before installing it, so the user gets a clear message
 * instead of Android's bare "App not installed": same package, same signing key,
 * and not an older version (Android refuses downgrades).
 */
object ApkCheck {

    sealed class Result {
        object Ok : Result()
        data class Problem(val message: String) : Result()
    }

    fun check(context: Context, apk: File): Result {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val candidate = archiveInfo(pm, apk, flags)
            ?: return Result.Problem("The download is not a valid APK.")
        if (candidate.packageName != context.packageName) {
            return Result.Problem("The download is a different app (${candidate.packageName}).")
        }
        val installed = installedInfo(pm, context.packageName, flags)
        if (candidate.longVersionCodeCompat() < installed.longVersionCodeCompat()) {
            return Result.Problem(
                "The download is an older version (${candidate.versionName}, code ${candidate.longVersionCodeCompat()}) " +
                    "than this one (code ${installed.longVersionCodeCompat()}), and Android does not allow downgrades.",
            )
        }
        val mine = signers(installed)
        val theirs = signers(candidate)
        if (mine.isEmpty() || theirs.isEmpty() || mine != theirs) {
            return Result.Problem(
                "The download is signed with a different key, so Android would refuse it. " +
                    "Test builds and stable releases use different keys: uninstall SwOp first to switch.",
            )
        }
        return Result.Ok
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(pm: PackageManager, apk: File, flags: Int): PackageInfo? =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageArchiveInfo(apk.path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageArchiveInfo(apk.path, flags)
        }

    @Suppress("DEPRECATION")
    private fun installedInfo(pm: PackageManager, pkg: String, flags: Int): PackageInfo =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            pm.getPackageInfo(pkg, flags)
        }

    @Suppress("DEPRECATION")
    private fun PackageInfo.longVersionCodeCompat(): Long = longVersionCode

    /** SHA-256 of the current signing certificates. */
    private fun signers(info: PackageInfo): Set<String> {
        val signing = info.signingInfo ?: return emptySet()
        val certs: Array<Signature> = if (signing.hasMultipleSigners()) {
            signing.apkContentsSigners
        } else {
            // Oldest first; the last entry is the key the APK is signed with now.
            signing.signingCertificateHistory?.takeLast(1)?.toTypedArray() ?: emptyArray()
        }
        return certs.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
