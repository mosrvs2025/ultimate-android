package app.ultimate.alfie

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Your chats with him, in one file only this app can open. It is in no backup and goes nowhere. */
internal object ChatStore {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("chats", Context.MODE_PRIVATE)
    fun saves(c: Context) = prefs(c).getBoolean("save", true)
    fun setSaves(c: Context, on: Boolean) { if (!on) app.ultimate.insights.AlfieLog.forgetWords(c); prefs(c).edit().putBoolean("save", on).apply() }
    val all = MutableStateFlow<List<Chat>?>(null)
    private fun file(c: Context) = AtomicFile(File(c.applicationContext.noBackupFilesDir, "chats.json"))

    @Synchronized fun load(c: Context): List<Chat> = all.value ?: runCatching { read(String(file(c).readFully())) }.getOrDefault(emptyList()).also { all.value = it }
    @Synchronized private fun write(c: Context, l: List<Chat>) { all.value = l; val f = file(c); if (l.isEmpty()) { f.delete(); return }; val o = runCatching { f.startWrite() }.getOrNull() ?: return; try { o.write(text(l).toByteArray()); f.finishWrite(o) } catch (_: Exception) { f.failWrite(o) } }

    /** One question and his answer. Nothing while the phone is locked: that may not be you. */
    @Synchronized fun add(c: Context, id: Long, asked: String, answer: String, from: List<NoteKind>) {
        if (!saves(c) || asked.isBlank() || c.getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true) return
        val now = System.currentTimeMillis(); val l = load(c); val old = l.firstOrNull { it.id == id } ?: Chat(id, now, emptyList())
        write(c, Chats.keep(l, old.copy(last = now, lines = old.lines + Said(true, asked.trim()) + Said(false, answer, from))))
    }
    @Synchronized fun star(c: Context, id: Long, on: Boolean) = write(c, load(c).map { if (it.id == id) it.copy(star = on) else it })
    @Synchronized fun delete(c: Context, id: Long) { app.ultimate.insights.AlfieLog.forgetWords(c); write(c, load(c).filter { it.id != id }); PickStore.without(c, id) }
    @Synchronized fun clear(c: Context) { app.ultimate.insights.AlfieLog.forgetWords(c); write(c, emptyList()); PickStore.without(c, null) }

    fun text(l: List<Chat>): String = JSONArray().apply { l.forEach { x -> put(JSONObject().put("id", x.id).put("last", x.last).put("star", x.star).put("lines", JSONArray().apply { x.lines.forEach { s -> put(JSONObject().put("me", s.mine).put("t", s.text).put("f", JSONArray(s.from.map { it.name }))) } })) } }.toString()
    fun read(t: String): List<Chat> { val a = JSONArray(t); return (0 until a.length()).mapNotNull { i -> runCatching { val o = a.getJSONObject(i); val s = o.getJSONArray("lines")
        Chat(o.getLong("id"), o.getLong("last"), (0 until s.length()).map { j -> val x = s.getJSONObject(j); val f = x.optJSONArray("f"); Said(x.getBoolean("me"), x.getString("t"), (0 until (f?.length() ?: 0)).mapNotNull { k -> NoteKind.entries.firstOrNull { it.name == f!!.getString(k) } }) }, o.optBoolean("star")) }.getOrNull() } }
}
