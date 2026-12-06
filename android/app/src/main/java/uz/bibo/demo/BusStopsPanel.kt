package uz.bibo.demo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/** Settings: "Listen only near bus stops", plus adding a stop where you stand (for the demo venue). */
@Composable
fun BusStopsPanel(store: Store) {
    val ctx = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }

    fun enable() {
        store.smartStops = true
        // Restart from the screen so the service may use location too.
        if (AppState.running) BiboControl.start(ctx)
        message = null
        AppState.changed()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Stops.locationGranted(ctx)) enable() else message = "BIBO needs your location to know when you're at a bus stop."
    }

    Panel {
        SectionTitle("GPS bus stops")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Also use my location", fontWeight = FontWeight.Medium)
                Text(
                    "Also turns the mic on near known bus stops, even without a stop signal. Your location stays on this phone.",
                    color = muted(), fontSize = 13.sp,
                )
            }
            Switch(
                checked = store.smartStops,
                onCheckedChange = { on ->
                    if (on) {
                        if (Stops.locationGranted(ctx)) enable()
                        else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    } else {
                        store.smartStops = false
                        BiboService.current?.onSettingsChanged()
                        AppState.changed()
                    }
                },
            )
        }

        if (store.smartStops) {
            val status = when {
                !AppState.running -> "Turn on BIBO to use this."
                !AppState.locationKnown -> "Finding your location. The mic stays on until then."
                AppState.nearStop != null -> "At ${AppState.nearStop} stop. Mic on."
                AppState.onBoardBus != null -> "On board. Mic off."
                else -> "No bus stop nearby. Mic off."
            }
            Text(status, fontWeight = FontWeight.Medium)
            AppState.nearestText?.let { Text("Nearest stop: $it", color = muted(), fontSize = 13.sp) }
            SecondaryButton("Add a bus stop here", { addStopHere(ctx, store) { message = it } })
            store.customStops().forEach { stop ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stop.name, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        store.saveCustomStops(store.customStops().filter { it != stop })
                        BiboService.current?.onSettingsChanged()
                        AppState.changed()
                    }) { Text("Remove", color = brandText()) }
                }
            }
            Text(
                "Built in: ${Stops.builtIn.joinToString { it.name }} (approximate positions).",
                color = muted(), fontSize = 13.sp,
            )
        }
        message?.let { Text(it, color = muted()) }
    }
}

@SuppressLint("MissingPermission")
private fun addStopHere(ctx: Context, store: Store, onMessage: (String) -> Unit) {
    if (!Stops.locationGranted(ctx)) {
        onMessage("Location permission is off.")
        return
    }
    onMessage("Finding your location...")
    LocationServices.getFusedLocationProviderClient(ctx)
        .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
        .addOnSuccessListener { loc ->
            if (loc == null) {
                onMessage("Couldn't get your location. Try near a window.")
            } else {
                val name = "My stop ${store.customStops().size + 1}"
                store.saveCustomStops(store.customStops() + Stop(name, loc.latitude, loc.longitude))
                BiboService.current?.onLocation(loc)
                AppState.changed()
                onMessage("Saved \"$name\" where you are now.")
            }
        }
        .addOnFailureListener { onMessage("Couldn't get your location: ${it.message}") }
}
