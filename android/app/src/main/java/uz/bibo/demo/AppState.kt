package uz.bibo.demo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** ON: listening. CHECKING: off except a short check every 10 s. OFF: BIBO off. */
enum class MicMode { OFF, CHECKING, ON }

/** In-memory state shared by the service and the UI. Main thread only. */
object AppState {
    var running by mutableStateOf(false)
    var readings by mutableStateOf<List<BusReading>>(emptyList())
    var audioSource by mutableStateOf("")
    var error by mutableStateOf<String?>(null)

    /** Bus we paid for and are riding; the mic is off until we get off. Null = listening. */
    var onBoardBus by mutableStateOf<String?>(null)
    var onBoardSince = 0L

    /** What the mic is doing now. */
    var micMode by mutableStateOf(MicMode.OFF)

    /** Unused since bus stops are found by GPS. */
    var atStop by mutableStateOf(false)

    /** The service wants the mic open (false = off because no bus stop is near). */
    var micWanted by mutableStateOf(false)

    /** A pretend position is in use (Settings, Demo location). */
    var demoLocation by mutableStateOf(false)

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
