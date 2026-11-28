package uk.daviduk.swop.update

import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.IBinder
import android.os.Process
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.io.File

/**
 * Installs an APK as the shell user through Shizuku, the same way `adb install` does,
 * so SwOp needs no REQUEST_INSTALL_PACKAGES permission.
 *
 * How: wrap the "package" service binder in ShizukuBinderWrapper, get its
 * IPackageInstaller, and build Android's own PackageInstaller and PackageInstaller.Session
 * classes around wrapped binders using their hidden constructors. Every call then reaches
 * the system as the shell user. This is the approach of Shizuku's own sample app.
 *
 * Uncertain: the hidden constructors have changed before (Android 12 added an
 * attribution tag argument). Both known forms are tried. Not yet tested on One UI.
 * Hidden API access relies on HiddenApiBypass, set up in SwOpApp.
 */
object ShizukuInstaller {

    private const val SHELL_PACKAGE = "com.android.shell"
    /** PackageManager.INSTALL_REPLACE_EXISTING (hidden). pm install sets it; shell sessions do not get it automatically. */
    private const val INSTALL_REPLACE_EXISTING = 0x00000002

    /** Writes [apk] into a new install session and commits it. The result arrives at [statusReceiver]. */
    fun install(context: Context, apk: File, statusReceiver: IntentSender) {
        val iPackageInstaller = packageInstallerBinder()
        val userId = Process.myUid() / 100_000
        val installer = newPackageInstaller(iPackageInstaller, userId)

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(apk.length())
        try {
            val field = PackageInstaller.SessionParams::class.java.getDeclaredField("installFlags")
            field.isAccessible = true
            field.setInt(params, field.getInt(params) or INSTALL_REPLACE_EXISTING)
        } catch (e: Throwable) {
            // Carry on: some versions add the flag for every caller.
        }

        val sessionId = installer.createSession(params)
        val session = openSession(iPackageInstaller, sessionId)
        try {
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            session.commit(statusReceiver)
        } catch (e: Throwable) {
            try { session.abandon() } catch (_: Throwable) {}
            throw e
        } finally {
            session.close()
        }
    }

    /** IPackageInstaller whose binder calls run as shell. */
    private fun packageInstallerBinder(): Any {
        val pmBinder = SystemServiceHelper.getSystemService("package")
            ?: error("The \"package\" system service was not found")
        val ipm = asInterface("android.content.pm.IPackageManager\$Stub", ShizukuBinderWrapper(pmBinder))
        val rawInstaller = ipm.javaClass.getMethod("getPackageInstaller").invoke(ipm)!!
        val rawBinder = rawInstaller.javaClass.getMethod("asBinder").invoke(rawInstaller) as IBinder
        return asInterface("android.content.pm.IPackageInstaller\$Stub", ShizukuBinderWrapper(rawBinder))
    }

    private fun newPackageInstaller(iPackageInstaller: Any, userId: Int): PackageInstaller {
        val iface = Class.forName("android.content.pm.IPackageInstaller")
        val cls = PackageInstaller::class.java
        return if (Build.VERSION.SDK_INT >= 31) {
            // (IPackageInstaller installer, String installerPackageName, String installerAttributionTag, int userId)
            cls.getDeclaredConstructor(iface, String::class.java, String::class.java, Int::class.javaPrimitiveType)
                .apply { isAccessible = true }
                .newInstance(iPackageInstaller, SHELL_PACKAGE, null, userId)
        } else {
            // (IPackageInstaller installer, String installerPackageName, int userId)
            cls.getDeclaredConstructor(iface, String::class.java, Int::class.javaPrimitiveType)
                .apply { isAccessible = true }
                .newInstance(iPackageInstaller, SHELL_PACKAGE, userId)
        }
    }

    private fun openSession(iPackageInstaller: Any, sessionId: Int): PackageInstaller.Session {
        val rawSession = iPackageInstaller.javaClass.getMethod("openSession", Int::class.javaPrimitiveType)
            .invoke(iPackageInstaller, sessionId)!!
        val rawBinder = rawSession.javaClass.getMethod("asBinder").invoke(rawSession) as IBinder
        val wrapped = asInterface("android.content.pm.IPackageInstallerSession\$Stub", ShizukuBinderWrapper(rawBinder))
        val ctor = PackageInstaller.Session::class.java
            .getDeclaredConstructor(Class.forName("android.content.pm.IPackageInstallerSession"))
        ctor.isAccessible = true
        return ctor.newInstance(wrapped)
    }

    private fun asInterface(stubClass: String, binder: IBinder): Any =
        Class.forName(stubClass).getMethod("asInterface", IBinder::class.java).invoke(null, binder)!!
}
