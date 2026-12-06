package uz.bibo.demo

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun FaresScreen() {
    val store = rememberStore()
    val now = System.currentTimeMillis()
    val dayPass = Fares.hasDayPass(store.dayPassDate, now)
    val hint = Fares.nextHint(store.rides(), store.dayPassDate, now)
    var error by remember { mutableStateOf<String?>(null) }

    ScreenColumn {
        ScreenTitle("Fares")
        Panel(color = MaterialTheme.colorScheme.secondaryContainer) {
            Text("Right now", color = muted(), fontSize = 13.sp)
            Text(hint ?: "Your next bus costs ${uzs(Fares.FULL)}.", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = brandText())
        }
        Panel {
            SectionTitle("Within one hour")
            FareRow("First ride", uzs(Fares.FULL))
            FareRow("Second ride within 60 minutes", uzs(Fares.TRANSFER))
            FareRow("Third and fourth ride", "Free")
            Text("The hour starts with your first full-price ride.", color = muted(), fontSize = 13.sp)
        }
        Panel {
            SectionTitle("Day pass")
            FareRow("Every ride today", "Free")
            if (dayPass) {
                Text("Your day pass is active today.", color = successColor(), fontWeight = FontWeight.SemiBold)
            } else {
                PrimaryButton("Buy day pass ${String.format(java.util.Locale.US, "%,d", Fares.DAY_PASS)}", {
                    if (store.balance >= Fares.DAY_PASS) {
                        store.balance = store.balance - Fares.DAY_PASS
                        store.dayPassDate = dayKey(System.currentTimeMillis())
                        error = null
                        AppState.changed()
                    } else {
                        error = "Balance too low. Top up first."
                    }
                })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        Panel {
            SectionTitle("Good to know")
            Text("Travelling with someone? Each companion pays the same fare as you for that ride.")
            Text("Low balance? Uzum covers your fare down to ${uzs(Fares.CREDIT_LIMIT)}. It is repaid at your next top-up.")
            Text("Charged by mistake? Dispute the ride in Rides for an instant refund.")
        }
    }
}

@Composable
private fun FareRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, fontWeight = FontWeight.Bold, color = brandText())
    }
}
