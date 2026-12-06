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
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Foreground service that listens for bus tones. Never records or saves audio: each block is analysed and dropped. */
class BiboService : Service() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var listening = false
    private var thread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var blockCount = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifications.ensureChannels(this)
        try {
            val type = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            ServiceCompat.startForeground(this, Notifications.ID_SERVICE, Notifications.service(this), type)
        } catch (e: Exception) {
            AppState.error = "Couldn't start listening: ${e.message}"
            stopSelf()
            return START_NOT_STICKY
        }
        if (!listening) {
            listening = true
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bibo:listen").apply {
                acquire(6 * 60 * 60 * 1000L)
            }
            thread = Thread({ listenLoop() }, "bibo-listen").also { it.start() }
            AppState.running = true
            AppState.error = null
        }
        // Not sticky: a microphone service restarted in the background would hear only silence.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        listening = false
        thread?.join(1000)
        thread = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        AppState.running = false
        AppState.readings = emptyList()
        super.onDestroy()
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
            val bus = BusGate.update(r, now)
            if (bus != null) Payments.onBusDetected(this, bus)
        }
        if (blockCount++ % 4 == 0) AppState.readings = readings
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
}
