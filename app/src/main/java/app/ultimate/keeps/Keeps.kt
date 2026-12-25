package app.ultimate.keeps

import android.content.Context
import app.ultimate.health.LiveHeart
import app.ultimate.launcher.NowReader
import app.ultimate.orb.DayReader
import app.ultimate.orb.Fresh
import app.ultimate.orb.OrbMedia
import app.ultimate.orb.OrbService
import app.ultimate.shift.ShiftKeeper
import app.ultimate.shift.Shifts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File

/** Your moments, in one file in the app's own storage with their sounds beside it. Nothing is ever kept unless you ask, and none of it leaves the phone. */
class Keeps internal constructor(private val c: Context, private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val _all = MutableStateFlow(load()); /** Newest first. */ val all: StateFlow<List<Keepsake>> = _all
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Keeps now. What the phone knows already goes in at once; the place follows when it is found. Null when it couldn't be written down, so nobody says it was. */
    fun save(note: String = ""): Keepsake? {
        val now = clock()
        // Two taps are one moment.
        _all.value.firstOrNull()?.takeIf { now - it.at in 0..2_500 }?.let { k -> return if (note.isBlank()) k else k.copy(note = note).also { change(k.at) { _ -> it } } }
        val k = Keepsake(now, note.trim().take(500), bpm = LiveHeart.bpm.value?.takeIf { now - it.second in 0..FRESH }?.first, song = OrbMedia.nowPlaying(c), moving = NowReader.moving(c), job = Shifts.get(c).now.value?.job)
        if (!put(listOf(k) + _all.value)) return null
        Fresh.did(c, "keep"); kept.tryEmit(k)
        scope.launch {
            val l = runCatching { ShiftKeeper.whereAmI(c) }.getOrNull() ?: return@launch
            val name = KeepTalk.named(_all.value, l.latitude, l.longitude) ?: Shifts.get(c).place?.takeIf { ShiftKeeper.near(l, it) == true }?.let { "Work" }
            change(k.at) { it.copy(lat = l.latitude, lon = l.longitude, place = it.place.ifBlank { name.orEmpty() }) }
        }
        return k
    }
    /** From a tile, the watch or a gesture, where there may be nobody to show it. */
    fun saveSeen(): Keepsake? = save().also { if (it == null || !OrbService.out(c) || DayReader.hushed(c)) runCatching { android.widget.Toast.makeText(c, if (it == null) LOST else "Moment saved", android.widget.Toast.LENGTH_SHORT).show() } }

    /** The watch measured your heart for the moment you just kept there. */
    fun heart(bpm: Int) { val k = _all.value.firstOrNull()?.takeIf { clock() - it.at < 60_000 && bpm in 25..240 } ?: return; change(k.at) { it.copy(bpm = bpm) } }

    @Synchronized fun change(at: Long, f: (Keepsake) -> Keepsake) { if (_all.value.any { it.at == at }) put(_all.value.map { if (it.at == at) f(it) else it }) }
    /** Its sound stays until [forget], so Undo brings all of it back. */
    @Synchronized fun remove(at: Long): Keepsake? { val k = _all.value.firstOrNull { it.at == at } ?: return null; put(_all.value - k); return k }
    @Synchronized fun restore(k: Keepsake) { if (_all.value.none { it.at == k.at }) put((_all.value + k).sortedByDescending { it.at }) }
    fun forget(at: Long) { if (_all.value.none { it.at == at }) sound(at).delete() }
    fun sound(at: Long) = File(File(file.parentFile, "keepsakes").apply { mkdirs() }, "$at.m4a")
    fun back(): Back? = KeepTalk.back(_all.value, clock(), java.time.ZoneId.systemDefault())

    /** What is shown is only ever what is written. */
    @Synchronized private fun put(l: List<Keepsake>): Boolean = runCatching { val tmp = File(file.path + ".tmp"); tmp.writeText(JSONArray().apply { l.forEach { put(it.json()) } }.toString()); check(tmp.renameTo(file)); _all.value = l }.isSuccess
    private fun load(): List<Keepsake> = if (!file.exists()) emptyList() else runCatching { JSONArray(file.readText()).let { a -> List(a.length()) { Keepsake.of(a.getJSONObject(it)) } } }
        // One that can't be read is set aside, never overwritten.
        .getOrElse { file.renameTo(File(file.path + ".unreadable")); emptyList() }

    companion object {
        const val LOST = "That couldn't be saved. Your phone may be out of space."
        /** The watch shares a reading every five minutes; an older one isn't from this moment. */
        const val FRESH = 5 * 60_000L + 30_000L
        /** Each one as it is kept, for the helper to catch. */
        val kept = MutableSharedFlow<Keepsake>(extraBufferCapacity = 4)
        @android.annotation.SuppressLint("StaticFieldLeak") // Only ever the application.
        @Volatile private var one: Keeps? = null
        fun get(c: Context): Keeps = one?.takeIf { it.c === c.applicationContext } ?: synchronized(this) { one?.takeIf { it.c === c.applicationContext } ?: Keeps(c.applicationContext, File(c.applicationContext.filesDir, "keepsakes.json")).also { one = it } }
    }
}
