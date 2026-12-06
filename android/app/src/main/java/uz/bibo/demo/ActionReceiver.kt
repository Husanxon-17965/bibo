package uz.bibo.demo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

/** Handles the notification buttons, so the passenger never has to open the app. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val busId = intent.getStringExtra(EXTRA_BUS) ?: ""
        val at = intent.getLongExtra(EXTRA_AT, 0L)
        when (intent.action) {
            // A stale button (already paid or declined) just clears the notification.
            CONFIRM -> if (!Payments.confirm(context, busId, at, 0)) Notifications.cancelRide(context, busId)
            PAY_FOR_2 -> if (!Payments.confirm(context, busId, at, 1)) Notifications.cancelRide(context, busId)
            NOT_MY_BUS -> Payments.decline(context, busId, at, cancelNotification = true)
            DISMISSED -> Payments.decline(context, busId, at, cancelNotification = false)
            DISPUTE -> intent.getStringExtra(EXTRA_RIDE)?.let { Payments.dispute(context, it) }
            PAUSE -> BiboControl.stop(context)
            ADD_COMPANION -> intent.getStringExtra(EXTRA_RIDE)?.let { Payments.addCompanion(context, it) }
            RESUME -> BiboService.current?.resumeListening(manual = true)
            AUTO_RESUME -> BiboService.current?.resumeListening(manual = false)
            ACTIVITY -> {
                // Ignore the walk to a seat right after boarding.
                val onBoardFor = SystemClock.elapsedRealtime() - AppState.onBoardSince
                if (AppState.onBoardBus != null && onBoardFor >= DetectionConfig.MIN_ON_BOARD_MS && OnBoardTriggers.gotOff(intent)) {
                    BiboService.current?.resumeListening(manual = false)
                }
            }
        }
    }

    companion object {
        const val CONFIRM = "uz.bibo.demo.CONFIRM"
        const val PAY_FOR_2 = "uz.bibo.demo.PAY_FOR_2"
        const val NOT_MY_BUS = "uz.bibo.demo.NOT_MY_BUS"
        const val DISMISSED = "uz.bibo.demo.DISMISSED"
        const val DISPUTE = "uz.bibo.demo.DISPUTE"
        const val PAUSE = "uz.bibo.demo.PAUSE"
        const val RESUME = "uz.bibo.demo.RESUME"
        const val ADD_COMPANION = "uz.bibo.demo.ADD_COMPANION"
        const val AUTO_RESUME = "uz.bibo.demo.AUTO_RESUME"
        const val ACTIVITY = "uz.bibo.demo.ACTIVITY"
        const val EXTRA_BUS = "bus"
        const val EXTRA_AT = "at"
        const val EXTRA_RIDE = "ride"
    }
}
