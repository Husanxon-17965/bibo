package uz.bibo.demo

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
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

/**
 * Foreground service that listens for bus tones. Never records or saves audio: each block is analysed and dropped.
 *
 * After a ride is paid the mic is turned off ("on board") while the service keeps running, so it may reopen
 * the mic later from the background (a microphone service started on screen keeps that right).
 */
class BiboService : Service() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var listening = false
    private var started = false
    private var thread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var blockCount = 0
    private var silenceWarned = false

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
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, Notifications.ID_SERVICE, Notifications.service(this, AppState.onBoardBus), type)
        } catch (e: Exception) {
            AppState.error = "Couldn't start listening: ${e.message}"
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            AppState.running = true
            AppState.error = null
            startMic()
        }
        // Not sticky: a microphone service restarted in the background would hear only silence.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (current === this) current = null
        stopMic()
        OnBoardTriggers.stop(this)
        AppState.onBoardBus = null
        AppState.running = false
        started = false
        super.onDestroy()
    }

    // ---------- on board: mic off after paying ----------

    /** Called after a ride is paid. Turns the mic off until the passenger gets off. */
    fun goOnBoard(busId: String) {
        val store = Store(this)
        if (!store.micOffAfterPay) return
        autoResumedFor = null
        stopMic()
        AppState.onBoardBus = busId
        AppState.onBoardSince = SystemClock.elapsedRealtime()
        refreshNotification()
        OnBoardTriggers.start(this, store.resumeAfterMin)
    }

    /** Turns the mic back on. manual = the passenger said "I got off". */
    fun resumeListening(manual: Boolean) {
        val bus = AppState.onBoardBus ?: return
        AppState.onBoardBus = null
        autoResumedFor = if (manual) null else bus
        OnBoardTriggers.stop(this)
        BusGate.onMicRestart()
        startMic()
        refreshNotification()
    }

    @SuppressLint("MissingPermission")
    private fun refreshNotification() {
        try {
            NotificationManagerCompat.from(this).notify(Notifications.ID_SERVICE, Notifications.service(this, AppState.onBoardBus))
        } catch (e: SecurityException) {
            // notifications are off; the service keeps working
        }
    }

    // ---------- mic ----------

    private fun startMic() {
        if (listening) return
        listening = true
        silenceWarned = false
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bibo:listen").apply {
            acquire(6 * 60 * 60 * 1000L)
        }
        thread = Thread({ listenLoop() }, "bibo-listen").also { it.start() }
    }

    private fun stopMic() {
        listening = false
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
