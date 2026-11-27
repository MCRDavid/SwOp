package uk.daviduk.swop.tile

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import uk.daviduk.swop.MainActivity
import uk.daviduk.swop.R
import uk.daviduk.swop.core.AppLog as Log

/**
 * Second Quick Settings tile, "Choose network": a tap opens Android's Choose network
 * list for the chosen SIM (see core/NetworkPicker), or Mobile networks if that is not
 * possible.
 *
 * It exists because One UI uses a long press on any tile to edit the panel, so the
 * hop tile's long press (QS_TILE_PREFERENCES) never reaches SwOp on Samsung phones.
 * The tap opens MainActivity with [MainActivity.ACTION_CHOOSE_NETWORK], which starts
 * the picker and closes again without showing SwOp. On a secure lock screen it asks
 * for unlock first.
 */
class PickerTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.state = Tile.STATE_INACTIVE
        tile.label = getString(R.string.picker_tile_label)
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = getString(R.string.picker_tile_subtitle)
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (isSecure && isLocked) unlockAndRun { open() } else open()
    }

    private fun open() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.ACTION_CHOOSE_NETWORK)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(
                    PendingIntent.getActivity(this, REQUEST_PICKER, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                )
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not open the network picker", e)
            Toast.makeText(this, R.string.tile_toast_open_failed, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val TAG = "SwOpPickerTile"
        const val REQUEST_PICKER = 1
    }
}
