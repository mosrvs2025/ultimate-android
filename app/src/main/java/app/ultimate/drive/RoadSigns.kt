package app.ultimate.drive

import kotlin.math.abs

/*
 * Signs and words painted on the road, from text an on-phone reader found in the picture. Only the few words below are ever looked for: everything else
 * it reads (number plates, shop names) is dropped here and never kept.
 */

/** One piece of text in a picture, in fractions of it. [road] is true for the look at the tarmac itself. */
data class RoadWord(val text: String, val score: Float, val left: Float, val top: Float, val right: Float, val bottom: Float, val road: Boolean = false) {
    val cx get() = (left + right) / 2f; val cy get() = (top + bottom) / 2f; val h get() = bottom - top
}

enum class SignKind(val text: String) {
    Limit("Speed limit"), Signal("Signal ahead"), StopAhead("Stop ahead"), Stop("Stop"), School("School zone"), Crossing("Crossing ahead"),
    Yield("Yield"), Work("Road work"), OneWay("One way"), WrongWay("Wrong way"), NoEntry("Do not enter"), KeepClear("Keep clear"), Merge("Merge"), Slow("Slow")
}

data class RoadSign(val kind: SignKind, val value: Int = 0) { val text get() = if (kind == SignKind.Limit) "Speed limit $value" else kind.text }

object SignText {
    private val WORDS = listOf("SPEED", "LIMIT", "SIGNAL", "STOP", "AHEAD", "SCHOOL", "YIELD", "WORK", "ROAD", "ONEWAY", "WRONG", "WAY", "ENTER", "KEEP", "CLEAR", "MERGE", "SLOW", "XING", "CROSSING", "PED", "YOUR", "MINIMUM", "TRUCKS", "NIGHT")

    /** The known word a piece of text is, allowing for a letter or two misread in the longer ones, or null. */
    fun word(raw: String): String? {
        val t = raw.uppercase().filter { it.isLetterOrDigit() }.replace('0', 'O').replace('1', 'I').replace('5', 'S')
        if (t.length < 3) return null
        WORDS.filter { it.length >= 4 && t.contains(it) }.maxByOrNull { it.length }?.let { return it }
        return WORDS.map { it to edits(t, it) }.filter { (w, d) -> d <= when { w.length >= 6 -> 2; w.length == 5 -> 1; else -> 0 } && abs(t.length - w.length) <= 1 }.minByOrNull { it.second }?.first
    }

    /** A posted limit: two digits ending in 0 or 5 (15 to 85), with nothing else in the text but a unit. */
    fun limit(raw: String): Int? {
        val t = raw.uppercase().filter { it.isLetterOrDigit() }.removeSuffix("MPH").removeSuffix("LIMIT").removePrefix("LIMIT").replace('O', '0').replace('S', '5')
        val n = t.takeIf { it.length == 2 && it.all(Char::isDigit) }?.toInt() ?: return null
        return n.takeIf { it in 15..85 && it % 5 == 0 }
    }

    /** What one picture's words say. "AHEAD" on its own says nothing until [SignWatch] has seen what is ahead. */
    fun read(words: List<RoadWord>): List<RoadSign> {
        val good = words.filter { it.score >= 0.5f }; val known = good.mapNotNull { w -> word(w.text)?.let { it to w } }
        fun has(s: String) = known.any { it.first == s }
        val out = ArrayList<RoadSign>()
        // The number belongs to a "SPEED LIMIT" above it. "YOUR SPEED" and the lower limits for trucks and nights are not your limit.
        val labels = known.filter { it.first == "LIMIT" || it.first == "SPEED" }.map { it.second }
        if (!has("YOUR") && !has("MINIMUM") && !has("TRUCKS") && !has("NIGHT")) good.firstNotNullOfOrNull { w ->
            val n = limit(w.text) ?: return@firstNotNullOfOrNull null
            n.takeIf { labels.any { l -> !w.road && w.cy > l.cy && w.top - l.bottom < l.h * 3f && abs(w.cx - l.cx) < maxOf(l.right - l.left, w.right - w.left) } || (labels.any { it === w }) }
        }?.let { out += RoadSign(SignKind.Limit, it) }
        when { has("SIGNAL") -> out += RoadSign(SignKind.Signal); has("STOP") && has("AHEAD") -> out += RoadSign(SignKind.StopAhead); has("STOP") -> out += RoadSign(SignKind.Stop) }
        if (has("SCHOOL")) out += RoadSign(SignKind.School) else if (has("XING") || has("CROSSING")) out += RoadSign(SignKind.Crossing)
        if (has("YIELD")) out += RoadSign(SignKind.Yield); if (has("WORK") && has("ROAD")) out += RoadSign(SignKind.Work)
        if (has("ONEWAY")) out += RoadSign(SignKind.OneWay); if (has("WRONG") && has("WAY")) out += RoadSign(SignKind.WrongWay); if (has("ENTER")) out += RoadSign(SignKind.NoEntry)
        if (has("KEEP") && has("CLEAR")) out += RoadSign(SignKind.KeepClear); if (has("MERGE")) out += RoadSign(SignKind.Merge); if (has("SLOW")) out += RoadSign(SignKind.Slow)
        return out
    }

    /** Whether "AHEAD" is among the words. */
    fun ahead(words: List<RoadWord>) = words.any { it.score >= 0.5f && word(it.text) == "AHEAD" }

    fun edits(a: String, b: String): Int {
        var p = IntArray(b.length + 1) { it }
        for (i in 1..a.length) { val n = IntArray(b.length + 1); n[0] = i; for (j in 1..b.length) n[j] = minOf(p[j] + 1, n[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); p = n }
        return p[b.length]
    }
}

/** What to show now: the limit you are under (null when none is known) and a sign just passed. */
data class SignsNow(val limit: Int? = null, val limitAtMs: Long = 0, val sign: RoadSign? = null, val signAtMs: Long = 0) {
    /** Clearly over the limit, not a needle's width: [mph] is your speed in the sign's unit. */
    fun over(mph: Float?) = limit != null && mph != null && mph >= limit + 5
}

/**
 * Signs over time. A sign counts once it was read the same way twice within a few seconds, so one misread frame says nothing. A limit is forgotten when
 * you turn off that road or after a while without seeing it again: an old limit is worse than none.
 */
class SignWatch {
    private data class Read(val sign: RoadSign, val atMs: Long)
    private val reads = ArrayDeque<Read>()
    private var stopAt = NEVER; private var aheadAt = NEVER; private var bearing: Float? = null; private var metres = 0f; private var lastMs = -1L
    var now = SignsNow(); private set

    /** You moved: how fast and which way. */
    fun move(atMs: Long, mps: Float?, heading: Float?) {
        val dt = if (lastMs < 0) 0f else ((atMs - lastMs) / 1000f).coerceIn(0f, 5f); lastMs = atMs
        if (mps != null && mps > 1f) metres += mps * dt
        if (now.limit == null) return
        if (heading != null && mps != null && mps >= 3f) { val b = bearing ?: heading.also { bearing = it }; if (turn(b, heading) > TURN && metres < TURN_WITHIN) forget() else if (metres >= TURN_WITHIN) { bearing = heading; walked += metres; metres = 0f } }
        if (now.limit != null && (walked + metres > FAR || atMs - now.limitAtMs > LONG_MS)) forget()
    }
    private var walked = 0f
    private fun forget() { now = now.copy(limit = null); bearing = null; walked = 0f; metres = 0f }

    /** One look. Returns a sign the moment it is sure of it. */
    fun feed(atMs: Long, words: List<RoadWord>): RoadSign? {
        val seen = SignText.read(words).toMutableList()
        // Painted one word at a time: "SIGNAL" goes by, then "AHEAD".
        if (seen.any { it.kind == SignKind.Stop }) stopAt = atMs
        if (SignText.ahead(words)) aheadAt = atMs
        if (abs(stopAt - aheadAt) < PAIR_MS && maxOf(stopAt, aheadAt) == atMs && seen.none { it.kind == SignKind.StopAhead }) { seen.removeAll { it.kind == SignKind.Stop }; seen += RoadSign(SignKind.StopAhead) }
        while (reads.isNotEmpty() && atMs - reads.first().atMs > AGAIN_MS) reads.removeFirst()
        var sure: RoadSign? = null
        for (s in seen) {
            // A word followed by "AHEAD" confirms itself: both had to be read.
            if (reads.any { it.sign == s && it.atMs != atMs } || (s.kind == SignKind.Signal && atMs - aheadAt < PAIR_MS)) sure = sure ?: s
            reads.addLast(Read(s, atMs))
        }
        // "AHEAD" comes after "SIGNAL" has gone under the car.
        if (sure == null && aheadAt == atMs && reads.any { it.sign.kind == SignKind.Signal }) sure = RoadSign(SignKind.Signal)
        sure ?: return null
        if (sure.kind == SignKind.Limit) { val same = now.limit == sure.value; now = now.copy(limit = sure.value, limitAtMs = atMs); bearing = null; walked = 0f; metres = 0f; return sure.takeIf { !same } }
        if (now.sign == sure && atMs - now.signAtMs < SAME_MS) return null
        now = now.copy(sign = sure, signAtMs = atMs); return sure
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE / 4
        const val AGAIN_MS = 3_500L; const val PAIR_MS = 4_000L; const val SAME_MS = 20_000L; const val SHOW_MS = 6_000L
        const val FAR = 5_000f; const val LONG_MS = 10 * 60_000L; const val TURN = 60f; const val TURN_WITHIN = 150f
        fun turn(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return if (d > 180f) 360f - d else d }
    }
}
