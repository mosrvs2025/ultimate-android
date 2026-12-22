package app.ultimate.timeline

import app.ultimate.UltimateApp
import app.ultimate.drive.RoadStore
import app.ultimate.health.HealthReader

/** The records only the deeper findings need: health days you allowed (never while You is locked) and the drives kept on this phone. */
object DeepReader {
    suspend fun find(app: UltimateApp, all: List<Moment>, now: Long, days: Int = 30): List<Deep> {
        val health = runCatching {
            if (app.youLock.locked || !HealthReader.available(app)) emptyList()
            else HealthReader.readable(app).let { k -> if (k.isEmpty()) emptyList() else HealthReader.days(app, k, days + 1, HealthReader.allowed(app)) }
        }.getOrDefault(emptyList())
        return DeepFindings.find(all, health, RoadStore.trips(app), now, days, RoadStore.mph(app))
    }
}
