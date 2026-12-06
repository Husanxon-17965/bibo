package uz.bibo.demo

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onSignalTest: () -> Unit) {
    val ctx = LocalContext.current
    val store = rememberStore()
    ScreenColumn {
        ScreenTitle("Settings")

        Panel {
            SectionTitle("Confirm rides")
            ChoiceRow("Ask me", "A notification asks before each payment.", !store.autoPay) {
                store.autoPay = false; AppState.changed()
            }
            ChoiceRow("Pay automatically", "Pays right away. You can dispute from the notification.", store.autoPay) {
                store.autoPay = true; AppState.changed()
            }
        }

        Panel {
            SectionTitle("When to listen")
            ChoiceRow(
                "Only at bus stops",
                "Automatic. The mic turns on when your phone hears a bus stop signal and off when you leave or board.",
                store.stopMode,
            ) {
                store.stopMode = true
                BiboService.current?.applyMicState()
                AppState.changed()
            }
            ChoiceRow("Always", "The mic is on the whole time BIBO is on.", !store.stopMode) {
                store.stopMode = false
                BiboService.current?.applyMicState()
                AppState.changed()
            }
        }

        BusStopsPanel(store)

        if (!store.stopMode) Panel {
            SectionTitle("After paying")
            ChoiceRow("Turn the mic off until I get off", "Saves battery. BIBO notices when you get off the bus.", store.micOffAfterPay) {
                store.micOffAfterPay = true; AppState.changed()
            }
            ChoiceRow("Keep listening", "The mic stays on the whole time BIBO is on.", !store.micOffAfterPay) {
                store.micOffAfterPay = false
                BiboService.current?.resumeListening(manual = true)
                AppState.changed()
            }
            if (store.micOffAfterPay) {
                Text("If BIBO can't tell you got off, turn the mic back on after:", color = muted())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "1 min", 15 to "15 min", 30 to "30 min").forEach { (min, label) ->
                        FilterChip(
                            selected = store.resumeAfterMin == min,
                            onClick = { store.resumeAfterMin = min; AppState.changed() },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }

        Panel {
            SectionTitle("Auto-confirm")
            Text("If you don't answer the notification, pay after:", color = muted())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(20 to "20 s", 120 to "2 min", 0 to "Never").forEach { (sec, label) ->
                    FilterChip(
                        selected = store.autoConfirmSec == sec,
                        onClick = { store.autoConfirmSec = sec; AppState.changed() },
                        label = { Text(label) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }

        Panel {
            SectionTitle("Setup checks")
            CheckRow("Microphone", micGranted(ctx), "Allow") { openAppSettings(ctx) }
            CheckRow("Notifications", Notifications.canShowPayments(ctx), "Turn on") { openNotificationSettings(ctx) }
            CheckRow("Physical activity", OnBoardTriggers.activityAllowed(ctx), "Allow") { openAppSettings(ctx) }
            CheckRow("Background activity", batteryUnrestricted(ctx), "Allow") { openBatterySettings(ctx) }
            Text(
                "On Xiaomi, Samsung, Honor and some other phones, also set BIBO's battery usage to \"No restrictions\".",
                color = muted(), fontSize = 13.sp,
            )
        }

        Panel {
            SectionTitle("Account")
            DetailRow("Name", store.name.ifBlank { "-" })
            DetailRow("Phone", if (store.phone.isEmpty()) "-" else "+998 ${store.phone}")
            DetailRow("Card", if (store.cardLast4.isEmpty()) "-" else "••${store.cardLast4} · Demo")
        }

        Panel(Modifier.clickable(onClick = onSignalTest)) {
            SectionTitle("Signal test")
            Text("Live levels for each bus frequency. Use it to tune on site.", color = muted())
        }

        SecondaryButton("Reset demo", {
            BiboControl.stop(ctx)
            store.clearAll()
            BusGate.reset()
            NotificationManagerCompat.from(ctx).cancelAll()
            AppState.error = null
            AppState.changed()
        })
    }
}

private fun openAppSettings(ctx: android.content.Context) {
    ctx.startActivity(
        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${ctx.packageName}"))
    )
}

@Composable
private fun ChoiceRow(title: String, text: String, selected: Boolean, onClick: () -> Unit) {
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

@Composable
fun SignalTestScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val start = rememberBiboStarter()
    ScreenColumn {
        BackRow("Signal test", onBack)
        Panel {
            Text(
                when {
                    AppState.running && AppState.onBoardBus != null -> "On board Bus #${AppState.onBoardBus} · Short checks only"
                    AppState.running && AppState.micMode == MicMode.CHECKING -> "Mic off · Short check every 10 s"
                    AppState.running -> "Listening · Mic source: ${AppState.audioSource}"
                    else -> "BIBO is paused"
                },
                fontWeight = FontWeight.Medium,
            )
            if (AppState.running && AppState.onBoardBus != null) {
                SecondaryButton("I got off", { BiboService.current?.resumeListening(manual = true) })
            }
            if (!AppState.running) PrimaryButton("Turn on BIBO", start)
            AppState.error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
        }
        Panel {
            val readings = AppState.readings
            (Buses.all + Stops.TONE).forEach { bus -> SignalRow(bus, readings.firstOrNull { it.busId == bus.id }) }
        }
        Text(
            "Bar: how far the bus tone is above the background (0 to 40 dB). Line: ${DetectionConfig.MIN_SNR_DB.toInt()} dB hit threshold. " +
                "Minimum level ${DetectionConfig.MIN_LEVEL_DBFS.toInt()} dBFS. A bus is detected at ${(DetectionConfig.DETECT_RATIO * 100).toInt()}% hits " +
                "over ${DetectionConfig.WINDOW_SECONDS} s.",
            color = muted(), fontSize = 13.sp,
        )
    }
}
