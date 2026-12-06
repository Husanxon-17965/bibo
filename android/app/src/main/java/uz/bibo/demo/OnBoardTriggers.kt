package uz.bibo.demo

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

/**
 * While on board (mic off), watches for the passenger getting off:
 * walking, or leaving a vehicle (Google activity recognition), plus a fallback timer.
 */
object OnBoardTriggers {

    fun activityAllowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    private fun alarmIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 2001,
        Intent(ctx, ActionReceiver::class.java).setAction(ActionReceiver.AUTO_RESUME),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    // Mutable: Google Play services adds the transition result to this intent.
    private fun activityIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 2002,
        Intent(ctx, ActionReceiver::class.java).setAction(ActionReceiver.ACTIVITY),
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @SuppressLint("MissingPermission")
    fun start(ctx: Context, fallbackMinutes: Int) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + fallbackMinutes * 60_000L,
            alarmIntent(ctx),
        )
        if (!activityAllowed(ctx)) return
        try {
            val request = ActivityTransitionRequest(
                listOf(
                    ActivityTransition.Builder()
                        .setActivityType(DetectedActivity.WALKING)
                        .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_ENTER)
                        .build(),
                    ActivityTransition.Builder()
                        .setActivityType(DetectedActivity.IN_VEHICLE)
                        .setActivityTransition(ActivityTransition.ACTIVITY_TRANSITION_EXIT)
                        .build(),
                )
            )
            ActivityRecognition.getClient(ctx).requestActivityTransitionUpdates(request, activityIntent(ctx))
        } catch (e: Exception) {
            // No Play services or no permission: the timer and the "I got off" button still work.
        }
    }

    @SuppressLint("MissingPermission")
    fun stop(ctx: Context) {
        ctx.getSystemService(AlarmManager::class.java).cancel(alarmIntent(ctx))
        try {
            ActivityRecognition.getClient(ctx).removeActivityTransitionUpdates(activityIntent(ctx))
        } catch (e: Exception) {
            // nothing registered
        }
    }

    /** True if this activity broadcast means the passenger got off. */
    fun gotOff(intent: Intent): Boolean {
        if (!ActivityTransitionResult.hasResult(intent)) return false
        val result = ActivityTransitionResult.extractResult(intent) ?: return false
        return result.transitionEvents.any {
            (it.activityType == DetectedActivity.WALKING && it.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) ||
                (it.activityType == DetectedActivity.IN_VEHICLE && it.transitionType == ActivityTransition.ACTIVITY_TRANSITION_EXIT)
        }
    }
}
