package uk.daviduk.swop.core

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

enum class ShizukuState {
    NOT_RUNNING,
    TOO_OLD,
    NO_PERMISSION,
    READY;

    companion object {
        fun current(): ShizukuState {
            val running = try {
                Shizuku.pingBinder()
            } catch (e: Throwable) {
                false
            }
            return when {
                !running -> NOT_RUNNING
                Shizuku.isPreV11() -> TOO_OLD
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> NO_PERMISSION
                else -> READY
            }
        }
    }
}
