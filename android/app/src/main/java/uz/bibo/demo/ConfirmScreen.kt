package uz.bibo.demo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Opened by tapping the body of the "Pay for this ride?" notification. */
@Composable
fun ConfirmScreen(busId: String, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val store = rememberStore()
    val bus = Buses.byId(busId)
    val at = store.pendingAt(busId)
    BackHandler(onBack = onDone)
    if (bus == null || at == 0L) {
        // Already paid, declined or auto-confirmed.
        LaunchedEffect(Unit) { onDone() }
        return
    }
    val rides = store.rides()
    val q = Fares.quote(rides, store.balance, store.companions, store.dayPassDate, at)
    val qFor2 = Fares.quote(rides, store.balance, 1, store.dayPassDate, at)
    val labels = buildList {
        when {
            q.dayPass -> add("Day pass")
            q.tier == 1 -> add("Transfer discount applied")
            q.tier >= 2 -> add("Free transfer")
        }
        if (store.companions > 0) add("Companion ×${store.companions}")
        if (q.covered) add("Uzum covered")
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("BIBO heard a bus", color = muted())
        Text("Bus #${bus.id}", fontSize = 44.sp, fontWeight = FontWeight.Bold)
        Text(bus.route, fontSize = 18.sp)
        Text(uzs(q.total), fontSize = 36.sp, fontWeight = FontWeight.Bold, color = brandText())
        if (labels.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { labels.forEach { Tag(it) } }
        if (q.covered) Text("Uzum covers this fare. It is repaid at your next top-up.", color = muted(), fontSize = 14.sp)
        if (!q.allowed) Text("Balance too low, please tap the validator.", color = androidx.compose.material3.MaterialTheme.colorScheme.error)
        Spacer(Modifier.weight(1f))
        Text("Pay for this ride?", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        PrimaryButton("Confirm · ${uzs(q.total)}", { Payments.confirm(ctx, bus.id, at, 0); onDone() }, enabled = q.allowed)
        if (store.companions == 0) {
            SecondaryButton("Pay for 2 · ${uzs(qFor2.total)}", { Payments.confirm(ctx, bus.id, at, 1); onDone() }, enabled = qFor2.allowed)
        }
        TextButton(onClick = { Payments.decline(ctx, bus.id, at, true); onDone() }, modifier = Modifier.fillMaxWidth()) {
            Text("Not my bus", color = brandText(), fontSize = 16.sp)
        }
    }
}
