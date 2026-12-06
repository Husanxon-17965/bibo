package uz.bibo.demo

data class Quote(
    val fare: Int,
    val total: Int,
    val tier: Int,
    val dayPass: Boolean,
    val covered: Boolean,
    val allowed: Boolean,
)

/** Fare rules: 2,500 / 1,500 within 60 min / 3rd and 4th free, day pass, companions, Uzum credit. */
object Fares {
    const val FULL = 2_500
    const val TRANSFER = 1_500
    const val DAY_PASS = 11_500
    const val CREDIT_LIMIT = -5_000
    const val WINDOW_MS = 60 * 60 * 1000L

    /** The full-fare ride that opened the current 60-minute window, if any. */
    fun windowStart(rides: List<Ride>, now: Long): Ride? = rides
        .filter { !it.refunded && !it.dayPass && it.tier == 0 && now - it.time in 0 until WINDOW_MS }
        .maxByOrNull { it.time }

    /** 0 = full fare, 1 = transfer, 2 or 3 = free. */
    fun nextTier(rides: List<Ride>, now: Long): Int {
        val start = windowStart(rides, now) ?: return 0
        val count = rides.count { !it.refunded && !it.dayPass && it.time >= start.time }
        return if (count <= 3) count else 0
    }

    fun fareForTier(tier: Int) = when (tier) {
        0 -> FULL
        1 -> TRANSFER
        else -> 0
    }

    fun hasDayPass(dayPassDate: String?, now: Long) = dayPassDate == dayKey(now)

    fun quote(rides: List<Ride>, balance: Int, companions: Int, dayPassDate: String?, now: Long): Quote {
        val dayPass = hasDayPass(dayPassDate, now)
        val tier = if (dayPass) 0 else nextTier(rides, now)
        val fare = if (dayPass) 0 else fareForTier(tier)
        val total = fare * (1 + companions)
        val after = balance - total
        return Quote(
            fare = fare,
            total = total,
            tier = tier,
            dayPass = dayPass,
            covered = total > 0 && after < 0,
            allowed = total == 0 || after >= CREDIT_LIMIT,
        )
    }

    /** "Next bus before 09:42 costs 1,500 UZS", or null when no discount is coming. */
    fun nextHint(rides: List<Ride>, dayPassDate: String?, now: Long): String? {
        if (hasDayPass(dayPassDate, now)) return "Day pass active. Every ride today is free."
        val start = windowStart(rides, now) ?: return null
        val until = clock(start.time + WINDOW_MS)
        return when (nextTier(rides, now)) {
            1 -> "Next bus before $until costs ${uzs(TRANSFER)}"
            2, 3 -> "Next bus before $until is free"
            else -> null
        }
    }
}
