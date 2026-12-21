package app.ultimate.moments

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Keeps [MomentMemory] in a private file on the phone: which moments you used or put away, never what was in them. */
class MomentStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("moments", Context.MODE_PRIVATE)
    private val _memory = MutableStateFlow(read())
    val memory: StateFlow<MomentMemory> = _memory

    /** Puts [m] away. True when that was one too many and its kind now rests. */
    fun dismiss(m: Moment, now: Long = System.currentTimeMillis()): Boolean {
        val before = _memory.value.resting(m.kind, now)
        save(_memory.value.dismissed(m, now))
        return !before && _memory.value.resting(m.kind, now)
    }

    fun use(m: Moment, finish: Boolean) = save(_memory.value.used(m, finish))
    fun wake() = save(_memory.value.awake())

    private fun save(n: MomentMemory) {
        _memory.value = n
        prefs.edit().clear().putString("done", n.done.joinToString("\n")).also { e ->
            n.streak.forEach { (k, v) -> e.putInt("streak.${k.name}", v) }
            n.restUntil.forEach { (k, v) -> e.putLong("rest.${k.name}", v) }
        }.apply()
    }

    private fun read() = MomentMemory(
        prefs.getString("done", "").orEmpty().lines().filter { it.isNotBlank() },
        MomentKind.entries.mapNotNull { k -> prefs.getInt("streak.${k.name}", 0).takeIf { it > 0 }?.let { k to it } }.toMap(),
        MomentKind.entries.mapNotNull { k -> prefs.getLong("rest.${k.name}", 0).takeIf { it > 0 }?.let { k to it } }.toMap(),
    )
}
