package uz.bibo.demo

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

class MainActivity : ComponentActivity() {
    private var confirmBus by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifications.ensureChannels(this)
        confirmBus = intent?.getStringExtra(EXTRA_CONFIRM_BUS)
        handleAddStop(intent)
        setContent {
            BiboTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    BiboApp(confirmBus) { confirmBus = null }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        confirmBus = intent.getStringExtra(EXTRA_CONFIRM_BUS)
        handleAddStop(intent)
    }

    /** bibo://addstop?lat=..&lng=..&name=.. from the bus stop page's QR code. */
    private fun handleAddStop(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "bibo" || data.host != "addstop") return
        val lat = data.getQueryParameter("lat")?.toDoubleOrNull()
        val lng = data.getQueryParameter("lng")?.toDoubleOrNull()
        if (lat == null || lng == null || lat !in -90.0..90.0 || lng !in -180.0..180.0) {
            Toast.makeText(this, "This bus stop link is broken", Toast.LENGTH_LONG).show()
            return
        }
        val name = data.getQueryParameter("name")?.trim()?.take(40)?.takeIf { it.isNotEmpty() } ?: "Bus stop"
        val store = Store(this)
        store.saveCustomStops(store.customStops().filter { it.name != name } + Stop(name, lat, lng))
        BiboService.current?.onSettingsChanged()
        AppState.changed()
        Toast.makeText(this, "Bus stop \"$name\" added to BIBO", Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        // Permissions or data may have changed while we were away.
        AppState.changed()
    }

    companion object {
        const val EXTRA_CONFIRM_BUS = "confirm_bus"
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Rides("Rides", Icons.AutoMirrored.Filled.List),
    Fares("Fares", Icons.Filled.Info),
    Settings("Settings", Icons.Filled.Settings),
}

@Composable
fun BiboApp(confirmBus: String?, onConfirmDone: () -> Unit) {
    val store = rememberStore()
    if (!store.onboarded) {
        Onboarding(onDone = { AppState.changed() })
        return
    }
    if (confirmBus != null) {
        ConfirmScreen(confirmBus, onConfirmDone)
        return
    }

    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var openRide by rememberSaveable { mutableStateOf<String?>(null) }
    var signalTest by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t && openRide == null && !signalTest,
                        onClick = { tab = t; openRide = null; signalTest = false },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = brandText(),
                            selectedTextColor = brandText(),
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val ride = openRide
            when {
                ride != null -> RideDetailScreen(ride) { openRide = null }
                signalTest -> SignalTestScreen { signalTest = false }
                else -> when (tab) {
                    Tab.Home -> HomeScreen(onSeeAllRides = { tab = Tab.Rides }, onOpenRide = { openRide = it })
                    Tab.Rides -> RidesScreen(onOpenRide = { openRide = it })
                    Tab.Fares -> FaresScreen()
                    Tab.Settings -> SettingsScreen(onSignalTest = { signalTest = true })
                }
            }
        }
    }
}
