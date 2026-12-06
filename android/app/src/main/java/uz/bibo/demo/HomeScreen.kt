package uz.bibo.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(onSeeAllRides: () -> Unit, onOpenRide: (String) -> Unit) {
    val store = rememberStore()
    val name = store.name.ifBlank { "there" }
    ScreenColumn {
        Text("Hello, $name", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        BalanceCard(store)
        BiboCard(store)
        CurrentRideCard(store)
        Buses.all.forEach { bus ->
            val at = store.pendingAt(bus.id)
            if (at > 0) PendingCard(bus, at)
        }
        CompanionsCard(store)
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Recent rides")
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onSeeAllRides) { Text("See all", color = brandText()) }
            }
            val rides = store.rides().sortedByDescending { it.time }.take(3)
            if (rides.isEmpty()) {
                Text("No rides yet. When BIBO hears your bus, the ride shows up here.", color = muted())
            }
            rides.forEach { ride -> RideRow(ride) { onOpenRide(ride.id) } }
        }
    }
}

@Composable
private fun BalanceCard(store: Store) {
    val balance = store.balance
    val white70 = Color(0xB3FFFFFF)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(BrandColors.Purple)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Balance", color = white70)
        Text(uzs(balance), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        if (balance < 0) {
            Text("Uzum covered ${uzs(-balance)}. Repaid at your next top-up.", color = Color.White, fontSize = 13.sp)
        }
        Text("Demo, no real money", color = white70, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text(
                if (store.cardLast4.isEmpty()) "No card" else "Card ••${store.cardLast4}",
                color = Color.White, modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    store.balance = store.balance + 20_000
                    AppState.changed()
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = BrandColors.PurpleTextLight),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Top up +20,000", fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable
private fun BiboCard(store: Store) {
    val ctx = LocalContext.current
    val start = rememberBiboStarter()
    val running = AppState.running
    val killed = store.biboOn && !running
    val onBoard = AppState.onBoardBus
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionTitle("BIBO")
                when {
                    running && onBoard != null -> {
                        Text("On board Bus #$onBoard", color = successColor(), fontWeight = FontWeight.Medium)
                        Text(
                            if (AppState.micMode == MicMode.OFF) "Mic off. It turns on again at the next bus stop."
                            else "At a bus stop: listening for a transfer.",
                            color = muted(), fontSize = 13.sp,
                        )
                    }
                    running && AppState.micMode == MicMode.OFF -> {
                        Text("Mic off · No bus stop nearby", color = muted(), fontWeight = FontWeight.Medium)
                        Text("The mic turns on by itself at a bus stop.", color = muted(), fontSize = 13.sp)
                    }
                    running && AppState.nearStop != null -> Text("At ${AppState.nearStop} stop · Listening for buses", color = successColor(), fontWeight = FontWeight.Medium)
                    running -> Text("Listening for buses", color = successColor(), fontWeight = FontWeight.Medium)
                    killed -> Text(
                        "Paused, tap to resume",
                        color = brandText(), fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable { start() },
                    )
                    else -> Text("Paused", color = muted())
                }
            }
            Switch(checked = running, onCheckedChange = { on -> if (on) start() else BiboControl.stop(ctx) })
        }
        if (running && onBoard != null) {
            SecondaryButton("I got off", { BiboService.current?.resumeListening(manual = true) })
        }
        if (running && !Notifications.canShowPayments(ctx)) {
            Text("Notifications are off, so BIBO can't ask you to pay.", color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
            TextButton(onClick = { openNotificationSettings(ctx) }) { Text("Turn on notifications", color = brandText()) }
        }
        if (running && AppState.demoLocation) Text("Using a demo location", color = muted(), fontSize = 12.sp)
        AppState.error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
    }
}

/** The ride you're on: lets you pay for a companion after you've already paid for yourself. */
@Composable
private fun CurrentRideCard(store: Store) {
    val ctx = LocalContext.current
    val ride = store.rides().filter { !it.refunded }.maxByOrNull { it.time } ?: return
    val current = AppState.onBoardBus == ride.busId || System.currentTimeMillis() - ride.time < 30 * 60_000L
    if (!current) return
    var message by remember(ride.id) { mutableStateOf<String?>(null) }
    Panel {
        Text("Your ride", color = muted(), fontSize = 13.sp)
        Text("Bus #${ride.busId} · Paid ${uzs(ride.total)}", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(if (ride.companions == 0) "Just you" else "You + ${ride.companions}", color = muted())
        if (ride.companions < 3) {
            SecondaryButton(
                if (ride.fare > 0) "Pay for a companion · +${uzs(ride.fare)}" else "Add a companion · free",
                { message = Payments.addCompanion(ctx, ride.id) },
            )
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 14.sp) }
    }
}

@Composable
private fun CompanionsCard(store: Store) {
    val count = store.companions
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionTitle("Travelling with someone?")
                Text(
                    if (count == 0) "Add companions before you board to pay for them on your next ride."
                    else "Your next ride is paid for you + $count.",
                    color = muted(), fontSize = 14.sp,
                )
            }
            StepperButton("−", enabled = count > 0) { store.companions = count - 1; AppState.changed() }
            Text("$count", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(36.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            StepperButton("+", enabled = count < 3) { store.companions = count + 1; AppState.changed() }
        }
    }
}

@Composable
private fun StepperButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.size(48.dp),
    ) { Text(label, fontSize = 22.sp, color = if (enabled) brandText() else muted()) }
}
