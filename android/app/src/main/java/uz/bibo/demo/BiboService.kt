package uz.bibo.demo

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * Foreground service that listens for bus tones. Never records or saves audio: each block is analysed and dropped.
 *
 * The mic has three modes (see [desiredMode]):
 *  - ON: listening all the time (at a bus stop, a payment question is open, or "Always" is chosen);
 *  - CHECKING: off, except a 2-second check every 10 seconds, which notices a bus stop signal, a new bus,
 *    or (on board) that we are still on the bus we paid for;
 *  - OFF: BIBO is off.
 * The service keeps running, so it may reopen the mic from the background
 * (a microphone service started on screen keeps that right).
 */
class BiboService : Service() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var micMode = MicMode.OFF
    private var started = false
    private var thread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var blockCount = 0
    private var silenceWarned = false
    private var locationCallback: LocationCallback? = null
    private var lastLocation: Location? = null
    private var stopLastHeard = 0L
    private var paidBusLastHeard = 0L
    private val tones = Buses.all + Stops.TONE

    /** The bus we paid for, when the mic was turned back on automatically (not by the user). */
    private var autoResumedFor: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        current = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifications.ensureChannels(this)
        try {
            var type = 0
            if (Build.VERSION.SDK_INT >= 30) {
                type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                if (Store(this).smartStops && Stops.locationGranted(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            }
            ServiceCompat.startForeground(this, Notifications.ID_SERVICE, statusNotification(), type)
        } catch (e: Exception) {
            AppState.error = "Couldn't start listening: ${e.message}"
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            AppState.running = true
            AppState.error = null
        }
        onSettingsChanged()
        // Not sticky: a microphone service restarted in the background would hear only silence.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (current === this) current = null
        stopThread()
        stopLocation()
        OnBoardTriggers.stop(this)
        AppState.onBoardBus = null
        AppState.atStop = false
        AppState.running = false
        started = false
        super.onDestroy()
    }

    // ---------- which mode should the mic be in ----------

    private fun desiredMode(): MicMode {
        val store = Store(this)
        if (Buses.all.any { store.pendingAt(it.id) > 0 }) return MicMode.ON // a question is open
        if (AppState.onBoardBus != null) return MicMode.CHECKING
        if (!store.stopMode) return MicMode.ON
        if (AppState.atStop || AppState.nearStop != null) return MicMode.ON
        return MicMode.CHECKING
    }

    /** Puts the mic in the mode the current state calls for. */
    fun applyMicState() {
        val want = desiredMode()
        if (want != micMode) {
            if (want == MicMode.OFF) stopThread() else {
                micMode = want
                ensureThread()
            }
            AppState.micMode = want
        }
        refreshNotification()
    }

    /** Settings or stops changed. */
    fun onSettingsChanged() {
        if (Store(this).smartStops) startLocation() else stopLocation()
        val loc = lastLocation
        if (loc != null && Store(this).smartStops) onLocation(loc) else applyMicState()
    }

    // ---------- on board ----------

    /** Called after a ride is paid. The mic goes to short checks until the passenger gets off. */
    fun goOnBoard(busId: String) {
        val store = Store(this)
        if (!store.micOffAfterPay && !store.stopMode) {
            applyMicState()
            return
        }
        autoResumedFor = null
        AppState.onBoardBus = busId
        AppState.onBoardSince = SystemClock.elapsedRealtime()
        paidBusLastHeard = SystemClock.elapsedRealtime()
        applyMicState()
        OnBoardTriggers.start(this, store.resumeAfterMin)
    }

    /** The passenger got off. manual = they said "I got off". */
    fun resumeListening(manual: Boolean) {
        val bus = AppState.onBoardBus ?: return
        AppState.onBoardBus = null
        autoResumedFor = if (manual) null else bus
        OnBoardTriggers.stop(this)
        BusGate.onMicRestart()
        applyMicState()
    }

    // ---------- GPS bus stops (optional) ----------

    @SuppressLint("MissingPermission")
    private fun startLocation() {
        if (locationCallback != null || !Stops.locationGranted(this)) return
        val cb = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { onLocation(it) }
            }
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 20_000L)
            .setMinUpdateIntervalMillis(10_000L)
            .build()
        try {
            LocationServices.getFusedLocationProviderClient(this).requestLocationUpdates(request, cb, Looper.getMainLooper())
            locationCallback = cb
        } catch (e: Exception) {
            AppState.error = "Couldn't read location: ${e.message}"
        }
    }

    private fun stopLocation() {
        locationCallback?.let { LocationServices.getFusedLocationProviderClient(this).removeLocationUpdates(it) }
        locationCallback = null
        lastLocation = null
        AppState.locationKnown = false
        AppState.nearStop = null
        AppState.nearestText = null
    }

    fun onLocation(loc: Location) {
        lastLocation = loc
        val near = Stops.nearest(Store(this), loc.latitude, loc.longitude)
        val wasAt = AppState.nearStop
        val inside = near != null && (near.second <= Stops.ENTER_M || (near.first.name == wasAt && near.second <= Stops.EXIT_M))
        AppState.locationKnown = true
        AppState.nearStop = if (inside) near!!.first.name else null
        AppState.nearestText = near?.let { "${it.first.name}, ${it.second.toInt()} m away" }
        applyMicState()
    }

    // ---------- notification ----------

    private fun statusNotification(): Notification {
        val bus = AppState.onBoardBus
        val listeningText = "Listens for the bus signal only. Never records audio."
        return when {
            bus != null -> Notifications.service(
                this, "On board Bus #$bus · Mic off",
                "Paid. Short checks notice when you get off or change buses.", showGotOff = true,
            )
            AppState.micMode == MicMode.ON && AppState.atStop -> Notifications.service(this, "At the bus stop · Listening for buses", listeningText)
            AppState.micMode == MicMode.ON && AppState.nearStop != null ->
                Notifications.service(this, "At ${AppState.nearStop} stop · Listening for buses", listeningText)
            AppState.micMode == MicMode.CHECKING -> Notifications.service(
                this, "BIBO is on · Mic off",
                "Checks for a bus stop signal every few seconds. Never records audio.",
            )
            else -> Notifications.service(this, "BIBO is on · Listening for buses", listeningText)
        }
    }

    @SuppressLint("MissingPermission")
    private fun refreshNotification() {
        try {
            NotificationManagerCompat.from(this).notify(Notifications.ID_SERVICE, statusNotification())
        } catch (e: SecurityException) {
            // notifications are off; the service keeps working
        }
    }

    // ---------- mic thread ----------

    private fun ensureThread() {
        if (thread != null) return
        silenceWarned = false
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        // Held in CHECKING too, or the checks would stop while the screen is off.
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bibo:listen").apply {
            acquire(6 * 60 * 60 * 1000L)
        }
        thread = Thread({ micLoop() }, "bibo-listen").also { it.start() }
    }

    private fun stopThread() {
        micMode = MicMode.OFF
        AppState.micMode = MicMode.OFF
        thread?.join(1500)
        thread = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        AppState.readings = emptyList()
    }

    private fun micLoop() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("Microphone permission is off")
            return
        }
        val rec = openRecorder()
        if (rec == null) {
            fail("Microphone unavailable")
            return
        }
        val block = ShortArray(DetectionConfig.BLOCK_SIZE)
        var detector = ToneDetector(tones)
        var recording = false
        var zeroBlocks = 0

        fun readAndProcess(): Boolean {
            var off = 0
            while (off < block.size) {
                if (micMode == MicMode.OFF) return false
                val r = rec.read(block, off, block.size - off, AudioRecord.READ_BLOCKING)
                if (r < 0) {
                    fail("Microphone read error ($r)")
                    return false
                }
                off += r
            }
            // Android hands a background app pure zeros when it isn't allowed to use the mic.
            zeroBlocks = if (block.all { it.toInt() == 0 }) zeroBlocks + 1 else 0
            if (zeroBlocks == DetectionConfig.WINDOW_BLOCKS) main.post { onMicSilenced() }
            val readings = detector.process(block)
            main.post { onReadings(readings) }
            return true
        }

        try {
            while (true) {
                when (micMode) {
                    MicMode.OFF -> break
                    MicMode.ON -> {
                        if (!recording) {
                            detector = ToneDetector(tones)
                            rec.startRecording()
                            recording = true
                        }
                        if (!readAndProcess()) break
                    }
                    MicMode.CHECKING -> {
                        // One short check...
                        detector = ToneDetector(tones)
                        if (!recording) {
                            rec.startRecording()
                            recording = true
                        }
                        var n = 0
                        while (n < DetectionConfig.CHECK_BLOCKS && micMode == MicMode.CHECKING) {
                            if (!readAndProcess()) return
                            n++
                        }
                        if (micMode != MicMode.CHECKING) continue // switched to ON mid-check: keep recording
                        rec.stop()
                        recording = false
                        // ...then the mic is off until the next one.
                        val until = SystemClock.elapsedRealtime() + DetectionConfig.CHECK_EVERY_MS - DetectionConfig.CHECK_MS
                        while (micMode == MicMode.CHECKING && SystemClock.elapsedRealtime() < until) Thread.sleep(100)
                    }
                }
            }
        } catch (e: InterruptedException) {
            // stopping
        } catch (e: Exception) {
            fail("Microphone error: ${e.message}")
        } finally {
            if (recording) {
                try {
                    rec.stop()
                } catch (e: Exception) {
                    // already stopped
                }
            }
            rec.release()
        }
    }

    private fun onReadings(readings: List<BusReading>) {
        if (micMode == MicMode.OFF) return
        val now = SystemClock.elapsedRealtime()

        // Bus stop signal: at a stop while we hear it, left once it has been quiet for a while.
        var stopChanged = false
        readings.firstOrNull { it.busId == Stops.TONE.id }?.let { s ->
            if (s.hitRatio >= Stops.HEARD_RATIO) {
                stopLastHeard = now
                if (!AppState.atStop) {
                    AppState.atStop = true
                    stopChanged = true
                }
            }
        }
        if (AppState.atStop && now - stopLastHeard > Stops.LEAVE_MS) {
            AppState.atStop = false
            stopChanged = true
        }

        // On board: at a stop and our bus has gone quiet means we got off.
        val onBoard = AppState.onBoardBus
        if (onBoard != null) {
            val paid = readings.firstOrNull { it.busId == onBoard }
            if (paid != null && paid.hitRatio >= DetectionConfig.HEARD_RATIO) paidBusLastHeard = now
            if (AppState.atStop && now - paidBusLastHeard > DetectionConfig.GOT_OFF_SILENCE_MS) {
                resumeListening(manual = false)
                return
            }
        }

        for (r in readings) {
            if (r.busId == Stops.TONE.id) continue
            if (micMode == MicMode.OFF) return
            val auto = autoResumedFor
            if (auto != null && !BusGate.isBlocked(auto)) autoResumedFor = null
            if (auto != null && r.busId == auto && r.detected && BusGate.isBlocked(auto)) {
                // Mic came back on by itself but we still hear the bus we paid for: still on board.
                goOnBoard(auto)
                return
            }
            val bus = BusGate.update(r, now)
            if (bus != null) Payments.onBusDetected(this, bus)
        }
        if (stopChanged) applyMicState()
        if (blockCount++ % 4 == 0) AppState.readings = readings
    }

    private fun onMicSilenced() {
        if (silenceWarned || micMode == MicMode.OFF) return
        silenceWarned = true
        Notifications.showMicBlocked(this)
    }

    private fun fail(message: String) {
        main.post {
            AppState.error = message
            stopSelf()
        }
    }

    @SuppressLint("MissingPermission")
    private fun openRecorder(): AudioRecord? {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val sources = buildList {
            if (am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true") {
                add(MediaRecorder.AudioSource.UNPROCESSED to "Unprocessed")
            }
            add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "Voice recognition")
            add(MediaRecorder.AudioSource.MIC to "Mic")
        }
        val rate = DetectionConfig.SAMPLE_RATE
        val channel = AudioFormat.CHANNEL_IN_MONO
        val encoding = AudioFormat.ENCODING_PCM_16BIT
        val size = maxOf(AudioRecord.getMinBufferSize(rate, channel, encoding), DetectionConfig.BLOCK_SIZE * 2 * 4)
        for ((source, name) in sources) {
            try {
                val rec = AudioRecord(source, rate, channel, encoding, size)
                if (rec.state == AudioRecord.STATE_INITIALIZED) {
                    main.post { AppState.audioSource = name }
                    return rec
                }
                rec.release()
            } catch (e: Exception) {
                // try the next source
            }
        }
        return null
    }

    companion object {
        /** The running service, if any. Main thread only. */
        var current: BiboService? = null
            private set
    }
}
