package uz.bibo.demo

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import androidx.core.content.ContextCompat

data class Stop(val name: String, val lat: Double, val lng: Double)

/** Bus stops for "listen only near bus stops". Location never leaves the phone. */
object Stops {
    /** The bus stop signal (docs/stop.html). Detected like a bus, but never charged. */
    val TONE = Bus("stop", "Bus stop signal", 17_500.0)

    /** Share of hits that counts as hearing the stop signal (noise alone is about 7%). */
    const val HEARD_RATIO = 0.5

    /** We have left the stop once its signal has been quiet this long. */
    const val LEAVE_MS = 20_000L

    /** Inside this distance the mic turns on. */
    const val ENTER_M = 200f

    /** Beyond this distance it turns off again (a gap so it doesn't flicker at the edge). */
    const val EXIT_M = 300f

    /** Approximate positions, for the demo. */
    val builtIn = listOf(
        Stop("Chilanzar", 41.2756, 69.2045),
        Stop("Novza", 41.2922, 69.2242),
        Stop("Chorsu", 41.3266, 69.2350),
    )

    fun all(store: Store): List<Stop> = builtIn + store.customStops()

    /** Nearest stop and its distance in metres. */
    fun nearest(store: Store, lat: Double, lng: Double): Pair<Stop, Float>? = all(store)
        .map { stop ->
            val d = FloatArray(1)
            Location.distanceBetween(lat, lng, stop.lat, stop.lng, d)
            stop to d[0]
        }
        .minByOrNull { it.second }

    fun locationGranted(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
