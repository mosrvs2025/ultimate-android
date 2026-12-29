package app.ultimate.terminal

import android.content.Context
import android.os.Environment
import app.ultimate.UltimateApp
import app.ultimate.files.hasAllFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** A command kept under a name, one tap away. [wrist]: your watch may run it. [host]: the saved SSH host it runs on, or this phone. */
data class SavedCommand(val id: String, val name: String, val command: String, val wrist: Boolean = false, val host: String = "")

/** How a run went. [code] is null when it was stopped because it took too long. */
data class Ran(val text: String, val code: Int?, val seconds: Int) { val well get() = code == 0 }

/** Pure, so it is tested. */
object SavedMath {
    const val MOST = 40
    val STARTERS = listOf(
        SavedCommand("battery", "Battery", "battery"), SavedCommand("space", "Space left", "storage"),
        SavedCommand("shrink", "Shrink last video", "squeeze \"\$(last video)\""), SavedCommand("newest", "Newest downloads", "ls -lt /sdcard/Download | head -15"),
        SavedCommand("explain", "What's slow?", "top -b -n 1 -m 10 | alfie what is using this phone most"),
    )
    fun write(l: List<SavedCommand>): String = JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name).put("cmd", it.command).put("wrist", it.wrist).put("host", it.host) }).toString()
    fun read(s: String?): List<SavedCommand> = if (s == null) STARTERS else runCatching {
        val a = JSONArray(s); List(a.length()) { i -> a.getJSONObject(i).let { SavedCommand(it.getString("id"), it.getString("name"), it.getString("cmd"), it.optBoolean("wrist"), it.optString("host")) } }
    }.getOrDefault(STARTERS)
    fun put(l: List<SavedCommand>, c: SavedCommand): List<SavedCommand> = if (l.any { it.id == c.id }) l.map { if (it.id == c.id) c else it } else (l + c).takeLast(MOST)

    private val CODES = Regex("\u001b(?:\\[[0-?]*[ -/]*[@-~]|\\][^\u0007\u001b]*(?:\u0007|\u001b\\\\)|[@-Z\\\\-_])")
    /** What a run printed, without colour codes, and with lines that redraw themselves (a progress bar) as they ended. */
    fun plain(s: String): String = CODES.replace(s, "").replace("\r\n", "\n").split('\n').joinToString("\n") { it.trimEnd('\r').substringAfterLast('\r').trimEnd() }.filter { it == '\n' || it == '\t' || it >= ' ' }.trim('\n')
    /** The end of a long text, from the start of a line. The end is where a command says how it went. */
    fun tail(s: String, most: Int): String { if (s.length <= most) return s; val t = s.takeLast(most); val i = t.indexOf('\n'); return "…\n" + if (i in 0 until most / 2) t.substring(i + 1) else t }
}

/** Runs commands on saved SSH hosts. Only in the edition with the SSH client. */
interface FarRuns { fun hosts(): List<Pair<String, String>>; suspend fun run(host: String, command: String, seconds: Long): Ran }

class SavedCommands(private val app: UltimateApp) {
    private val prefs = app.getSharedPreferences("terminal_saved", Context.MODE_PRIVATE)
    private val _all = MutableStateFlow(SavedMath.read(prefs.getString("all", null)))
    val all: StateFlow<List<SavedCommand>> = _all.asStateFlow()
    var far: FarRuns? = null
    fun new() = SavedCommand(UUID.randomUUID().toString().take(8), "", "")
    fun put(c: SavedCommand) { _all.update { SavedMath.put(it, c) }; keep() }
    fun remove(id: String) { _all.update { l -> l.filterNot { it.id == id } }; keep() }
    private fun keep() = prefs.edit().putString("all", SavedMath.write(_all.value)).apply()

    /** Runs [c] without a screen and gives back what it printed. It can't be typed to, and is stopped after [seconds]. */
    suspend fun run(c: SavedCommand, seconds: Long = 60): Ran = if (c.host.isNotEmpty()) far?.run(c.host, c.command, seconds) ?: Ran("That host isn't here any more.", 1, 0) else here(c.command, seconds)

    private suspend fun here(command: String, seconds: Long): Ran {
        val started = System.nanoTime(); fun took() = ((System.nanoTime() - started) / 1_000_000_000).toInt()
        val b = app.terminal.bridge; val tmp = File(app.cacheDir, "term").apply { mkdirs() }
        val p = try {
            b.start(); ProcessBuilder("/system/bin/sh", "-c", ". \"\$ULT_RC\" >/dev/null 2>&1; eval \"\$ULT_CMD\"").redirectErrorStream(true).redirectInput(File("/dev/null"))
                .directory(if (hasAllFiles(app)) Environment.getExternalStorageDirectory() else File(b.dir, "home").apply { mkdirs() })
                .apply { environment() += mapOf("HOME" to File(b.dir, "home").path, "TMPDIR" to tmp.path, "ULT_RC" to b.rcFile().path, "ULT_CMD" to command, "ULT_QUIET" to "1", "TERM" to "dumb") }.start()
        } catch (e: Exception) { return Ran("It didn't start: ${e.message ?: e.javaClass.simpleName}", 1, took()) }
        val out = StringBuilder()
        try {
            val code = withTimeoutOrNull(seconds * 1000) { runInterruptible(Dispatchers.IO) {
                // Read while it runs, or a long output would fill the pipe and stop it. Only the end is kept.
                val r = p.inputStream.bufferedReader(); val buf = CharArray(4096)
                while (true) { while (!r.ready()) { if (!p.isAlive && !r.ready()) break; Thread.sleep(20) }; if (!r.ready()) break; val n = r.read(buf); if (n < 0) break; synchronized(out) { out.append(buf, 0, n); if (out.length > KEEP * 2) out.delete(0, out.length - KEEP) } }
                p.waitFor()
            } }
            return Ran(SavedMath.plain(synchronized(out) { out.toString() }), code, took())
        } finally { if (p.isAlive) { p.destroy(); if (!runCatching { p.waitFor(200, TimeUnit.MILLISECONDS) }.getOrDefault(false)) p.destroyForcibly() } }
    }
    private companion object { const val KEEP = 40_000 }
}
