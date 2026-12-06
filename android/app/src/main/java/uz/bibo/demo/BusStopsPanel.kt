package uz.bibo.demo

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/** Settings: when to listen (near bus stops by GPS, or always), the bus stops, and a demo location. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusStopsPanel(store: Store) {
    val ctx = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }

    fun chooseStops() {
        store.stopMode = true
        // Restart from the screen so the service may use location.
        if (AppState.running) BiboControl.start(ctx)
        message = null
        AppState.changed()
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (Stops.locationGranted(ctx)) chooseStops() else message = "BIBO needs your location to know when you're at a bus stop."
    }

    Panel {
        SectionTitle("When to listen")
        ModeRow(
            "Only near bus stops",
            "The mic turns on within about ${Stops.ENTER_M.toInt()} m of a bus stop and off when you leave. Your location stays on this phone.",
            store.stopMode,
        ) {
            if (Stops.locationGranted(ctx)) chooseStops()
            else launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
        ModeRow("Always", "The mic is on the whole time BIBO is on.", !store.stopMode) {
            store.stopMode = false
            BiboService.current?.onSettingsChanged()
            AppState.changed()
        }

        if (store.stopMode) {
            val status = when {
                !AppState.running -> "Turn on BIBO to use this."
                !AppState.demoLocation && !Stops.locationGranted(ctx) -> "Location is off, so the mic stays on."
                !AppState.locationKnown -> "Finding your location. The mic stays on until then."
                AppState.nearStop != null -> "At ${AppState.nearStop} stop. Mic on."
                else -> "No bus stop nearby. Mic off."
            }
            Text(status + if (AppState.demoLocation) " (demo location)" else "", fontWeight = FontWeight.Medium)
            AppState.nearestText?.let { Text("Nearest stop: $it", color = muted(), fontSize = 13.sp) }

            Text("Demo location", fontWeight = FontWeight.Medium)
            Text("GPS can't tell a few metres apart indoors. For a demo, pretend to be at the stop or away from it.", color = muted(), fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("real" to "Real GPS", "stop" to "At the stop", "away" to "2 km away").forEach { (value, label) ->
                    FilterChip(
                        selected = store.demoLocation == value,
                        onClick = {
                            store.demoLocation = value
                            BiboService.current?.onSettingsChanged()
                            AppState.changed()
                        },
                        label = { Text(label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            SectionTitle("Bus stops")
            Text("Scan the QR code on a bus stop page to add it, or add the place you're standing.", color = muted(), fontSize = 13.sp)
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
            Text("Built in: ${Stops.builtIn.joinToString { it.name }} (approximate positions).", color = muted(), fontSize = 13.sp)
        }
        message?.let { Text(it, color = muted()) }
    }
}

@Composable
private fun ModeRow(title: String, text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(text, color = muted(), fontSize = 13.sp)
        }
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
                BiboService.current?.onSettingsChanged()
                AppState.changed()
                onMessage("Saved \"$name\" where you are now.")
            }
        }
        .addOnFailureListener { onMessage("Couldn't get your location: ${it.message}") }
}
