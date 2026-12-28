package app.ultimate.drive

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Drive mode's settings, kept on the phone. */
data class DriveSettings(
    /** Your car's Bluetooth: address to name. Driving is noticed when one of these connects. */
    val cars: Map<String, String> = emptyMap(),
    val whenDriving: WhenDriving = WhenDriving.Ask,
    val dashStart: DashStart = DashStart.Ask,
    /** Sound in the dash cam's video: off unless you turn it on (recording passengers can need their consent). */
    val sound: Boolean = false,
    val limitGb: Int = 4,
    val fullHd: Boolean = true,
    /** Time, speed and place burned into the video. */
    val stamp: Boolean = true,
    val home: String = "",
    val work: String = "",
    val nav: NavApp = NavApp.Maps,
    val mph: Boolean = true,
    /** Do Not Disturb while Drive mode is open (needs Android's permission for it). */
    val quiet: Boolean = false,
    val recent: List<String> = emptyList(),
    /** Road watch: while the dash cam records, find the car ahead, people and bikes, on the phone. */
    val watch: Boolean = true,
    val warnClose: Boolean = true,
    val warnBrake: Boolean = true,
    val warnMoved: Boolean = true,
    /** Say warnings out loud (like a navigation prompt) after the tone. */
    val speak: Boolean = true,
    /** Draw what road watch sees (boxes, the distance to the car ahead) into the video. */
    val boxes: Boolean = false,
    /** Road watch ignores everything below this line (your bonnet and dashboard), as a fraction down the picture. */
    val hoodLine: Float = RoadFilter.DEFAULT_HOOD_LINE,
    /** Keep the clip when a braking warning goes off. */
    val keepNearMiss: Boolean = true,
    /** Say when the light you are waiting at turns green. */
    val warnGreen: Boolean = true,
    /** Reads speed limits, stop signs and words on the road (Ultimate+). */
    val signs: Boolean = true,
    /** Notices when you've parked and finishes the drive. */
    val parkSense: Boolean = true,
    /** Keep a summary of each drive (distance, time, hard brakes, route) on the phone. */
    val trips: Boolean = true,
    /** Keep which Wi-Fi networks a drive passed and where, not only how many. Off until you ask for it. */
    val wifiList: Boolean = false,
    /** Log the route and speed whenever Drive opens, without video. */
    val autoTrip: Boolean = false,
    val cabinReminder: Boolean = false,
    /** A small "Seat belt on?" at the start of each drive, gone with a tap or a swipe. */
    val beltNudge: Boolean = true,
    /** Experiment: the front camera looks for a belt strap while the reminder shows (only on phones that run both cameras at once). */
    val beltCam: Boolean = false,
    /** The front camera watches that the driver's eyes stay open while the dash cam runs. Off until you turn it on. */
    val awake: Boolean = false,
)

/** A clip kept from the dash cam (a bump, a sudden stop, or you tapped Keep): saved to the gallery, in Movies/Ultimate Dash Cam. */
data class KeptClip(val uri: String, val atMs: Long, val bytes: Long, val why: String)

/** Where Drive mode's settings and kept clips live, and what the dash cam is doing right now. */
class DriveStore private constructor(context: Context) {
    private val app = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences("drive", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<DriveSettings> = _settings

    private val _kept = MutableStateFlow(readKept())
    val kept: StateFlow<List<KeptClip>> = _kept

    fun update(f: (DriveSettings) -> DriveSettings) {
        val s = f(_settings.value); _settings.value = s
        prefs.edit()
            .putString("cars", s.cars.entries.joinToString("\n") { "${it.key}\t${it.value.replace('\n', ' ').replace('\t', ' ')}" })
            .putString("when", s.whenDriving.name).putString("dash", s.dashStart.name).putBoolean("sound", s.sound).putInt("limit", s.limitGb)
            .putBoolean("fhd", s.fullHd).putBoolean("stamp", s.stamp).putString("home", s.home).putString("work", s.work).putString("nav", s.nav.name)
            .putBoolean("mph", s.mph).putBoolean("quiet", s.quiet).putString("recent", s.recent.joinToString("\n"))
            .putBoolean("watch", s.watch).putBoolean("wClose", s.warnClose).putBoolean("wBrake", s.warnBrake).putBoolean("wMoved", s.warnMoved)
            .putBoolean("speak", s.speak).putBoolean("boxes", s.boxes).putBoolean("keepNear", s.keepNearMiss).putFloat("hood", s.hoodLine)
            .putBoolean("wGreen", s.warnGreen).putBoolean("signs", s.signs).putBoolean("parkSense", s.parkSense).putBoolean("trips", s.trips).putBoolean("wifiList", s.wifiList).putBoolean("autoTrip", s.autoTrip).putBoolean("cabinReminder", s.cabinReminder).putBoolean("belt", s.beltNudge).putBoolean("beltCam", s.beltCam).putBoolean("awake", s.awake).apply()
    }

    private fun read(): DriveSettings {
        val d = DriveSettings(mph = DriveText.milesHere(java.util.Locale.getDefault().country))
        if (!prefs.contains("when")) return d
        return DriveSettings(
            cars = prefs.getString("cars", "").orEmpty().lines().mapNotNull { l -> l.split('\t').takeIf { it.size == 2 && it[0].isNotBlank() }?.let { it[0] to it[1] } }.toMap(),
            whenDriving = runCatching { WhenDriving.valueOf(prefs.getString("when", "")!!) }.getOrDefault(d.whenDriving),
            dashStart = runCatching { DashStart.valueOf(prefs.getString("dash", "")!!) }.getOrDefault(d.dashStart),
            sound = prefs.getBoolean("sound", false), limitGb = prefs.getInt("limit", 4).coerceIn(1, 64), fullHd = prefs.getBoolean("fhd", true),
            stamp = prefs.getBoolean("stamp", true), home = prefs.getString("home", "").orEmpty(), work = prefs.getString("work", "").orEmpty(),
            nav = runCatching { NavApp.valueOf(prefs.getString("nav", "")!!) }.getOrDefault(NavApp.Maps), mph = prefs.getBoolean("mph", d.mph),
            quiet = prefs.getBoolean("quiet", false), recent = prefs.getString("recent", "").orEmpty().lines().filter { it.isNotBlank() },
            watch = prefs.getBoolean("watch", true), warnClose = prefs.getBoolean("wClose", true), warnBrake = prefs.getBoolean("wBrake", true),
            warnMoved = prefs.getBoolean("wMoved", true), speak = prefs.getBoolean("speak", true), boxes = prefs.getBoolean("boxes", false), hoodLine = prefs.getFloat("hood", RoadFilter.DEFAULT_HOOD_LINE).coerceIn(0.45f, 0.95f),
            keepNearMiss = prefs.getBoolean("keepNear", true), warnGreen = prefs.getBoolean("wGreen", true), signs = prefs.getBoolean("signs", true), parkSense = prefs.getBoolean("parkSense", true), trips = prefs.getBoolean("trips", true), wifiList = prefs.getBoolean("wifiList", false), autoTrip = prefs.getBoolean("autoTrip", false), cabinReminder = prefs.getBoolean("cabinReminder",false), beltNudge = prefs.getBoolean("belt", true), beltCam = prefs.getBoolean("beltCam", false), awake = prefs.getBoolean("awake", false),
        )
    }

    fun addKept(c: KeptClip) { val l = listOf(c) + _kept.value.filter { it.uri != c.uri }; _kept.value = l; saveKept(l) }
    fun removeKept(uri: String) { val l = _kept.value.filter { it.uri != uri }; _kept.value = l; saveKept(l) }
    private fun saveKept(l: List<KeptClip>) = prefs.edit().putString("kept", l.joinToString("\n") { "${it.uri}\t${it.atMs}\t${it.bytes}\t${it.why}" }).apply()
    private fun readKept(): List<KeptClip> = prefs.getString("kept", "").orEmpty().lines().mapNotNull { l ->
        val f = l.split('\t'); if (f.size < 4) null else KeptClip(f[0], f[1].toLongOrNull() ?: return@mapNotNull null, f[2].toLongOrNull() ?: 0, f[3])
    }

    // Trips: one line each in a private file, newest first, the last 200 kept.
    private val tripFile = java.io.File(context.applicationContext.filesDir, "trips.txt")
    private val _trips = MutableStateFlow(runCatching { tripFile.readLines().mapNotNull(Trip::decode) }.getOrDefault(emptyList()))
    val trips: StateFlow<List<Trip>> = _trips

    @Synchronized fun addTrip(t: Trip) { _trips.value.drop(199).forEach { ReviewLog.file(app,it.startMs).delete() }; val l = (listOf(t) + _trips.value).take(200); _trips.value = l; saveTrips(l) }
    @Synchronized fun removeTrip(startMs: Long) { ReviewLog.file(app,startMs).delete(); _trips.value.firstOrNull { it.startMs == startMs }?.let { RoadStore.forget(app, it.startMs, it.endMs) }; val l = _trips.value.filter { it.startMs != startMs }; _trips.value = l; saveTrips(l) }
    @Synchronized fun clearTrips() { java.io.File(app.noBackupFilesDir,"drive-review").deleteRecursively(); RoadStore.clear(app); _trips.value = emptyList(); saveTrips(emptyList()) }
    private fun saveTrips(l: List<Trip>) { runCatching { tripFile.writeText(l.joinToString("\n") { it.encode() }) } }

    companion object {
        @Volatile private var one: DriveStore? = null
        fun get(context: Context): DriveStore = one ?: synchronized(this) { one ?: DriveStore(context).also { one = it } }
    }
}

/** What the dash cam is doing, for Drive mode and the notification. */
data class DashState(
    val recording: Boolean = false,
    val clipStartMs: Long = 0,
    val startedMs: Long = 0,
    val loopBytes: Long = 0,
    val loopClips: Int = 0,
    val sound: Boolean = false,
    val keptJustNow: String? = null,
    val error: String? = null,
    val progressMs: Long = 0,
    val clipBytes: Long = 0,
    val recordedMs: Long = 0,
    val listening: Boolean = false,
    val cabinMessage: String? = null,
)

/**
 * What road watch sees right now. [available] is null while it gets ready, false when this phone (or camera) can't run it,
 * with [why]. The counts are this recording's warnings.
 */
data class RoadState(
    val on: Boolean = false,
    val available: Boolean? = null,
    val why: String? = null,
    val frames: Int = 0,
    val view: RoadView? = null,
    val alert: RoadAlert? = null,
    val alertAtMs: Long = 0,
    val tooClose: Int = 0,
    val brakes: Int = 0,
    val moved: Int = 0,
    val fovDeg: Double? = null,
    /** The light ahead (null when none is clear) and whether a stop sign is in view. */
    val light: LightState? = null,
    val stopSign: Boolean = false,
    val greens: Int = 0,
    val dark: Boolean = false,
    val hints: List<Seen> = emptyList(),
    /** The speed limit you're under and the last sign read. */
    val signs: SignsNow = SignsNow(),
    /** The phone moved in its holder: warnings wait until it's steady. */
    val slipped: Boolean = false,
)

object DashCam {
    val state = MutableStateFlow(DashState())
    val road = MutableStateFlow(RoadState())
    /** The newest small frame from the dash cam, for the live view in Drive mode (in memory only). */
    val frame = MutableStateFlow<android.graphics.Bitmap?>(null)
    /** Whether the dash cam was started by Drive noticing a drive (so it may stop itself when the drive ends). */
    @Volatile var startedByDrive = false
    /** The front camera belt check: whether it's running and what it last saw. */
    val belt = MutableStateFlow(BeltCam())
    /** Set by Drive mode while the seat belt reminder is on screen; the front camera only looks then. */
    @Volatile var beltWanted = false
    /** Whether the front camera watches your eyes, and what it can tell. */
    val awake = MutableStateFlow(AwakeCam())
    /** Until then it also watches while the car stands, so you can try it parked. */
    @Volatile var awakeTry = 0L
}

/** [available] is null until the dash cam has tried both cameras; [why] says why not. */
data class AwakeCam(val available: Boolean? = null, val state: Awake.State = Awake.State.Waiting, val why: String = "")

/** [available] is null until the dash cam has tried both cameras; [why] says why not, or what's in the way of a look. */
data class BeltCam(val available: Boolean? = null, val look: BeltStrap.Look = BeltStrap.Look.CantTell, val why: String = "")

