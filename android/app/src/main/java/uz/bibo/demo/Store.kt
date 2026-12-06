package uz.bibo.demo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Ride(
    val id: String,
    val busId: String,
    val route: String,
    val time: Long,
    val fare: Int,
    val companions: Int,
    val total: Int,
    val tier: Int,
    val dayPass: Boolean,
    val covered: Boolean,
    val refunded: Boolean,
) {
    fun labels(): List<String> = buildList {
        if (dayPass) {
            add("Day pass")
        } else {
            when (tier) {
                1 -> add("Transfer discount applied")
                2, 3 -> add("Free transfer")
            }
        }
        if (companions > 0) add("Companion ×$companions")
        if (covered) add("Uzum covered")
        if (refunded) add("Refunded")
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("busId", busId).put("route", route).put("time", time)
        .put("fare", fare).put("companions", companions).put("total", total).put("tier", tier)
        .put("dayPass", dayPass).put("covered", covered).put("refunded", refunded)

    companion object {
        fun fromJson(o: JSONObject) = Ride(
            id = o.getString("id"),
            busId = o.getString("busId"),
            route = o.optString("route"),
            time = o.getLong("time"),
            fare = o.getInt("fare"),
            companions = o.optInt("companions"),
            total = o.getInt("total"),
            tier = o.optInt("tier"),
            dayPass = o.optBoolean("dayPass"),
            covered = o.optBoolean("covered"),
            refunded = o.optBoolean("refunded"),
        )
    }
}

/** All demo data lives here, on the phone. No real money. */
class Store(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("bibo", Context.MODE_PRIVATE)

    var balance: Int
        get() = p.getInt("balance", 48_000)
        set(v) = p.edit().putInt("balance", v).apply()

    var companions: Int
        get() = p.getInt("companions", 0)
        set(v) = p.edit().putInt("companions", v).apply()

    var autoPay: Boolean
        get() = p.getBoolean("autoPay", false)
        set(v) = p.edit().putBoolean("autoPay", v).apply()

    /** 20, 120, or 0 for never. */
    var autoConfirmSec: Int
        get() = p.getInt("autoConfirmSec", 120)
        set(v) = p.edit().putInt("autoConfirmSec", v).apply()

    var dayPassDate: String?
        get() = p.getString("dayPassDate", null)
        set(v) = p.edit().putString("dayPassDate", v).apply()

    var onboarded: Boolean
        get() = p.getBoolean("onboarded", false)
        set(v) = p.edit().putBoolean("onboarded", v).apply()

    var name: String
        get() = p.getString("name", "") ?: ""
        set(v) = p.edit().putString("name", v).apply()

    /** 9 digits after +998. */
    var phone: String
        get() = p.getString("phone", "") ?: ""
        set(v) = p.edit().putString("phone", v).apply()

    /** Only the last 4 digits of the demo card are ever stored. */
    var cardLast4: String
        get() = p.getString("cardLast4", "") ?: ""
        set(v) = p.edit().putString("cardLast4", v).apply()

    var cardExpiry: String
        get() = p.getString("cardExpiry", "") ?: ""
        set(v) = p.edit().putString("cardExpiry", v).apply()

    var cardName: String
        get() = p.getString("cardName", "") ?: ""
        set(v) = p.edit().putString("cardName", v).apply()

    /** Turn the mic off after paying, until the passenger gets off. */
    var micOffAfterPay: Boolean
        get() = p.getBoolean("micOffAfterPay", true)
        set(v) = p.edit().putBoolean("micOffAfterPay", v).apply()

    /** Fallback: turn the mic back on after this many minutes if we can't tell the passenger got off. */
    var resumeAfterMin: Int
        get() = p.getInt("resumeAfterMin", 30)
        set(v) = p.edit().putInt("resumeAfterMin", v).apply()

    /** Listen only near bus stops (GPS). False = always listen. */
    var stopMode: Boolean
        get() = p.getBoolean("stopMode", true)
        set(v) = p.edit().putBoolean("stopMode", v).apply()

    /** Also use GPS bus stops (uses location on the phone). */
    var smartStops: Boolean
        get() = p.getBoolean("smartStops", false)
        set(v) = p.edit().putBoolean("smartStops", v).apply()

    fun customStops(): List<Stop> {
        val arr = JSONArray(p.getString("customStops", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Stop(o.getString("name"), o.getDouble("lat"), o.getDouble("lng"))
        }
    }

    fun saveCustomStops(stops: List<Stop>) {
        val arr = JSONArray()
        stops.forEach { arr.put(JSONObject().put("name", it.name).put("lat", it.lat).put("lng", it.lng)) }
        p.edit().putString("customStops", arr.toString()).apply()
    }

    /** Demo only: "real" GPS, pretend "stop" (at the bus stop) or "away" (2 km away). */
    var demoLocation: String
        get() = p.getString("demoLocation", "real") ?: "real"
        set(v) = p.edit().putString("demoLocation", v).apply()

    var biboOn: Boolean
        get() = p.getBoolean("biboOn", false)
        set(v) = p.edit().putBoolean("biboOn", v).apply()

    fun rides(): List<Ride> {
        val arr = JSONArray(p.getString("rides", "[]"))
        return (0 until arr.length()).map { Ride.fromJson(arr.getJSONObject(it)) }
    }

    fun saveRides(rides: List<Ride>) {
        val arr = JSONArray()
        rides.forEach { arr.put(it.toJson()) }
        p.edit().putString("rides", arr.toString()).apply()
    }

    /** Detection time of the ride waiting for confirmation on this bus, or 0. */
    fun pendingAt(busId: String): Long = p.getLong("pending_$busId", 0L)

    fun setPending(busId: String, at: Long) {
        p.edit().putLong("pending_$busId", at).apply()
    }

    fun clearPending(busId: String) {
        p.edit().remove("pending_$busId").apply()
    }

    fun clearAll() {
        p.edit().clear().apply()
    }
}
