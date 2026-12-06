package uz.bibo.demo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Locale

/** Step 3 test screen: start BIBO, permissions, pending rides, signal test, history. Replaced by real screens in step 4. */
class MainActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifications.ensureChannels(this)
        setContent {
            BiboTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TestScreen(resumeTick)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }
}

private fun micGranted(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun batteryUnrestricted(ctx: Context) =
    (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun TestScreen(resumeTick: Int) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val version = AppState.dataVersion
    // Reading version and resumeTick here makes the screen re-read stored data when either changes.
    val key = version + resumeTick * 100_000
    val balance = remember(key) { store.balance }
    val rides = remember(key) { store.rides().sortedByDescending { it.time } }
    val autoConfirm = remember(key) { store.autoConfirmSec }
    val autoPay = remember(key) { store.autoPay }
    val biboOn = remember(key) { store.biboOn }
    val micOk = remember(key) { micGranted(ctx) }
    val notifOk = remember(key) { Notifications.canShowPayments(ctx) }
    val batteryOk = remember(key) { batteryUnrestricted(ctx) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.RECORD_AUDIO] == true) {
            BiboControl.start(ctx)
        } else {
            AppState.error = "BIBO needs the microphone to hear the bus signal"
            AppState.changed()
        }
    }
    fun startBibo() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
        permLauncher.launch(perms.toTypedArray())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("BIBO by Uzum", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Test build · Demo, no real money", color = MaterialTheme.colorScheme.onSurfaceVariant)

        // Balance
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(BrandColors.Purple)
                .padding(20.dp)
        ) {
            Column {
                Text("Balance", color = Color_White70)
                Text(uzs(balance), color = androidx.compose.ui.graphics.Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            }
        }

        // BIBO on/off
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("BIBO", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                    val status = when {
                        AppState.running -> "Listening for buses"
                        biboOn -> "Paused, tap to resume"
                        else -> "Paused"
                    }
                    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (AppState.audioSource.isNotEmpty() && AppState.running) {
                        Text("Mic source: ${AppState.audioSource}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Switch(
                    checked = AppState.running,
                    onCheckedChange = { on -> if (on) startBibo() else BiboControl.stop(ctx) },
                )
            }
            AppState.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        }

        // Pending rides (shown when the notification body is tapped, or while a question is open)
        Buses.all.forEach { bus ->
            val at = remember(key) { store.pendingAt(bus.id) }
            if (at > 0) PendingCard(bus, at, store)
        }

        // Permissions
        Panel {
            Text("Setup checks", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            CheckRow("Microphone", micOk, "Allow") { startBibo() }
            CheckRow("Notifications", notifOk, "Open settings") {
                ctx.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                )
            }
            CheckRow("Background activity", batteryOk, "Allow") {
                ctx.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                )
            }
            Text(
                "On Xiaomi, Samsung and others, also set BIBO's battery usage to \"No restrictions\".",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Confirm settings
        Panel {
            Text("Confirm", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pay automatically", modifier = Modifier.weight(1f))
                Switch(checked = autoPay, onCheckedChange = { store.autoPay = it; AppState.changed() })
            }
            Text("Auto-confirm after", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20 to "20 s", 120 to "2 min", 0 to "Never").forEach { (sec, label) ->
                    FilterChip(
                        selected = autoConfirm == sec,
                        onClick = { store.autoConfirmSec = sec; AppState.changed() },
                        label = { Text(label) },
                    )
                }
            }
        }

        // Signal test
        Panel {
            Text("Signal test", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            if (!AppState.running) {
                Text("Turn on BIBO to see live levels.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val readings = AppState.readings
            Buses.all.forEach { bus ->
                val r = readings.firstOrNull { it.busId == bus.id }
                SignalRow(bus, r)
            }
            Text(
                "Bar = tone above background (0 to 40 dB). Line = ${DetectionConfig.MIN_SNR_DB.toInt()} dB hit threshold. " +
                    "Detected at ${(DetectionConfig.DETECT_RATIO * 100).toInt()}% hits over ${DetectionConfig.WINDOW_SECONDS} s.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Rides
        Panel {
            Text("Recent rides", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            if (rides.isEmpty()) Text("No rides yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            rides.forEach { ride -> RideRow(ride) { Payments.dispute(ctx, ride.id) } }
        }

        OutlinedButton(
            onClick = {
                BiboControl.stop(ctx)
                store.clearAll()
                BusGate.reset()
                NotificationManagerCompat.from(ctx).cancelAll()
                AppState.error = null
                AppState.changed()
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) { Text("Reset demo") }
        Spacer(Modifier.height(24.dp))
    }
}

private val Color_White70 = androidx.compose.ui.graphics.Color(0xB3FFFFFF)

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun CheckRow(label: String, ok: Boolean, fixLabel: String, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        if (ok) {
            Text("OK", color = if (androidx.compose.foundation.isSystemInDarkTheme()) BrandColors.SuccessDark else BrandColors.SuccessLight, fontWeight = FontWeight.SemiBold)
        } else {
            TextButton(onClick = onFix) { Text(fixLabel) }
        }
    }
}

@Composable
private fun PendingCard(bus: Bus, detectedAt: Long, store: Store) {
    val ctx = LocalContext.current
    val q = Fares.quote(store.rides(), store.balance, store.companions, store.dayPassDate, detectedAt)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Bus #${bus.id} · ${uzs(q.total)}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("${bus.route}. Pay for this ride?")
        Button(onClick = { Payments.confirm(ctx, bus.id, detectedAt, 0) }, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("Confirm")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (store.companions == 0) {
                OutlinedButton(onClick = { Payments.confirm(ctx, bus.id, detectedAt, 1) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Pay for 2")
                }
            }
            OutlinedButton(onClick = { Payments.decline(ctx, bus.id, detectedAt, true) }, modifier = Modifier.weight(1f).height(48.dp)) {
                Text("Not my bus")
            }
        }
    }
}

@Composable
private fun SignalRow(bus: Bus, r: BusReading?) {
    val snr = r?.snrDb ?: 0.0
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text("Bus #${bus.id} · ${String.format(Locale.US, "%,d Hz", bus.freqHz.toInt())}", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(if (r == null) "–" else String.format(Locale.US, "%+.0f dB", snr), fontWeight = FontWeight.SemiBold)
        }
        val fraction = (snr / 40.0).toFloat().coerceIn(0f, 1f)
        val threshold = (DetectionConfig.MIN_SNR_DB / 40.0).toFloat()
        Box(
            Modifier
                .fillMaxWidth()
                .height(16.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.outline)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .background(if (r?.hit == true) BrandColors.Purple else MaterialTheme.colorScheme.onSurfaceVariant)
            )
            Box(Modifier.fillMaxWidth(threshold).fillMaxHeight()) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.onSurface)
                )
            }
        }
        if (r != null) {
            Text(
                String.format(Locale.US, "Level %.0f dBFS · Background %.0f dBFS · Hits %d%% · %s", r.levelDb, r.refDb, (r.hitRatio * 100).toInt(), BusGate.label(bus.id)),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RideRow(ride: Ride, onDispute: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Bus #${ride.busId} · ${ride.route}", fontWeight = FontWeight.Medium)
            val labels = ride.labels()
            Text(
                clock(ride.time) + if (labels.isEmpty()) "" else " · " + labels.joinToString(" · "),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(uzs(ride.total), fontWeight = FontWeight.SemiBold)
            if (!ride.refunded) TextButton(onClick = onDispute) { Text("Dispute") }
        }
    }
}
