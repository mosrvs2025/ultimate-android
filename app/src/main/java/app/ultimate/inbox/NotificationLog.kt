package app.ultimate.inbox

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One notification as it was shown. [removedByApp] marks ones the app took back itself, often an unsent message. */
data class Logged(
    val id: Long, val pkg: String, val app: String, val at: Long, val title: String, val text: String,
    val conversation: String?, val removedByApp: Boolean, val key: String = "",
)

/**
 * The tap actions of notifications still in the shade, held in memory only (they cannot be stored), so the orb can
 * open a notification in its own app exactly as tapping it in the shade would.
 */
object LiveNotifications {
    private val intents = java.util.concurrent.ConcurrentHashMap<String, android.app.PendingIntent>()
    /** What is in the shade now, by key: the helper's number, and the card behind it. Empty while Android isn't telling us. */
    val waiting = MutableStateFlow<Map<String, Waiting>>(emptyMap())
    fun wait(key: String, w: Waiting?) = waiting.update { if (w != null) it + (key to w) else it - key }
    fun put(key: String, intent: android.app.PendingIntent?) { if (intent != null) intents[key] = intent else intents.remove(key) }
    fun remove(key: String) { intents.remove(key); waiting.update { m -> m - key } }
    fun intent(key: String): android.app.PendingIntent? = intents[key]
}

/** Pure rules for what gets kept, so noise and duplicates are tested. */
object LogRules {
    /** Joins the useful text a notification carries: big text, inbox lines and messaging-style messages. */
    fun body(text: String?, big: String?, lines: List<String>, messages: List<String>): String {
        val parts = buildList {
            if (messages.isNotEmpty()) addAll(messages)
            else if (!big.isNullOrBlank()) add(big)
            else if (lines.isNotEmpty()) addAll(lines)
            else if (!text.isNullOrBlank()) add(text)
        }
        return parts.joinToString("\n").trim()
    }

    /** Ongoing progress, media controls, our own and system chatter are not worth keeping. */
    fun skip(pkg: String, ownPackage: String, ongoing: Boolean, title: String, body: String, excluded: Set<String>): Boolean =
        pkg == ownPackage || pkg in excluded || ongoing || (title.isBlank() && body.isBlank()) || pkg == "android" || pkg == "com.android.systemui"

    /** Lines of a conversation not yet kept, in order. */
    fun unseen(all: List<String>, seen: Collection<String>): List<String> = all.filter { it !in seen }

    /** A fingerprint of the content, so the same update posted again is stored once. */
    fun fingerprint(pkg: String, title: String, body: String) = "$pkg\u0000$title\u0000$body".hashCode()
}

/**
 * Notification history kept in a private database on the phone. Nothing is ever sent anywhere and it is left out of the
 * usage report. Old entries are trimmed by age and count.
 */
class NotificationLog(private val context: Context) : SQLiteOpenHelper(context, "notifications.db", null, 3) {
    private val prefs = context.getSharedPreferences("inbox", Context.MODE_PRIVATE)
    private val _changed = MutableStateFlow(0)
    /** Bumps whenever something is added or removed, so open screens refresh. */
    val changed: StateFlow<Int> = _changed.asStateFlow()

    var keepDays: Int
        get() = prefs.getInt("days", 30)
        set(v) = prefs.edit().putInt("days", v).apply()
    var paused: Boolean
        get() = prefs.getBoolean("paused", false)
        set(v) = prefs.edit().putBoolean("paused", v).apply()
    var excluded: Set<String>
        get() = prefs.getStringSet("excluded", emptySet()).orEmpty()
        set(v) = prefs.edit().putStringSet("excluded", v).apply()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE n (id INTEGER PRIMARY KEY AUTOINCREMENT, pkg TEXT, app TEXT, at INTEGER, title TEXT, text TEXT, convo TEXT, nkey TEXT, fp INTEGER, removed INTEGER DEFAULT 0)")
        db.execSQL("CREATE INDEX n_at ON n(at)")
        db.execSQL("CREATE INDEX n_key ON n(nkey)")
        addInsightColumns(db)
        db.execSQL("ALTER TABLE n ADD COLUMN prog INTEGER DEFAULT 0")
    }

    // Version 2 also keeps what you did with each notification (tapped, swiped, withdrawn), when it left, Android's
    // category for it and who sent it, so Insights can tell signal from noise. Older rows simply lack these.
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) addInsightColumns(db)
        if (old < 3) db.execSQL("ALTER TABLE n ADD COLUMN prog INTEGER DEFAULT 0")
    }

    private fun addInsightColumns(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE n ADD COLUMN fate INTEGER DEFAULT 0")
        db.execSQL("ALTER TABLE n ADD COLUMN gone INTEGER DEFAULT 0")
        db.execSQL("ALTER TABLE n ADD COLUMN cat TEXT")
        db.execSQL("ALTER TABLE n ADD COLUMN who TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS n_key ON n(nkey)") // version 1 histories made before the index may lack it
    }

    /** Whether Android currently has the listener connected, and when it last caught something. */
    fun connected(on: Boolean) = prefs.edit().putBoolean("connected", on).apply()
    val isConnected get() = prefs.getBoolean("connected", false)
    val lastCaught get() = prefs.getLong("lastCaught", 0)

    private val seenMessages = HashMap<String, ArrayDeque<String>>()

    /** The messages in [all] that were not already stored for this conversation [key]. */
    @Synchronized fun newMessages(key: String, all: List<String>): List<String> {
        if (all.isEmpty()) return emptyList()
        val seen = seenMessages.getOrPut(key) {
            // After a restart, rebuild what was stored for this chat from the latest rows.
            ArrayDeque(readableDatabase.rawQuery("SELECT text FROM n WHERE nkey = ? ORDER BY at DESC LIMIT 20", arrayOf(key)).use { c ->
                buildList { while (c.moveToNext()) addAll(c.getString(0).split('\n')) }
            })
        }
        val fresh = LogRules.unseen(all, seen)
        fresh.forEach { seen.addLast(it); if (seen.size > 200) seen.removeFirst() }
        return fresh
    }

    fun today(now: Long = System.currentTimeMillis()): Int {
        val start = java.util.Calendar.getInstance().apply { timeInMillis = now; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0) }.timeInMillis
        return readableDatabase.rawQuery("SELECT COUNT(*) FROM n WHERE at >= ?", arrayOf(start.toString())).use { it.moveToFirst(); it.getInt(0) }
    }

    /** Notification timestamps in `[fromMs, beforeMs)`, used to compute an honest daily notification baseline. */
    fun recentTimestamps(fromMs: Long, beforeMs: Long): List<Long> =
        readableDatabase.rawQuery("SELECT at FROM n WHERE at >= ? AND at < ?", arrayOf(fromMs.toString(), beforeMs.toString())).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

    fun add(pkg: String, app: String, at: Long, title: String, text: String, convo: String?, key: String, category: String? = null, who: String? = null, progress: Boolean = false) {
        val fp = LogRules.fingerprint(pkg, title, text)
        val db = writableDatabase
        // An upload or download repeats its notification with each step ("75 MB / 79 MB", "76 MB / 79 MB"). Keep one
        // entry that updates in place, from when it started, ending with its last word ("Complete").
        db.rawQuery("SELECT id FROM n WHERE nkey = ? AND prog = 1 AND at > ? ORDER BY at DESC LIMIT 1", arrayOf(key, (at - 6 * 3_600_000L).toString())).use { c ->
            if (c.moveToFirst()) {
                db.update("n", ContentValues().apply { put("title", title); put("text", text); put("fp", fp); put("prog", if (progress) 1 else 2) }, "id = ?", arrayOf(c.getLong(0).toString()))
                prefs.edit().putLong("lastCaught", System.currentTimeMillis()).apply()
                _changed.value++
                return
            }
        }
        // The same notification updated with identical content (a refresh, a re-post) is kept once.
        db.rawQuery("SELECT 1 FROM n WHERE nkey = ? AND fp = ? AND at > ? LIMIT 1", arrayOf(key, fp.toString(), (at - 6 * 3_600_000L).toString())).use { if (it.moveToFirst()) return }
        prefs.edit().putLong("lastCaught", System.currentTimeMillis()).apply()
        db.insert("n", null, ContentValues().apply {
            put("pkg", pkg); put("app", app); put("at", at); put("title", title); put("text", text); put("convo", convo); put("nkey", key); put("fp", fp); put("cat", category); put("who", who); put("prog", if (progress) 1 else 0)
        })
        _changed.value++
    }

    /** A notification left the shade: record how (tapped, swiped, withdrawn) and when, on every row of it still waiting. */
    fun markFate(key: String, fate: Fate, at: Long) {
        writableDatabase.execSQL("UPDATE n SET fate = ?, gone = ? WHERE nkey = ? AND fate = 0", arrayOf<Any>(fate.code, at, key))
        if (fate == Fate.Withdrawn) markRemovedByApp(key) else _changed.value++
    }

    /** Everything kept since [from], oldest first, for Insights. */
    fun since(from: Long, limit: Int = 20_000): List<Rec> = recs("at >= ? ORDER BY at LIMIT $limit", from.toString())
    /** Everything one app sent since [from], newest first. */
    fun of(pkg: String, from: Long, limit: Int = 20_000): List<Rec> = recs("pkg = ? AND at >= ? ORDER BY at DESC LIMIT $limit", pkg, from.toString())
    private fun recs(where: String, vararg args: String): List<Rec> =
        readableDatabase.rawQuery("SELECT pkg, app, at, title, text, who, cat, fate, gone, removed, id, nkey FROM n WHERE $where", args).use { c ->
            buildList { while (c.moveToNext()) add(Rec(c.getString(0), c.getString(1), c.getLong(2), c.getString(3).orEmpty(), c.getString(4).orEmpty(), c.getString(5), c.getString(6), Fate.of(c.getInt(7)), c.getLong(8), c.getInt(9) == 1, c.getLong(10), c.getString(11).orEmpty())) }
        }

    /** The app withdrew its own notification (not the user swiping it away): often a deleted or unsent message. */
    fun markRemovedByApp(key: String) {
        writableDatabase.execSQL("UPDATE n SET removed = 1 WHERE id = (SELECT id FROM n WHERE nkey = ? ORDER BY at DESC LIMIT 1)", arrayOf(key))
        _changed.value++
    }

    fun search(query: String, pkg: String?, onlyRemoved: Boolean, limit: Int = 500): List<Logged> {
        val where = mutableListOf<String>(); val args = mutableListOf<String>()
        if (query.isNotBlank()) { where += "(title LIKE ? OR text LIKE ? OR app LIKE ? OR convo LIKE ? OR who LIKE ?)"; repeat(5) { args += "%${query.trim()}%" } }
        if (pkg != null) { where += "pkg = ?"; args += pkg }
        if (onlyRemoved) where += "removed = 1"
        val sql = "SELECT id, pkg, app, at, title, text, convo, removed, nkey FROM n" + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY at DESC LIMIT $limit"
        return readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(Logged(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getString(4), c.getString(5), c.getString(6), c.getInt(7) == 1, c.getString(8).orEmpty())) }
        }
    }

    /** Apps with stored notifications, busiest first. */
    fun apps(): List<Triple<String, String, Int>> = readableDatabase.rawQuery("SELECT pkg, app, COUNT(*) c FROM n GROUP BY pkg ORDER BY c DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getInt(2))) }
    }

    /** How many arrived after [at]: for the orb's badge. */
    fun countSince(at: Long): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM n WHERE at > ?", arrayOf(at.toString())).use { it.moveToFirst(); it.getInt(0) }

    fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM n", null).use { it.moveToFirst(); it.getInt(0) }

    fun delete(id: Long) { writableDatabase.delete("n", "id = ?", arrayOf(id.toString())); _changed.value++ }
    fun deleteApp(pkg: String) { writableDatabase.delete("n", "pkg = ?", arrayOf(pkg)); _changed.value++ }
    fun clear() { writableDatabase.delete("n", null, null); _changed.value++ }

    /** Drops entries older than the chosen days, and the oldest past 50,000. */
    fun trim(now: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.delete("n", "at < ?", arrayOf((now - keepDays * 86_400_000L).toString()))
        db.execSQL("DELETE FROM n WHERE id IN (SELECT id FROM n ORDER BY at DESC LIMIT -1 OFFSET 50000)")
    }
}
