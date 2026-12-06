package uz.bibo.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** In-memory state shared by the service and the UI. Main thread only. */
object AppState {
    var running by mutableStateOf(false)
    var readings by mutableStateOf<List<BusReading>>(emptyList())
    var audioSource by mutableStateOf("")
    var error by mutableStateOf<String?>(null)

    /** Bus we paid for and are riding; the mic is off until we get off. Null = listening. */
    var onBoardBus by mutableStateOf<String?>(null)
    var onBoardSince = 0L

    /** True while the mic is actually open. */
    var micOn by mutableStateOf(false)

    /** "Listen only near bus stops": the stop we are at (null = none), and whether we have a position yet. */
    var nearStop by mutableStateOf<String?>(null)
    var locationKnown by mutableStateOf(false)
    var nearestText by mutableStateOf<String?>(null)

    /** Bumped whenever stored data changes, so the UI re-reads the Store. */
    var dataVersion by mutableIntStateOf(0)

    fun changed() {
        dataVersion++
    }
}
