package uz.bibo.demo

import kotlin.math.ceil

/** Every detection threshold in one place, so we can tune on site. */
object DetectionConfig {
    const val SAMPLE_RATE = 48_000
    const val BLOCK_SIZE = 2_048

    /** Reference frequencies sit this far either side of each bus frequency. */
    const val REF_OFFSET_HZ = 400.0

    /** A block "hits" when the bus tone is this many dB above the reference average (10 dB = 10x power). */
    const val MIN_SNR_DB = 10.0

    /** ...and the tone itself is at least this loud (dB relative to a full-scale sine). */
    const val MIN_LEVEL_DBFS = -95.0

    /** A bus is detected when this share of blocks hit over the window. */
    const val WINDOW_SECONDS = 2.0
    const val DETECT_RATIO = 0.8

    /** Above this share of hits the tone counts as "still playing" (for the 60 s silence rule). */
    const val HEARD_RATIO = 0.3

    /** After a ride is paid or declined, ignore that bus until its tone has been silent this long. */
    const val SILENCE_TO_REARM_MS = 60_000L

    /** After paying, ignore "walking" / "left vehicle" for this long (walking to a seat). */
    const val MIN_ON_BOARD_MS = 2 * 60_000L

    /** Mic off mode: a short check (a little over one detection window) every 10 seconds. */
    const val CHECK_EVERY_MS = 10_000L
    val CHECK_BLOCKS: Int get() = WINDOW_BLOCKS + 4
    val CHECK_MS: Long get() = CHECK_BLOCKS * BLOCK_SIZE * 1000L / SAMPLE_RATE

    /** On board: at a stop and our bus silent this long means we got off. */
    const val GOT_OFF_SILENCE_MS = 15_000L

    val WINDOW_BLOCKS: Int = ceil(WINDOW_SECONDS * SAMPLE_RATE / BLOCK_SIZE).toInt()
}
