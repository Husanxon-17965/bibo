package uz.bibo.demo

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifications {
    const val CH_PAY = "bus_payments"
    const val CH_STATUS = "bibo_status"
    const val ID_SERVICE = 1

    /** Tints the icon and, on most phones, the action buttons. */
    private val BRAND_COLOR = 0xFF7000FF.toInt()

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PAY, "Bus payments", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Asks you to pay when you board a bus"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_STATUS, "BIBO status", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows that BIBO is listening for buses"
            }
        )
    }

    /** True when bus payment notifications can actually appear. */
    fun canShowPayments(ctx: Context): Boolean {
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
        val ch = ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(CH_PAY)
        return ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun rideNotificationId(busId: String) = 1000 + (busId.toIntOrNull() ?: 0)

    /** Opens the app; with a bus id it opens on the confirm screen for that bus. */
    private fun openApp(ctx: Context, confirmBusId: String? = null): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_CONFIRM_BUS, confirmBusId)
        val requestCode = if (confirmBusId == null) 0 else rideNotificationId(confirmBusId)
        return PendingIntent.getActivity(ctx, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun action(ctx: Context, action: String, busId: String, detectedAt: Long = 0L, rideId: String? = null): PendingIntent {
        val intent = Intent(ctx, ActionReceiver::class.java)
            .setAction(action)
            .putExtra(ActionReceiver.EXTRA_BUS, busId)
            .putExtra(ActionReceiver.EXTRA_AT, detectedAt)
            .putExtra(ActionReceiver.EXTRA_RIDE, rideId)
        return PendingIntent.getBroadcast(
            ctx, rideNotificationId(busId), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    const val ID_MIC_BLOCKED = 2

    fun service(ctx: Context, onBoardBus: String? = null): Notification {
        val b = NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_bus)
            .setColor(BRAND_COLOR)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (onBoardBus == null) {
            b.setContentTitle("BIBO is on · Listening for buses")
                .setContentText("Listens for the bus signal only. Never records audio.")
        } else {
            b.setContentTitle("On board Bus #$onBoardBus · Mic off")
                .setContentText("Paid. The mic turns back on when you get off.")
                .addAction(0, "I got off", action(ctx, ActionReceiver.RESUME, ""))
        }
        b.addAction(0, "Pause", action(ctx, ActionReceiver.PAUSE, ""))
        return b.build()
    }

    /** Android is giving us silence (app in background without mic access). Opening the app fixes it. */
    fun showMicBlocked(ctx: Context) {
        val n = NotificationCompat.Builder(ctx, CH_PAY)
            .setSmallIcon(R.drawable.ic_bus)
            .setColor(BRAND_COLOR)
            .setContentTitle("BIBO can't hear the bus")
            .setContentText("Open BIBO to turn listening back on.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        notify(ctx, ID_MIC_BLOCKED, n)
    }

    fun showAsk(ctx: Context, bus: Bus, q: Quote, companions: Int, detectedAt: Long) {
        val text = "${bus.route}. Pay for this ride?"
        val extra = buildList {
            when {
                q.dayPass -> add("Day pass")
                q.tier == 1 -> add("Transfer discount applied")
                q.tier >= 2 -> add("Free transfer")
            }
            if (companions > 0) add("Companion ×$companions")
            if (q.covered) add("Uzum covers this fare, repaid at your next top-up")
        }
        val big = if (extra.isEmpty()) text else text + "\n" + extra.joinToString(" · ")
        val b = NotificationCompat.Builder(ctx, CH_PAY)
            .setSmallIcon(R.drawable.ic_bus)
            .setColor(BRAND_COLOR)
            .setContentTitle("Bus #${bus.id} · ${uzs(q.total)}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx, bus.id))
            .setDeleteIntent(action(ctx, ActionReceiver.DISMISSED, bus.id, detectedAt))
            .addAction(0, "Confirm", action(ctx, ActionReceiver.CONFIRM, bus.id, detectedAt))
        b.addAction(0, "Not my bus", action(ctx, ActionReceiver.NOT_MY_BUS, bus.id, detectedAt))
        notify(ctx, rideNotificationId(bus.id), b.build())
    }

    fun showPaid(ctx: Context, bus: Bus, ride: Ride, hint: String?, withDispute: Boolean) {
        val text = hint ?: "Ride saved in BIBO"
        val lines = buildList {
            add(text)
            if (ride.covered) add("Uzum covered this fare, repaid at your next top-up")
            val labels = ride.labels().filter { it != "Uzum covered" }
            if (labels.isNotEmpty()) add(labels.joinToString(" · "))
        }
        val b = NotificationCompat.Builder(ctx, CH_PAY)
            .setSmallIcon(R.drawable.ic_bus)
            .setColor(BRAND_COLOR)
            .setContentTitle("Paid ${uzs(ride.total)} · Bus #${bus.id}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
        if (withDispute) b.addAction(0, "Dispute", action(ctx, ActionReceiver.DISPUTE, bus.id, rideId = ride.id))
        notify(ctx, rideNotificationId(bus.id), b.build())
    }

    fun showTooLow(ctx: Context, bus: Bus) {
        val n = NotificationCompat.Builder(ctx, CH_PAY)
            .setSmallIcon(R.drawable.ic_bus)
            .setColor(BRAND_COLOR)
            .setContentTitle("Bus #${bus.id} · Not paid")
            .setContentText("Balance too low, please tap the validator")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .build()
        notify(ctx, rideNotificationId(bus.id), n)
    }

    fun cancelRide(ctx: Context, busId: String) {
        NotificationManagerCompat.from(ctx).cancel(rideNotificationId(busId))
    }

    @SuppressLint("MissingPermission")
    private fun notify(ctx: Context, id: Int, n: Notification) {
        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (e: SecurityException) {
            AppState.error = "Notifications are off for BIBO"
        }
    }
}
