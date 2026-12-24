package app.ultimate.keys

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import app.ultimate.launcher.Accent
import app.ultimate.launcher.HomeStyle
import app.ultimate.launcher.LauncherRepo
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/** What the keys are made of. */
enum class KeyLook(val label: String, val blurb: String) {
    Glass("Glass", "Clear keys with a lit edge"), Jelly("Jelly", "Soft keys that squash and wobble"), Honey("Honeycomb", "Hexagon keys that glow like honey"),
    Caps("Caps", "Chunky keys that really go down"), Neon("Neon", "Light tubes on black"), Paper("Paper", "Ink on warm paper"), Bare("Bare", "Only the letters")
}
/** What a press does to the board. */
enum class KeyFx(val label: String) { None("Nothing"), Water("Water"), Sparks("Sparks"), Bubbles("Bubbles"), Light("Light") }
enum class KeySound(val label: String) { Off("Silent"), Click("Click"), Thock("Thock"), Drop("Drops"), Music("Music") }
enum class KeySide(val label: String) { Full("Full"), Left("Left hand"), Right("Right hand"), Split("Split") }
enum class KeyBack(val label: String) { Dark("Dark"), Black("Black"), Light("Light"), Photo("Your photo") }

data class KeySettings(
    /** Take the colours, and what fits them, from your home screen. */ val home: Boolean = true,
    val look: KeyLook = KeyLook.Glass, val accent: Accent = Accent.Aurora, val back: KeyBack = KeyBack.Dark,
    val fx: KeyFx = KeyFx.Water, val sound: KeySound = KeySound.Off, val buzz: Int = 1,
    val height: Float = 1f, val gap: Float = 1f, val text: Float = 1f, val side: KeySide = KeySide.Full, val numbers: Boolean = false, val hints: Boolean = true,
    val buddy: Boolean = true, val suggest: Boolean = true, val fix: Boolean = true, val caps: Boolean = true, val swipe: Boolean = true, val learn: Boolean = true, val balloon: Boolean = true,
    val tweaks: Map<String, Tweak> = emptyMap(),
) {
    fun json(): String = JSONObject().put("home", home).put("look", look.name).put("accent", accent.name).put("back", back.name).put("fx", fx.name).put("sound", sound.name).put("buzz", buzz)
        .put("height", height.toDouble()).put("gap", gap.toDouble()).put("text", text.toDouble()).put("side", side.name).put("numbers", numbers).put("hints", hints).put("buddy", buddy).put("suggest", suggest)
        .put("fix", fix).put("caps", caps).put("swipe", swipe).put("learn", learn).put("balloon", balloon)
        .put("tweaks", JSONObject().also { o -> tweaks.filterValues { !it.plain }.forEach { (k, t) -> o.put(k, JSONObject().put("w", t.width.toDouble()).put("c", t.color ?: JSONObject.NULL).put("h", t.hold ?: JSONObject.NULL).put("s", t.swap ?: JSONObject.NULL)) } }).toString()

    /** Trades the places of [a] and [b]. Trading them again puts both back. */
    fun swap(a: String, b: String): KeySettings {
        if (a == b) return this
        fun doing(id: String) = tweaks[id]?.swap ?: id
        val x = doing(a); val y = doing(b); fun set(m: Map<String, Tweak>, at: String, does: String) = m + (at to (m[at] ?: Tweak()).copy(swap = does.takeIf { it != at }))
        return copy(tweaks = set(set(tweaks, a, y), b, x).filterValues { !it.plain })
    }
    fun tweak(id: String, f: (Tweak) -> Tweak) = copy(tweaks = (tweaks + (id to f(tweaks[id] ?: Tweak()))).filterValues { !it.plain })

    companion object {
        private inline fun <reified E : Enum<E>> JSONObject.pick(k: String, d: E): E = enumValues<E>().firstOrNull { it.name == optString(k) } ?: d
        fun of(s: String?): KeySettings {
            val d = KeySettings(); val o = runCatching { JSONObject(s ?: return d) }.getOrNull() ?: return d
            fun num(k: String, was: Float, lo: Float, hi: Float) = o.optDouble(k, was.toDouble()).toFloat().let { if (it.isNaN()) was else it.coerceIn(lo, hi) }
            return KeySettings(o.optBoolean("home", d.home), o.pick("look", d.look), o.pick("accent", d.accent), o.pick("back", d.back), o.pick("fx", d.fx), o.pick("sound", d.sound), o.optInt("buzz", d.buzz).coerceIn(0, 3),
                num("height", 1f, 0.7f, 1.5f), num("gap", 1f, 0f, 2.5f), num("text", 1f, 0.7f, 1.5f), o.pick("side", d.side), o.optBoolean("numbers", d.numbers), o.optBoolean("hints", d.hints), o.optBoolean("buddy", d.buddy),
                o.optBoolean("suggest", d.suggest), o.optBoolean("fix", d.fix), o.optBoolean("caps", d.caps), o.optBoolean("swipe", d.swipe), o.optBoolean("learn", d.learn), o.optBoolean("balloon", d.balloon),
                o.optJSONObject("tweaks")?.let { t -> t.keys().asSequence().mapNotNull { k -> t.optJSONObject(k)?.let { v -> k to Tweak(v.optDouble("w", 1.0).toFloat().coerceIn(0.5f, 2.5f), if (v.isNull("c")) null else v.optInt("c"), if (v.isNull("h")) null else v.optString("h"), if (v.isNull("s")) null else v.optString("s")) } }.toMap() }.orEmpty())
        }
    }
}

/** The one copy of the keyboard's settings, shared by the keyboard and its page. */
object KeyStore {
    private var from: Context? = null; private val now = MutableStateFlow(KeySettings())
    fun flow(c: Context): MutableStateFlow<KeySettings> { val a = c.applicationContext; if (from !== a) { from = a; now.value = KeySettings.of(a.getSharedPreferences("keys", Context.MODE_PRIVATE).getString("all", null)) }; return now }
    fun set(c: Context, s: KeySettings) { flow(c).value = s; c.applicationContext.getSharedPreferences("keys", Context.MODE_PRIVATE).edit().putString("all", s.json()).apply() }
    fun photo(c: Context) = java.io.File(c.filesDir, "keys/photo.jpg")
    fun learned(c: Context): Learned { val a = c.applicationContext; return synchronized(this) { mine?.takeIf { mineFor === a } ?: Learned(java.io.File(a.filesDir, "keys/words.json")).also { mine = it; mineFor = a } } }
    private var mine: Learned? = null; private var mineFor: Context? = null
}

/** The colours the board is drawn with, worked out once from the settings. */
class KeyPaint(val look: KeyLook, val fx: KeyFx, val a: Int, val b: Int, val light: Boolean, val back1: Int, val back2: Int, val key: Int, val key2: Int, val ink: Int, val dim: Int, val edge: Int, val onAccent: Int, val photo: Boolean) {
    companion object {
        fun mix(x: Int, y: Int, t: Float): Int { fun c(s: Int): Int { val from = (x ushr s) and 255; val to = (y ushr s) and 255; return (from + (to - from) * t).toInt().coerceIn(0, 255) shl s }; return c(24) or c(16) or c(8) or c(0) }
        fun fade(x: Int, a: Float) = (x and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)
        fun bright(x: Int) = (((x ushr 16) and 255) * 0.299f + ((x ushr 8) and 255) * 0.587f + (x and 255) * 0.114f) / 255f
        const val HONEY = 0xFFF2A81D.toInt(); const val HONEY2 = 0xFFD9760A.toInt()

        /** The look that goes with a home style. */
        fun goesWith(s: HomeStyle) = when (s) { HomeStyle.Hive -> KeyLook.Honey; HomeStyle.Bubbles -> KeyLook.Jelly; HomeStyle.Prompt, HomeStyle.Dial -> KeyLook.Neon; HomeStyle.Tiles, HomeStyle.Shelves -> KeyLook.Caps; HomeStyle.Sketch -> KeyLook.Paper; else -> KeyLook.Glass }

        fun of(c: Context, s: KeySettings, hasPhoto: Boolean = KeyStore.photo(c).exists()): KeyPaint {
            val h = if (s.home) runCatching { LauncherRepo.shared(c).settings.value }.getOrNull() else null
            return of(s, h?.homeStyle?.let(::goesWith) ?: s.look, (h?.accent ?: s.accent), hasPhoto)
        }
        fun of(s: KeySettings, look: KeyLook, accent: Accent, hasPhoto: Boolean = false): KeyPaint {
            var a = accent.a.toArgb(); var b = accent.b.toArgb(); if (a ushr 24 < 200) a = 0xFF3DDCD0.toInt(); if (b ushr 24 < 200) b = 0xFF9D8CFF.toInt()
            if (look == KeyLook.Honey) { a = HONEY; b = HONEY2 }
            val light = s.back == KeyBack.Light || (look == KeyLook.Paper && s.back != KeyBack.Photo); val photo = s.back == KeyBack.Photo && hasPhoto
            val ground = when { look == KeyLook.Paper -> 0xFFF1E9D8.toInt(); light -> 0xFFE7EBF1.toInt(); s.back == KeyBack.Black || look == KeyLook.Neon -> 0xFF000000.toInt(); look == KeyLook.Honey -> 0xFF17110A.toInt(); else -> 0xFF0D131B.toInt() }
            if (light && bright(a) > 0.6f && look != KeyLook.Honey) { a = mix(a, 0xFF10202A.toInt(), 0.45f); b = mix(b, 0xFF10202A.toInt(), 0.35f) }
            val white = 0xFFFFFFFF.toInt(); val dark = 0xFF14181F.toInt()
            val key = when (look) {
                KeyLook.Glass -> if (light) fade(white, 0.78f) else fade(mix(a, white, 0.55f), 0.13f)
                KeyLook.Jelly -> mix(ground, a, if (light) 0.30f else 0.34f); KeyLook.Honey -> if (light) mix(white, a, 0.35f) else 0xFF3A2A12.toInt()
                KeyLook.Caps -> if (light) white else 0xFF2A323E.toInt(); KeyLook.Neon -> if (light) fade(white, 0.5f) else fade(a, 0.05f)
                KeyLook.Paper -> 0xFFFBF6EA.toInt(); KeyLook.Bare -> 0
            }
            val key2 = when (look) { KeyLook.Glass -> if (light) fade(white, 0.6f) else fade(mix(b, white, 0.4f), 0.07f); KeyLook.Jelly -> mix(ground, b, if (light) 0.28f else 0.32f); KeyLook.Honey -> if (light) mix(white, b, 0.4f) else 0xFF2A1D0C.toInt(); KeyLook.Caps -> if (light) 0xFFE9EDF3.toInt() else 0xFF222935.toInt(); KeyLook.Neon -> if (light) fade(white, 0.4f) else fade(b, 0.05f); else -> key }
            val ink = if (light) (if (look == KeyLook.Paper) 0xFF3B352B.toInt() else dark) else if (look == KeyLook.Honey) 0xFFFFF1CF.toInt() else white
            return KeyPaint(look, s.fx, a, b, light, if (light) ground else mix(ground, a, if (ground == 0xFF000000.toInt()) 0f else 0.05f), if (light) mix(ground, b, 0.10f) else mix(ground, b, if (ground == 0xFF000000.toInt()) 0f else 0.10f), key, key2, ink, fade(ink, 0.62f), if (look == KeyLook.Neon) a else fade(if (light) 0xFF000000.toInt() else white, if (light) 0.10f else 0.20f), if (bright(a) > 0.52f) dark else white, photo)
        }
    }
}
