package uz.bibo.demo

data class Bus(val id: String, val route: String, val freqHz: Double)

object Buses {
    val all = listOf(
        Bus("67", "Chilanzar → Novza", 18_500.0),
        Bus("11", "Novza → Chorsu", 19_000.0),
    )

    fun byId(id: String?): Bus? = all.firstOrNull { it.id == id }
}
