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
 * The mic is not always on:
 *  - after a ride is paid it turns off ("on board") until the passenger gets off;
 *  - with "listen only near bus stops", it is on only near a stop.
 * The service keeps running meanwhile, so it may reopen the mic from the background
 * (a microphone service started on screen keeps that right).
 */
class BiboService : Service() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var listening = false
    private var started = false
    private var thread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var blockCount = 0
    private var silenceWarned = false
    private var locationCallback: LocationCallback? = null
    private var lastLocation: Location? = null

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
        stopMic()
        stopLocation()
        OnBoardTriggers.stop(this)
        AppState.onBoardBus = null
        AppState.running = false
        started = false
        super.onDestroy()
    }

    // ---------- when should the mic be on ----------

    private fun shouldListen(): Boolean {
        if (AppState.onBoardBus != null) return false
        val store = Store(this)
        if (!store.smartStops) return true
        if (!AppState.locationKnown) return true // never miss a bus because we don't know where we are yet
        if (AppState.nearStop != null) return true
        return Buses.all.any { store.pendingAt(it.id) > 0 } // a question is still open
    }

    /** Turns the mic on or off to match the current state. */
    fun applyMicState() {
        val should = shouldListen()
        if (should && !listening) startMic() else if (!should && listening) stopMic()
        refreshNotification()
    }

    /** Settings or stops changed. */
    fun onSettingsChanged() {
        if (Store(this).smartStops) startLocation() else stopLocation()
        val loc = lastLocation
        if (loc != null && Store(this).smartStops) onLocation(loc) else applyMicState()
    }

    // ---------- on board: mic off after paying ----------

    /** Called after a ride is paid. Turns the mic off until the passenger gets off. */
    fun goOnBoard(busId: String) {
        val store = Store(this)
        if (!store.micOffAfterPay) {
            applyMicState()
            return
        }
        autoResumedFor = null
        AppState.onBoardBus = busId
        AppState.onBoardSince = SystemClock.elapsedRealtime()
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

    // ---------- location (only with "listen only near bus stops") ----------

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

    /** New position: are we at a bus stop? */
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
        val near = AppState.nearStop
        return when {
            bus != null -> Notifications.service(this, "On board Bus #$bus · Mic off", "Paid. The mic turns back on when you get off.", showGotOff = true)
            listening && near != null -> Notifications.service(this, "At $near stop · Listening for buses", "Listens for the bus signal only. Never records audio.")
            listening || !started -> Notifications.service(this, "BIBO is on · Listening for buses", "Listens for the bus signal only. Never records audio.")
            else -> Notifications.service(this, "BIBO is on · Mic off", "No bus stop nearby. The mic turns on when you reach one.")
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

    // ---------- mic ----------

    private fun startMic() {
        if (listening) return
        listening = true
        AppState.micOn = true
        silenceWarned = false
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bibo:listen").apply {
            acquire(6 * 60 * 60 * 1000L)
        }
        thread = Thread({ listenLoop() }, "bibo-listen").also { it.start() }
    }

    private fun stopMic() {
        listening = false
        AppState.micOn = false
        thread?.join(1000)
        thread = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        AppState.readings = emptyList()
    }

    private fun listenLoop() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("Microphone permission is off")
            return
        }
        val rec = openRecorder()
        if (rec == null) {
            fail("Microphone unavailable")
            return
        }
        val detector = ToneDetector(Buses.all)
        val block = ShortArray(DetectionConfig.BLOCK_SIZE)
        var zeroBlocks = 0
        try {
            rec.startRecording()
            loop@ while (listening) {
                var off = 0
                while (off < block.size) {
                    if (!listening) break@loop
                    val r = rec.read(block, off, block.size - off, AudioRecord.READ_BLOCKING)
                    if (r < 0) {
                        fail("Microphone read error ($r)")
                        break@loop
                    }
                    off += r
                }
                // Android hands a background app pure zeros when it isn't allowed to use the mic.
                zeroBlocks = if (block.all { it.toInt() == 0 }) zeroBlocks + 1 else 0
                if (zeroBlocks == DetectionConfig.WINDOW_BLOCKS) main.post { onMicSilenced() }
                val readings = detector.process(block)
                main.post { onReadings(readings) }
            }
        } catch (e: Exception) {
            fail("Microphone error: ${e.message}")
        } finally {
            try {
                rec.stop()
            } catch (e: Exception) {
                // already stopped
            }
            rec.release()
        }
    }

    private fun onReadings(readings: List<BusReading>) {
        if (!listening) return
        val now = SystemClock.elapsedRealtime()
        for (r in readings) {
            if (!listening) return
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
        if (blockCount++ % 4 == 0) AppState.readings = readings
    }

    private fun onMicSilenced() {
        if (silenceWarned || !listening) return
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
