package company.kunj.orangenotes.features.integration

import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile "Quick Note" — the Android stand-in for the iOS Control Center Quick Note control. */
class QuickNoteTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Quick Note"
            if (Build.VERSION.SDK_INT >= 30) stateDescription = ""
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        // Locked: open the lock-screen composer (features/capture) — it only allows writing a new Quick Note.
        if (isLocked) launch(company.kunj.orangenotes.features.capture.QuickNoteActivity.intent(this)) else launch()
    }

    private fun launch(intent: android.content.Intent = NoteLauncher.actionIntent(this, LaunchAction.QUICK_NOTE)) {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }
}
