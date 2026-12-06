package uz.bibo.demo

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

data class BusReading(
    val busId: String,
    val levelDb: Double,
    val refDb: Double,
    val snrDb: Double,
    val hit: Boolean,
    val hitRatio: Double,
    val detected: Boolean,
)

/** Goertzel tone detector: one bus frequency plus two reference frequencies per bus, over a sliding window. */
class ToneDetector(private val buses: List<Bus>) {
    private val n = DetectionConfig.BLOCK_SIZE
    private val windowBlocks = DetectionConfig.WINDOW_BLOCKS
    private val hann = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
    private val samples = DoubleArray(n)
    private val coeffs = buses.map {
        doubleArrayOf(
            coeff(it.freqHz),
            coeff(it.freqHz - DetectionConfig.REF_OFFSET_HZ),
            coeff(it.freqHz + DetectionConfig.REF_OFFSET_HZ),
        )
    }
    private val history = buses.map { BooleanArray(windowBlocks) }
    private val hitCounts = IntArray(buses.size)
    private var pos = 0

    private fun coeff(freq: Double) = 2 * cos(2 * PI * freq / DetectionConfig.SAMPLE_RATE)

    fun process(block: ShortArray): List<BusReading> {
        for (i in 0 until n) samples[i] = block[i] / 32768.0 * hann[i]
        val out = buses.mapIndexed { b, bus ->
            val c = coeffs[b]
            val levelDb = toDb(power(c[0]))
            val refDb = toDb((power(c[1]) + power(c[2])) / 2)
            val snr = levelDb - refDb
            val hit = snr >= DetectionConfig.MIN_SNR_DB && levelDb >= DetectionConfig.MIN_LEVEL_DBFS
            val h = history[b]
            if (h[pos]) hitCounts[b]--
            h[pos] = hit
            if (hit) hitCounts[b]++
            val ratio = hitCounts[b].toDouble() / windowBlocks
            BusReading(bus.id, levelDb, refDb, snr, hit, ratio, ratio >= DetectionConfig.DETECT_RATIO)
        }
        pos = (pos + 1) % windowBlocks
        return out
    }

    private fun power(coeff: Double): Double {
        var s1 = 0.0
        var s2 = 0.0
        for (x in samples) {
            val s0 = x + coeff * s1 - s2
            s2 = s1
            s1 = s0
        }
        return s1 * s1 + s2 * s2 - coeff * s1 * s2
    }

    /** A full-scale sine reads 0 dB (the Hann window halves the peak, so |X| = A * N / 4). */
    private fun toDb(power: Double): Double {
        val amplitude = 4 * sqrt(max(power, 0.0)) / n
        return 20 * log10(amplitude + 1e-12)
    }
}
