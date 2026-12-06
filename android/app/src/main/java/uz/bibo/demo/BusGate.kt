package uz.bibo.demo

import android.os.SystemClock

/** Per-bus state that stops double charges. Main thread only. */
object BusGate {
    private enum class State { IDLE, PENDING, BLOCKED }

    private val state = HashMap<String, State>()
    private val lastHeard = HashMap<String, Long>()

    /** Returns the bus if this reading is a new detection that should be handled. */
    fun update(r: BusReading, now: Long): Bus? {
        val id = r.busId
        if (r.hitRatio >= DetectionConfig.HEARD_RATIO) lastHeard[id] = now
        if (state[id] == State.BLOCKED && now - (lastHeard[id] ?: 0L) >= DetectionConfig.SILENCE_TO_REARM_MS) {
            state[id] = State.IDLE
        }
        if ((state[id] ?: State.IDLE) == State.IDLE && r.detected) {
            state[id] = State.PENDING
            return Buses.byId(id)
        }
        return null
    }

    /** Ride paid or declined: ignore this bus until it has been silent for 60 s. */
    fun block(id: String) {
        state[id] = State.BLOCKED
        lastHeard[id] = SystemClock.elapsedRealtime()
    }

    fun label(id: String): String = when (state[id] ?: State.IDLE) {
        State.IDLE -> "Ready"
        State.PENDING -> "Waiting for confirmation"
        State.BLOCKED -> "Ignored until silent for 60 s"
    }

    fun reset() {
        state.clear()
        lastHeard.clear()
    }
}
