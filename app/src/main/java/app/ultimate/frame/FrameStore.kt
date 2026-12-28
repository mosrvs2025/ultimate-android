package app.ultimate.frame

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.ExifInterface
import android.net.Uri
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The frame's own small copies, on this phone. Your pictures themselves are never touched, and where they were taken isn't kept. */
class FrameStore(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val index = AtomicFile(File(dir, "frame.json")); private val _all = MutableStateFlow<List<FramePic>?>(null)
    val all: StateFlow<List<FramePic>?> = _all

    @Synchronized fun load(): List<FramePic> = _all.value ?: runCatching { val a = JSONArray(String(index.readFully())); List(a.length()) { a.getJSONObject(it) }.map { FramePic(it.getString("name"), it.getLong("added"), it.optLong("taken"), it.optString("from").ifEmpty { null }) } }.getOrDefault(emptyList())
        .filter { file(it.name).exists() }.also { _all.value = it }
    fun file(name: String) = File(dir, File(name).name)

    /** Keeps a picture, or gives null when it can't be read or kept. The same one twice is one, and past [FramePlan.MOST] the oldest makes room. */
    @Synchronized fun put(jpeg: ByteArray, taken: Long, from: String?): FramePic? = runCatching {
        dir.mkdirs(); val name = MessageDigest.getInstance("SHA-256").digest(jpeg).take(12).joinToString("") { "%02x".format(it) } + ".jpg"
        val f = file(name); val part = File(dir, "$name.part"); try { part.writeBytes(jpeg); check(part.renameTo(f)) } catch (e: Exception) { part.delete(); throw e }
        val p = FramePic(name, clock(), taken, from); val next = (listOf(p) + load().filter { it.name != name }); write(next.take(FramePlan.MOST)); next.drop(FramePlan.MOST).forEach { file(it.name).delete() }; p
    }.getOrNull()
    @Synchronized fun remove(name: String): Boolean = runCatching { write(load().filter { it.name != name }); file(name).delete(); true }.getOrDefault(false)

    private fun write(l: List<FramePic>) { val o = index.startWrite()
        try { o.write(JSONArray().apply { l.forEach { p -> put(JSONObject().put("name", p.name).put("added", p.added).put("taken", p.taken).apply { p.from?.let { put("from", it) } }) } }.toString().toByteArray()); index.finishWrite(o) } catch (e: Exception) { index.failWrite(o); throw e }
        _all.value = l }

    suspend fun add(c: Context, uri: Uri): FramePic? { val (jpeg, taken) = small(c, uri) ?: return null; return withContext(Dispatchers.IO) { put(jpeg, taken, null) } }
    /** Something another of your devices sent. It is read and made anew here, so nothing but a picture can get in. */
    suspend fun receive(bytes: ByteArray, taken: Long, from: String): FramePic? = withContext(Dispatchers.IO) { runCatching { jpeg(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) }.getOrNull()?.let { put(it, taken.takeIf { t -> t in 1..clock() } ?: 0, from.take(40)) } }

    companion object {
        /** Sharp on a phone's screen, and about half a megabyte. */
        const val SIDE = 1_920
        private var one: Pair<Context, FrameStore>? = null
        fun get(c: Context): FrameStore = synchronized(this) { val a = c.applicationContext; one?.takeIf { it.first === a }?.second ?: FrameStore(File(a.filesDir, "frame")).also { one = a to it } }

        private fun jpeg(s: ImageDecoder.Source): ByteArray {
            val b = ImageDecoder.decodeBitmap(s) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val big = maxOf(i.size.width, i.size.height); if (big > SIDE) d.setTargetSize((i.size.width * SIDE / big).coerceAtLeast(1), (i.size.height * SIDE / big).coerceAtLeast(1)) }
            return ByteArrayOutputStream().also { check(b.compress(Bitmap.CompressFormat.JPEG, 88, it)) }.toByteArray()
        }
        /** A copy made to fit a screen, and when it was taken. */
        suspend fun small(c: Context, uri: Uri): Pair<ByteArray, Long>? = withContext(Dispatchers.IO) { runCatching {
            jpeg(ImageDecoder.createSource(c.contentResolver, uri)) to (runCatching { c.contentResolver.openInputStream(uri)?.use { taken(ExifInterface(it).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)) } }.getOrNull() ?: 0L)
        }.getOrNull() }
        private val EXIF = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")
        fun taken(s: String?, zone: ZoneId = ZoneId.systemDefault()): Long? = runCatching { LocalDateTime.parse(s!!.trim(), EXIF).atZone(zone).toInstant().toEpochMilli() }.getOrNull()

        private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("frame", Context.MODE_PRIVATE)
        val look = MutableStateFlow(FrameLook())
        fun read(c: Context): FrameLook = prefs(c).let { p -> FrameLook(p.getInt("seconds", 20), p.getBoolean("sky", true), p.getBoolean("stars", false), p.getBoolean("clock", true)) }.also { look.value = it }
        fun set(c: Context, l: FrameLook) { look.value = l; prefs(c).edit().putInt("seconds", l.seconds).putBoolean("sky", l.sky).putBoolean("stars", l.stars).putBoolean("clock", l.clock).apply() }
    }
}
