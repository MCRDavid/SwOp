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
            // Shizuku can stop between any two of these calls (it does on the test
            // phone when wireless debugging drops), and the later ones then throw.
            // Callers include the tile and the main screen, so never let that escape.
            return try {
                when {
                    !Shizuku.pingBinder() -> NOT_RUNNING
                    Shizuku.isPreV11() -> TOO_OLD
                    Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> NO_PERMISSION
                    else -> READY
                }
            } catch (e: Throwable) {
                NOT_RUNNING
            }
        }
    }
}
