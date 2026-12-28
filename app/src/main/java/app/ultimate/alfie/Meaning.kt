package app.ultimate.alfie

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.ultimate.orb.Fresh
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Turns sentences into numbers that are close when their meaning is. A small model on this phone, downloaded only when you ask for it. */
internal interface Meaning {
    /** Whether this phone has it, or could get it. */ fun can(c: Context): Boolean
    fun ready(c: Context): Boolean
    fun get(c: Context, anyNetwork: Boolean)
    fun getting(c: Context): Boolean
    /** Follows the download to its end; [part] says how far it is, and whether it waits for Wi-Fi. Null when it is ready, else what went wrong. */
    suspend fun follow(c: Context, part: (Float, Boolean) -> Unit): String?
    suspend fun vectors(c: Context, texts: List<String>, each: (Int) -> Unit = {}): List<FloatArray>?
    suspend fun remove(c: Context)
    companion object {
        private val own by lazy { runCatching { Class.forName("app.ultimate.alfie.Meanings").getConstructor().newInstance() as Meaning }.getOrNull() }
        var forTests: Meaning? = null
        val engine get() = forTests ?: own
    }
}

/** The rules of it. Pure. */
internal object MeaningMath {
    /** A long page has many meanings, so it is read in pieces of a few sentences. Marks for pictures and headings say nothing. */
    fun pieces(text: String, most: Int = 300): List<String> {
        val out = ArrayList<String>(); val b = StringBuilder(); fun put() { b.toString().trim().takeIf { it.length > 2 }?.let { out += it }; b.clear() }
        for (s in text.replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)|^#{1,3} +|^\\s*[-*] (?:\\[[ xX]\\] )?", RegexOption.MULTILINE), " ").split(Regex("(?<=[.!?])\\s+|\\n+"))) for (part in s.trim().chunked(most)) { if (b.length + part.length > most) put(); if (b.isNotEmpty()) b.append(' '); b.append(part) }
        put(); return out.take(40)
    }
    /** In one byte each: a page takes less room than its text, and it finds the same. */
    fun small(v: FloatArray): ByteArray { val top = v.maxOfOrNull { abs(it) }?.takeIf { it > 0 } ?: 1f; return ByteArray(v.size) { (v[it] / top * 127).roundToInt().toByte() } }
    fun like(a: ByteArray, b: ByteArray): Float { if (a.size != b.size) return 0f; var d = 0L; var x = 0L; var y = 0L; for (i in a.indices) { d += a[i] * b[i]; x += a[i] * a[i]; y += b[i] * b[i] }; return if (x == 0L || y == 0L) 0f else (d / sqrt(x.toDouble() * y)).toFloat() }
    /** Something is always the closest, also when you never wrote about it, so only what stands out near the best is shown, and never called the answer. */
    fun closest(q: ByteArray, all: Map<Long, List<ByteArray>>, most: Int): List<Long> { val l = all.mapNotNull { (id, v) -> v.maxOfOrNull { like(q, it) }?.let { id to it } }.sortedByDescending { it.second }; val best = l.firstOrNull()?.second ?: return emptyList()
        return if (best < 0.62f) emptyList() else l.filter { it.second >= best - 0.08f }.take(most).map { it.first } }
    fun key(t: String) = MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}

/** What was already read, one file for each [source], next to what it was made from: only on this phone, in no backup. What you delete goes from here too. */
internal object MeaningIndex {
    private val one = Mutex(); private val kept = HashMap<String, Map<String, ByteArray>>()
    private fun file(c: Context, source: String) = AtomicFile(File(File(c.applicationContext.noBackupFilesDir, "meanings").apply { mkdirs() }, "$source.bin"))
    private fun load(c: Context, source: String) = kept.getOrPut(source) { runCatching { read(file(c, source).readFully()) }.getOrDefault(emptyMap()) }
    private fun save(c: Context, source: String, m: Map<String, ByteArray>) { kept[source] = m; val f = file(c, source); if (m.isEmpty()) { f.delete(); return }; val o = runCatching { f.startWrite() }.getOrNull() ?: return; try { o.write(write(m)); f.finishWrite(o) } catch (_: Exception) { f.failWrite(o) } }
    fun write(m: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { b -> DataOutputStream(b).use { o -> o.writeInt(m.size); m.forEach { (k, v) -> o.writeUTF(k); o.writeInt(v.size); o.write(v) } } }.toByteArray()
    fun read(b: ByteArray): Map<String, ByteArray> = DataInputStream(b.inputStream()).use { i -> buildMap { repeat(i.readInt()) { val k = i.readUTF(); val n = i.readInt(); require(n in 1..4096); put(k, ByteArray(n).also(i::readFully)) } } }

    /** The items whose meaning is closest to [query], best first; null when it can't be told now. [part]: how much of what is new has been read. */
    suspend fun closest(c: Context, source: String, items: List<Pair<Long, String>>, query: String, most: Int = 5, part: (Float) -> Unit = {}): List<Long>? = withContext(Dispatchers.IO) { one.withLock {
        val e = Meaning.engine?.takeIf { it.ready(c) } ?: return@withLock null; val cut = items.associate { (id, t) -> id to MeaningMath.pieces(t).associateBy { MeaningMath.key(it) } }; val now = cut.values.flatMapTo(HashSet()) { it.keys }
        var have = load(c, source).filterKeys { it in now }; val left = cut.values.flatMap { it.entries }.distinctBy { it.key }.filter { it.key !in have }
        // Written down along the way, so it carries on where it was when you leave.
        left.chunked(40).forEachIndexed { n, l -> val v = e.vectors(c, l.map { it.value }) { part((n * 40 + it).toFloat() / left.size) } ?: return@withLock null; have = have + l.mapIndexed { i, x -> x.key to MeaningMath.small(v[i]) }; save(c, source, have) }
        if (left.isEmpty() && have.size != load(c, source).size) save(c, source, have)
        val q = e.vectors(c, listOf(query.take(300)))?.firstOrNull()?.let(MeaningMath::small) ?: return@withLock null
        MeaningMath.closest(q, cut.mapValues { (_, p) -> p.keys.mapNotNull { have[it] } }, most)
    } }
    /** Forgets what is no longer in [texts]. Quick, and nothing when there is nothing to forget. */
    suspend fun trim(c: Context, source: String, texts: List<String>) = withContext(Dispatchers.IO) { one.withLock { if (kept[source]?.isEmpty() ?: !file(c, source).baseFile.exists()) return@withLock; val have = load(c, source)
        val now = texts.flatMapTo(HashSet()) { t -> MeaningMath.pieces(t).map(MeaningMath::key) }; val l = have.filterKeys { it in now }; if (l.size != have.size) save(c, source, l) } }
    suspend fun clear(c: Context) = withContext(Dispatchers.IO) { one.withLock { kept.clear(); File(c.applicationContext.noBackupFilesDir, "meanings").listFiles()?.forEach { it.delete() }; Unit } }
}

/** What a page that searches shows of it. [ids]: the closest; [offer]: it could be downloaded; [busy]: what it is doing. */
internal data class Near(val ids: List<Long> = emptyList(), val offer: Boolean = false, val busy: String? = null, val wrong: String? = null, val get: (anyNetwork: Boolean) -> Unit = {})

/** Finds by meaning while you type in [words], among [items]. Nothing is loaded before you search. */
@Composable
internal fun near(source: String, items: List<Pair<Long, String>>, words: String): Near {
    val c = LocalContext.current; val e = Meaning.engine ?: return Near(); var again by remember { mutableIntStateOf(0) }; var ids by remember { mutableStateOf(emptyList<Long>()) }; var busy by remember { mutableStateOf<String?>(null) }; var wrong by remember { mutableStateOf<String?>(null) }
    val ready = remember(again) { e.ready(c) }; val can = remember(again) { e.can(c) }
    LaunchedEffect(items) { MeaningIndex.trim(c, source, items.map { it.second }) }
    LaunchedEffect(again) { if (!e.ready(c) && e.getting(c)) { busy = "Getting it\u2026"; try { wrong = e.follow(c) { p, waits -> busy = if (waits) "Waiting for Wi-Fi" else "Getting it, ${(p * 100).toInt()}%" } } finally { busy = null }; if (wrong == null) again++ } }
    val q = words.trim(); LaunchedEffect(q, items, ready) { if (!ready || q.length < 3) { ids = emptyList(); return@LaunchedEffect }; delay(500)
        try { MeaningIndex.closest(c, source, items, q) { busy = "Reading what you wrote, ${(it * 100).toInt()}%" }.orEmpty().let { ids = it; if (it.isNotEmpty()) Fresh.did(c, "meaning") } } catch (x: CancellationException) { throw x } catch (_: Exception) { } finally { busy = null } }
    return Near(ids, !ready && can && busy == null && q.length >= 3, busy, wrong) { any -> wrong = null; e.get(c, any); again++ }
}
