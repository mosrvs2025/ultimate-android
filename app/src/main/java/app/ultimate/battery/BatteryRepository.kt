package app.ultimate.battery

import android.content.Context
import app.ultimate.tune.BatterySample
import app.ultimate.tune.TuneCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Where the log's text lives: a file on the phone, or memory in tests. */
interface SampleStore {
    fun read(): String?
    fun write(text: String)
}

/** Writes through a temporary file and a rename, so a crash mid-write never leaves half a log. */
class FileSampleStore(private val file: File) : SampleStore {
    override fun read(): String? = runCatching { if (file.exists()) file.readText() else null }.getOrNull()
    override fun write(text: String) {
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(file)) { file.writeText(text); tmp.delete() }
        }
    }
}

/**
 * The one battery sample store shared by Tune, Timeline and the Home battery card (7 days, at most 3000 samples, one per
 * 5 minutes except charging/boot changes; see [BatteryLog]). Thread-safe; reads are served from memory after the first.
 * Nothing leaves the phone.
 */
class BatteryRepository(private val store: SampleStore, private val legacy: () -> List<BatterySample> = { emptyList() }) {
    private val lock = Any()
    private var cache: List<BatterySample>? = null
    private val _revision = MutableStateFlow(0)
    /** Bumps every time a sample is kept, so screens can re-read. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun loaded(): List<BatterySample> {
        cache?.let { return it }
        val raw = store.read()
        // First run after the upgrade: carry over Tune's older samples (no boot counter, so they never bridge a new boot).
        val list = if (raw == null) legacy().filter { it.levelPct in 0..100 && it.atMs > 0 }.sortedBy { it.atMs }
            .let { BatteryLog.trim(it, it.maxOfOrNull { s -> s.atMs } ?: 0L) }
            .also { if (it.isNotEmpty()) store.write(BatteryLog.encode(it)) }
        else BatteryLog.decode(raw)
        cache = list
        return list
    }

    fun samples(): List<BatterySample> = synchronized(lock) { loaded() }

    /** Samples at or after [fromMs]. */
    fun since(fromMs: Long): List<BatterySample> = samples().filter { it.atMs >= fromMs }

    fun latest(): BatterySample? = samples().lastOrNull()

    /** Offers [sample] to the log; only an accepted sample is written. */
    fun record(sample: BatterySample): BatteryLog.Decision = synchronized(lock) {
        val (next, decision) = BatteryLog.append(loaded(), sample)
        if (decision == BatteryLog.Decision.Accepted) {
            cache = next
            store.write(BatteryLog.encode(next))
            _revision.value = _revision.value + 1
        }
        decision
    }

    /** Forgets every sample (used by tests and by a future "clear battery history" action). */
    fun clear() = synchronized(lock) { cache = emptyList(); store.write("[]"); _revision.value = _revision.value + 1 }

    companion object {
        @Volatile private var shared: BatteryRepository? = null

        /** The process-wide repository, stored in `files/battery_samples.json`. */
        fun get(context: Context): BatteryRepository = shared ?: synchronized(this) {
            shared ?: run {
                val app = context.applicationContext
                BatteryRepository(FileSampleStore(File(app.filesDir, "battery_samples.json"))) {
                    TuneCodec.decodeSamples(app.getSharedPreferences("tune", Context.MODE_PRIVATE).getString("samples", "[]") ?: "[]")
                }.also { shared = it }
            }
        }

        /** Tests only: forget the process-wide instance so the next [get] reads from disk again. */
        internal fun resetForTests() { shared = null }
    }
}
