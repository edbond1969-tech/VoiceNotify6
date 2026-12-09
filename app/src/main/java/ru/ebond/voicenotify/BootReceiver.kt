package ru.ebond.voicenotify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            TrialManager.initTrial(context)
            if (VoiceNotifyState.isMasterEnabled(context) &&
                VoiceNotifyState.isNotificationAccessGranted(context)
            ) {
                VoiceNotifyState.startKeepAliveSafe(context)
            }
            VoiceNotifyState.syncTileAndWidget(context)
        }
    }
}