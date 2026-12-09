package ru.ebond.voicenotify

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class VoiceNotifyTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        if (!VoiceNotifyState.isNotificationAccessGranted(this)) {
            updateTileState()
            return
        }
        VoiceNotifyState.toggleMasterEnabled(this)
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val hasAccess = VoiceNotifyState.isNotificationAccessGranted(this)
        val enabled = VoiceNotifyState.isMasterEnabled(this)

        tile.state = when {
            !hasAccess -> Tile.STATE_UNAVAILABLE
            enabled -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                !hasAccess -> "Нет доступа"
                enabled -> "Активна"
                else -> "На паузе"
            }
        }
        tile.updateTile()
    }
}