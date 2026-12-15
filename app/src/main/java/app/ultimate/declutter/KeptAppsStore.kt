package app.ultimate.declutter

import android.content.Context
import app.ultimate.core.JsonFile
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Remembers apps the user swiped Keep on, persisted atomically via [JsonFile].
 * Entries stay active for 90 days ([KeptRules.EXPIRY_DAYS]) and can be removed any time from the Kept list.
 */
class KeptAppsStore(context: Context) {
    private val json = JsonFile(File(context.filesDir, "declutter_kept.json"))
    private val _records = MutableStateFlow(load())
    val records: StateFlow<Map<String, KeptRecord>> = _records.asStateFlow()

    suspend fun keep(packageName: String, label: String, now: Long = System.currentTimeMillis()) {
        val entry = KeptRecord(packageName, label, now)
        _records.update { it + (packageName to entry) }
        persist()
    }

    suspend fun restore(record: KeptRecord) {
        _records.update { it + (record.packageName to record) }
        persist()
    }

    suspend fun unkeep(packageName: String) {
        if (packageName !in _records.value) return
        _records.update { it - packageName }
        persist()
    }

    suspend fun clear() {
        if (_records.value.isEmpty()) return
        _records.value = emptyMap()
        persist()
    }

    suspend fun pruneExpired(now: Long = System.currentTimeMillis()) {
        val current = _records.value
        val active = KeptRules.active(current, now)
        if (active.size != current.size) {
            _records.value = active
            persist()
        }
    }

    private suspend fun persist() {
        val list = _records.value.values.sortedByDescending { it.keptAt }
        json.write(
            JSONArray().apply {
                list.forEach { r ->
                    put(JSONObject().put("pkg", r.packageName).put("label", r.label).put("at", r.keptAt))
                }
            },
        )
    }

    private fun load(): Map<String, KeptRecord> {
        val array = json.read()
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
