package uz.bibo.demo

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.UUID

/** What happens when a bus is detected, confirmed, declined or disputed. Main thread only. */
object Payments {
    private val main = Handler(Looper.getMainLooper())

    fun onBusDetected(context: Context, bus: Bus) {
        val ctx = context.applicationContext
        val store = Store(ctx)
        val now = System.currentTimeMillis()
        val quote = Fares.quote(store.rides(), store.balance, store.companions, store.dayPassDate, now)
        if (!quote.allowed) {
            BusGate.block(bus.id)
            Notifications.showTooLow(ctx, bus)
            return
        }
        store.setPending(bus.id, now)
        AppState.changed()
        if (store.autoPay) {
            confirm(ctx, bus.id, now, 0)
            return
        }
        Notifications.showAsk(ctx, bus, quote, store.companions, now)
        val sec = store.autoConfirmSec
        if (sec > 0) main.postDelayed({ confirm(ctx, bus.id, now, 0) }, sec * 1000L)
    }

    /** Charges the pending ride. Safe to call twice: only the first call for a detection charges. */
    fun confirm(context: Context, busId: String, detectedAt: Long, extraCompanions: Int): Boolean {
        val ctx = context.applicationContext
        val store = Store(ctx)
        if (detectedAt == 0L || store.pendingAt(busId) != detectedAt) return false
        store.clearPending(busId)
        BusGate.block(busId)
        val bus = Buses.byId(busId) ?: return false
        val companions = store.companions + extraCompanions
        val rides = store.rides()
        val q = Fares.quote(rides, store.balance, companions, store.dayPassDate, detectedAt)
        if (!q.allowed) {
            Notifications.showTooLow(ctx, bus)
            AppState.changed()
            return true
        }
        val ride = Ride(
            id = UUID.randomUUID().toString(),
            busId = bus.id,
            route = bus.route,
            time = detectedAt,
            fare = q.fare,
            companions = companions,
            total = q.total,
            tier = q.tier,
            dayPass = q.dayPass,
            covered = q.covered,
            refunded = false,
        )
        val updated = rides + ride
        store.saveRides(updated)
        store.balance = store.balance - q.total
        store.companions = 0
        AppState.changed()
        val hint = Fares.nextHint(updated, store.dayPassDate, System.currentTimeMillis())
        Notifications.showPaid(ctx, bus, ride, hint, withDispute = store.autoPay)
        BiboService.current?.goOnBoard(bus.id)
        return true
    }

    /** Not my bus, or the notification was swiped away. */
    fun decline(context: Context, busId: String, detectedAt: Long, cancelNotification: Boolean) {
        val ctx = context.applicationContext
        val store = Store(ctx)
        if (store.pendingAt(busId) == detectedAt) store.clearPending(busId)
        BusGate.block(busId)
        if (cancelNotification) Notifications.cancelRide(ctx, busId)
        BiboService.current?.applyMicState()
        AppState.changed()
    }

    /** Dispute refunds immediately in the demo. */
    fun dispute(context: Context, rideId: String) {
        val store = Store(context)
        val rides = store.rides()
        val ride = rides.firstOrNull { it.id == rideId && !it.refunded } ?: return
        store.saveRides(rides.map { if (it.id == rideId) it.copy(refunded = true) else it })
        store.balance = store.balance + ride.total
        Notifications.cancelRide(context, ride.busId)
        // Disputing the ride we are on means we are not on that bus: listen again.
        if (AppState.onBoardBus == ride.busId) BiboService.current?.resumeListening(manual = true)
        AppState.changed()
    }
}

object BiboControl {
    /** Must be called while the activity is on screen (microphone foreground service rule). */
    fun start(context: Context) {
        Store(context).biboOn = true
        AppState.error = null
        ContextCompat.startForegroundService(context, Intent(context, BiboService::class.java))
        AppState.changed()
    }

    fun stop(context: Context) {
        Store(context).biboOn = false
        context.stopService(Intent(context, BiboService::class.java))
        AppState.changed()
    }
}
