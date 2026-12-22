package app.ultimate.drive

internal class SharedTrip(val startMs: Long) {
    val events = ArrayList<RoadEvent>()
    /** The Wi-Fi the dash cam placed, when that list is on. */
    @Volatile var spots: List<WifiSpot> = emptyList()
    var radio: RoadSignals? = null
        private set
    private val log = TripLog(startMs) { if (events.size<2000) events.add(it) }
    private val owners = mutableSetOf<Boolean>()
    private var lastNs = -1L
    private var close = 0
    private var brakes = 0
    private var reds = 0
    private var signs = 0
    private var finished = false
    fun join(camera: Boolean) { check(!finished); owners.add(camera) }
    fun fix(ns: Long, point: TripPoint) {
        if (finished || owners.isEmpty() || ns<=lastNs || point.atMs<startMs) return
        lastNs=ns
        log.add(point)
    }
    fun leave(camera: Boolean, endMs: Long, tooClose: Int=0, warnings: Int=0, red: Int=0,
              stopSigns: Int=0, extra: List<RoadEvent> = emptyList(), signals: RoadSignals?=null): Trip? {
        if (!owners.remove(camera)) return null
        close+=tooClose
        brakes+=warnings
        reds+=red
        signs+=stopSigns
        events.addAll(extra.take((2000-events.size).coerceAtLeast(0)))
        if (signals!=null) radio=signals
        if (owners.isNotEmpty()) return null
        finished=true
        return log.finish(endMs,close,brakes,reds,signs)
    }
}
