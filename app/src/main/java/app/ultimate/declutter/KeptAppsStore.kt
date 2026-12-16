package app.ultimate.declutter

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Remembers apps the user swiped Keep on, persisted immediately and atomically to `declutter_kept.json`.
 * Entries stay active for 90 days ([KeptRules.EXPIRY_DAYS]) and can be removed any time from the Kept list.
 *
 * Writes are synchronous and guarded by [ioLock] (atomic temp-file + rename) rather than tied to a
 * composable's coroutine scope, so a Keep or Undo survives immediate back-navigation or process kill.
 */
class KeptAppsStore internal constructor(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "declutter_kept.json"))

    private val ioLock = Any()
    private val _records = MutableStateFlow(load())
    val records: StateFlow<Map<String, KeptRecord>> = _records.asStateFlow()

    fun keepDurable(packageName: String, label: String, now: Long = System.currentTimeMillis()) =
        restoreDurable(KeptRecord(packageName, label, now))

    fun restoreDurable(record: KeptRecord) = update { it + (record.packageName to record) }

    fun unkeepDurable(packageName: String) = update { it - packageName }

    fun clearDurable() = update { emptyMap() }

    fun pruneExpiredDurable(now: Long = System.currentTimeMillis()) = update { KeptRules.active(it, now) }

    // Publish only after the rename succeeds. A failed write leaves the previous list intact.
    private fun update(change: (Map<String, KeptRecord>) -> Map<String, KeptRecord>): Boolean =
        synchronized(ioLock) {
            val next = change(_records.value)
            if (next == _records.value) return@synchronized true
            if (!persistSyncLocked(next)) return@synchronized false
            _records.value = next
            true
        }

    suspend fun keep(packageName: String, label: String, now: Long = System.currentTimeMillis()) {
        withContext(NonCancellable + Dispatchers.IO) { keepDurable(packageName, label, now) }
    }

    suspend fun restore(record: KeptRecord) {
        withContext(NonCancellable + Dispatchers.IO) { restoreDurable(record) }
    }

    suspend fun unkeep(packageName: String) {
        withContext(NonCancellable + Dispatchers.IO) { unkeepDurable(packageName) }
    }

    suspend fun clear() {
        withContext(NonCancellable + Dispatchers.IO) { clearDurable() }
    }

    suspend fun pruneExpired(now: Long = System.currentTimeMillis()) {
        withContext(NonCancellable + Dispatchers.IO) { pruneExpiredDurable(now) }
    }

    private fun persistSyncLocked(snapshot: Map<String, KeptRecord>): Boolean {
        val list = snapshot.values.sortedByDescending { it.keptAt }
        val payload = JSONArray().apply {
            list.forEach { r ->
                put(JSONObject().put("pkg", r.packageName).put("label", r.label).put("at", r.keptAt))
            }
        }.toString()
        return runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(tmp).use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            tmp.renameTo(file)
        }.getOrDefault(false)
    }

    private fun load(): Map<String, KeptRecord> {
        val array = runCatching { if (file.exists()) JSONArray(file.readText(Charsets.UTF_8)) else JSONArray() }
            .getOrDefault(JSONArray())
        val out = HashMap<String, KeptRecord>()
        for (i in 0 until array.length()) {
            runCatching {
                val o = array.getJSONObject(i)
                val pkg = o.getString("pkg")
                out[pkg] = KeptRecord(pkg, o.optString("label", pkg), o.getLong("at"))
            }
        }
        return out
    }
}
