package uz.bibo.demo

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RidesScreen(onOpenRide: (String) -> Unit) {
    val store = rememberStore()
    val rides = store.rides().sortedByDescending { it.time }
    ScreenColumn {
        ScreenTitle("Rides")
        if (rides.isEmpty()) {
            Panel { Text("No rides yet. When BIBO hears your bus and you confirm, the ride shows up here.", color = muted()) }
        } else {
            Text("Tap a ride for details or to dispute it.", color = muted())
            Panel { rides.forEach { ride -> RideRow(ride) { onOpenRide(ride.id) } } }
        }
    }
}

@Composable
fun RideDetailScreen(rideId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = rememberStore()
    BackHandler(onBack = onBack)
    val ride = store.rides().firstOrNull { it.id == rideId }
    ScreenColumn {
        BackRow("Ride details", onBack)
        if (ride == null) {
            Text("This ride no longer exists.", color = muted())
        } else {
            RideDetails(ride) { Payments.dispute(ctx, ride.id) }
        }
    }
}

@Composable
private fun RideDetails(ride: Ride, onDispute: () -> Unit) {
    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Panel {
            Text("Bus #${ride.busId}", fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(ride.route, fontSize = 17.sp)
            Text(dateTime(ride.time), color = muted())
            val labels = ride.labels()
            if (labels.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { labels.forEach { Tag(it) } }
            }
        }
        Panel {
            DetailRow("Fare", uzs(ride.fare))
            DetailRow("Passengers", if (ride.companions == 0) "You" else "You + ${ride.companions}")
            DetailRow("Total", uzs(ride.total))
            if (ride.covered) DetailRow("Paid by", "Uzum credit")
            DetailRow("Status", if (ride.refunded) "Refunded" else "Paid")
        }
        if (ride.refunded) {
            Panel {
                Text("Refunded", color = successColor(), fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text("${uzs(ride.total)} went back to your balance.", color = muted())
            }
        } else {
            SecondaryButton("Dispute this ride", onDispute)
            Text("Not your ride? Disputes are refunded immediately in this demo.", color = muted(), fontSize = 13.sp)
        }
    }
}
