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
)

/** A clip kept from the dash cam (a bump, a sudden stop, or you tapped Keep): saved to the gallery, in Movies/Ultimate Dash Cam. */
data class KeptClip(val uri: String, val atMs: Long, val bytes: Long, val why: String)

/** Where Drive mode's settings and kept clips live, and what the dash cam is doing right now. */
class DriveStore private constructor(context: Context) {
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
            .putBoolean("mph", s.mph).putBoolean("quiet", s.quiet).putString("recent", s.recent.joinToString("\n")).apply()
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
        )
    }

    fun addKept(c: KeptClip) { val l = listOf(c) + _kept.value.filter { it.uri != c.uri }; _kept.value = l; saveKept(l) }
    fun removeKept(uri: String) { val l = _kept.value.filter { it.uri != uri }; _kept.value = l; saveKept(l) }
    private fun saveKept(l: List<KeptClip>) = prefs.edit().putString("kept", l.joinToString("\n") { "${it.uri}\t${it.atMs}\t${it.bytes}\t${it.why}" }).apply()
    private fun readKept(): List<KeptClip> = prefs.getString("kept", "").orEmpty().lines().mapNotNull { l ->
        val f = l.split('\t'); if (f.size < 4) null else KeptClip(f[0], f[1].toLongOrNull() ?: return@mapNotNull null, f[2].toLongOrNull() ?: 0, f[3])
    }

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
)

object DashCam {
    val state = MutableStateFlow(DashState())
    /** Whether the dash cam was started by Drive noticing a drive (so it may stop itself when the drive ends). */
    @Volatile var startedByDrive = false
}
