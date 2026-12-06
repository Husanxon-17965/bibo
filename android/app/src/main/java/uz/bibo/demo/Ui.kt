package uz.bibo.demo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale

// ---------- colours ----------

@Composable
fun brandText(): Color = if (isSystemInDarkTheme()) BrandColors.PurpleTextDark else BrandColors.PurpleTextLight

@Composable
fun successColor(): Color = if (isSystemInDarkTheme()) BrandColors.SuccessDark else BrandColors.SuccessLight

@Composable
fun muted(): Color = MaterialTheme.colorScheme.onSurfaceVariant

// ---------- data ----------

/** A Store that makes the calling screen re-read its data whenever anything changes. */
@Composable
fun rememberStore(): Store {
    val ctx = LocalContext.current
    return remember(AppState.dataVersion) { Store(ctx) }
}

// ---------- system helpers ----------

fun micGranted(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

fun batteryUnrestricted(ctx: Context) =
    (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)

fun openBatterySettings(ctx: Context) {
    try {
        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
    } catch (e: Exception) {
        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }
}

fun openNotificationSettings(ctx: Context) {
    ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
}

/** Asks for microphone (and notifications on Android 13+), then starts listening. Call only from the screen. */
@Composable
fun rememberBiboStarter(onStarted: () -> Unit = {}): () -> Unit {
    val ctx = LocalContext.current
    val latestOnStarted by rememberUpdatedState(onStarted)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (micGranted(ctx)) {
            BiboControl.start(ctx)
            latestOnStarted()
        } else {
            AppState.error = "BIBO needs the microphone to hear the bus signal"
        }
        AppState.changed()
    }
    return remember(launcher) {
        {
            val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
            if (Build.VERSION.SDK_INT >= 29) perms += Manifest.permission.ACTIVITY_RECOGNITION
            launcher.launch(perms.toTypedArray())
        }
    }
}

// ---------- layout ----------

@Composable
fun ScreenColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
fun Panel(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(color)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun ScreenTitle(text: String) {
    Text(text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun SectionTitle(text: String) {
    Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
fun BackRow(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = brandText()) }
}

@Composable
fun Tag(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = brandText(),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = muted(), modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun CheckRow(label: String, ok: Boolean, fixLabel: String, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(label, modifier = Modifier.weight(1f))
        if (ok) {
            Text("On", color = successColor(), fontWeight = FontWeight.SemiBold)
        } else {
            TextButton(onClick = onFix) { Text(fixLabel, color = brandText()) }
        }
    }
}

// ---------- rides ----------

@Composable
fun RideRow(ride: Ride, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Bus #${ride.busId} · ${ride.route}", fontWeight = FontWeight.Medium)
            Text(clock(ride.time), fontSize = 13.sp, color = muted())
            val labels = ride.labels()
            if (labels.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { labels.forEach { Tag(it) } }
            }
        }
        Text(
            if (ride.refunded) uzs(0) else uzs(ride.total),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** The "Pay for this ride?" question inside the app. */
@Composable
fun PendingCard(bus: Bus, detectedAt: Long, onDone: () -> Unit = {}) {
    val ctx = LocalContext.current
    val store = rememberStore()
    val q = Fares.quote(store.rides(), store.balance, store.companions, store.dayPassDate, detectedAt)
    Panel(color = MaterialTheme.colorScheme.secondaryContainer) {
        Text("BIBO heard a bus", color = muted(), fontSize = 13.sp)
        Text("Bus #${bus.id} · ${uzs(q.total)}", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("${bus.route}. Pay for this ride?")
        PrimaryButton("Confirm", { Payments.confirm(ctx, bus.id, detectedAt, 0); onDone() })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (store.companions == 0) {
                SecondaryButton("Pay for 2", { Payments.confirm(ctx, bus.id, detectedAt, 1); onDone() }, Modifier.weight(1f))
            }
            SecondaryButton("Not my bus", { Payments.decline(ctx, bus.id, detectedAt, true); onDone() }, Modifier.weight(1f))
        }
    }
}

// ---------- signal test ----------

@Composable
fun SignalRow(bus: Bus, r: BusReading?) {
    val snr = r?.snrDb ?: 0.0
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(
                "Bus #${bus.id} · ${String.format(Locale.US, "%,d Hz", bus.freqHz.toInt())}",
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(if (r == null) "-" else String.format(Locale.US, "%+.0f dB", snr), fontWeight = FontWeight.SemiBold)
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
                    .background(if (r?.hit == true) BrandColors.Purple else muted())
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
                String.format(
                    Locale.US, "Level %.0f dBFS · Background %.0f dBFS · Hits %d%% · %s",
                    r.levelDb, r.refDb, (r.hitRatio * 100).toInt(), BusGate.label(bus.id),
                ),
                fontSize = 12.sp, color = muted(),
            )
        }
    }
}
