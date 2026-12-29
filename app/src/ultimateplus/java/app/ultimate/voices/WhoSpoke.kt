package app.ultimate.voices

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.ultimate.alfie.ModelFile
import app.ultimate.karaoke.Fft
import app.ultimate.speech.TranscriptDoc
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** pyannote segmentation 3.0 (MIT): when someone talks, and when somebody else does. */
internal object TurnsFile : ModelFile("https://huggingface.co/csukuangfj/sherpa-onnx-pyannote-segmentation-3-0/resolve/9403a6902bb58e3d5ae8c7e77c3422de279db2e0/model.onnx",
    "voice-turns.onnx", 5_992_913L, "220ad67ca923bef2fa91f2390c786097bf305bceb5e261d4af67b38e938e1079", "voices-turns", 2_700_000_000L) {
    override val title get() = "Who said what"
    override val why = "So your phone can tell voices apart in a recording."
}

/** WeSpeaker ResNet34-LM (CC BY 4.0): what makes one voice sound unlike another. */
internal object SoundFile : ModelFile("https://huggingface.co/csukuangfj/speaker-embedding-models/resolve/7829dca2f727a909e19d85983779c16db91a8f98/wespeaker_en_voxceleb_resnet34_LM.onnx",
    "voice-sound.onnx", 26_530_589L, "ce2c5db3fb2c438f1d58de35577c951bc27ea0d41ef74968de4a480a1a59e39b", "voices-sound", 2_700_000_000L) {
    override val title get() = "Who said what"
    override val why = "So your phone can tell voices apart in a recording."
}

/** The two questions asked of a piece of sound. */
internal interface Hearing : AutoCloseable {
    /** For ten seconds at 16 kHz: for every moment, which of three people (bits 1, 2, 4) are talking. Who is who starts over in every piece. */
    fun turns(ten: FloatArray): IntArray
    /** A direction that is alike for the same voice. Length one. Null when the piece is too short to say. */
    fun voice(x: FloatArray): FloatArray?
    override fun close() = Unit
}

internal class OnnxHearing(turns: File, sound: File) : Hearing {
    private val env = OrtEnvironment.getEnvironment()
    private fun open(f: File) = OrtSession.SessionOptions().use { o -> o.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().div(2).coerceIn(1, 4)); env.createSession(f.absolutePath, o) }
    private val t = open(turns)
    private val s = open(sound)

    override fun turns(ten: FloatArray): IntArray = OnnxTensor.createTensor(env, FloatBuffer.wrap(ten), longArrayOf(1, 1, ten.size.toLong())).use { x ->
        t.run(mapOf("x" to x)).use { r ->
            val y = (r[0] as OnnxTensor).floatBuffer
            IntArray(y.remaining() / 7) { m -> BITS[(0 until 7).maxBy { y.get(m * 7 + it) }] }
        }
    }

    override fun voice(x: FloatArray): FloatArray? {
        val f = Mel.of(x) ?: return null
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(f), longArrayOf(1, (f.size / Mel.BINS).toLong(), Mel.BINS.toLong())).use { q ->
            s.run(mapOf("feats" to q)).use { r -> val b = (r[0] as OnnxTensor).floatBuffer; FloatArray(b.remaining()).also { b.get(it) } }
        }.takeIf { v -> v.all { it.isFinite() } }?.let(Voices::unit)
    }

    override fun close() { runCatching { t.close() }; runCatching { s.close() } }

    /** The model answers with one of seven: nobody, one of three, or two of them at once. */
    private companion object { val BITS = intArrayOf(0, 1, 2, 4, 3, 5, 6) }
}

/** Kaldi's log mel bands, the way the voice model was taught: 25 ms every 10 ms, 80 bands, the average taken off. */
internal object Mel {
    const val BINS = 80
    private const val WIN = 400
    private const val HOP = 160
    private const val N = 512
    private val hamming = FloatArray(WIN) { (0.54 - 0.46 * cos(2 * PI * it / (WIN - 1))).toFloat() }
    private fun mel(hz: Double) = 1127.0 * ln(1 + hz / 700)
    private val bank: Array<FloatArray> = run {
        val low = mel(20.0); val step = (mel(8000.0) - low) / (BINS + 1)
        Array(BINS) { b ->
            val l = low + b * step
            FloatArray(N / 2) { k -> val m = mel(k * 16000.0 / N); max(0.0, min((m - l) / step, (l + 2 * step - m) / step)).toFloat() }
        }
    }

    fun of(x: FloatArray): FloatArray? {
        if (x.size < WIN + HOP * 10) return null
        val n = 1 + (x.size - WIN) / HOP
        val out = FloatArray(n * BINS); val re = FloatArray(N); val im = FloatArray(N); val fft = Fft(N)
        for (t in 0 until n) {
            var mean = 0f
            for (i in 0 until WIN) mean += x[t * HOP + i]
            mean /= WIN
            re.fill(0f); im.fill(0f)
            for (i in 0 until WIN) {
                val now = (x[t * HOP + i] - mean) * 32768f
                val before = (x[t * HOP + max(0, i - 1)] - mean) * 32768f
                re[i] = (now - 0.97f * before) * hamming[i]
            }
            fft.turn(re, im, false)
            for (b in 0 until BINS) {
                var e = 0f; val w = bank[b]
                for (k in 0 until N / 2) if (w[k] > 0f) e += w[k] * (re[k] * re[k] + im[k] * im[k])
                out[t * BINS + b] = ln(max(e, 1.1920929e-7f))
            }
        }
        for (b in 0 until BINS) { var m = 0.0; for (t in 0 until n) m += out[t * BINS + b]; val a = (m / n).toFloat(); for (t in 0 until n) out[t * BINS + b] -= a }
        return out
    }
}

/** One of the up to three people heard in one ten-second piece: when they talk, and how they sound. */
internal class Heard(val piece: Int, val at: Int, val talks: BooleanArray, val alone: Int, val sound: FloatArray?)

/** Somebody talking, without a name: [who] counts from 0 in the order they are first heard. */
internal data class Turn(val startMs: Long, val endMs: Long, val who: Int)

/**
 * Tells voices apart in a recording. It never says who a person is: it only finds which parts sound like the same voice.
 * What it hears of a voice stays in memory while the page is open and is never written down.
 */
internal object Voices {
    const val RATE = 16_000
    const val TEN = RATE * 10
    const val STEP = RATE * 5
    /** One moment of the first model, in samples, and where the first one begins. */
    const val MOMENT = 270
    private const val FIRST = 360
    /** How far apart two groups may sound and still be one voice. Measured: 0.6 to 0.75 gave the right number of people in all 18 tries. */
    const val APART = 0.68f
    private const val MOST = 1500

    fun unit(v: FloatArray): FloatArray { var s = 0f; for (a in v) s += a * a; val n = sqrt(s).coerceAtLeast(1e-9f); return FloatArray(v.size) { v[it] / n } }
    fun dot(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in a.indices) s += a[i] * b[i]; return s }

    /** How many pieces a recording of [samples] has. */
    fun pieces(samples: Long): Int = if (samples <= TEN) 1 else ((samples - TEN + STEP - 1) / STEP + 1).toInt()

    /** Listens to piece number [piece], whose ten seconds are [ten] (silence past the end). */
    fun hear(h: Hearing, piece: Int, ten: FloatArray): List<Heard> {
        val bits = h.turns(ten); val out = ArrayList<Heard>(3)
        for (p in 0..2) {
            val bit = 1 shl p
            val talks = BooleanArray(bits.size) { bits[it] and bit != 0 }; val all = talks.count { it }
            if (all < 18) continue
            val alone = bits.count { it == bit }
            // Only where nobody else talks, unless that leaves less than a second.
            val use = if (alone >= 60) alone else all
            var sound: FloatArray? = null
            if (use >= 24) {
                val x = FloatArray(use * MOMENT); var n = 0
                for (i in bits.indices) if (if (alone >= 60) bits[i] == bit else talks[i]) for (k in 0 until MOMENT) { val s = i * MOMENT + FIRST + k; if (s < ten.size) x[n++] = ten[s] }
                sound = h.voice(x.copyOf(n))
            }
            out += Heard(piece, piece * STEP, talks, use, sound)
        }
        return out
    }

    /** The voices found: one direction each. [people] says how many there are when the person told us; 0 lets it decide. */
    fun group(heard: List<Heard>, people: Int = 0): List<FloatArray> {
        var use = heard.filter { it.sound != null && it.alone >= 60 }.ifEmpty { heard.filter { it.sound != null } }
        if (use.isEmpty()) return emptyList()
        // Hours of talk: every so many are enough to know the voices, and memory stays small.
        if (use.size > MOST) { val s = use; use = List(MOST) { s[(it.toLong() * s.size / MOST).toInt()] } }
        val n = use.size
        val far = Array(n) { i -> FloatArray(n) { j -> if (i == j) 9f else if (use[i].piece == use[j].piece) 2f else (1 - dot(use[i].sound!!, use[j].sound!!)).coerceIn(0f, 2f) } }
        val size = IntArray(n) { 1 }; val talk = FloatArray(n) { use[it].alone * MOMENT / RATE.toFloat() / 2 }; val live = BooleanArray(n) { true }
        val near = IntArray(n) { i -> far[i].indices.minBy { far[i][it] } }
        val real = min(2.5f, talk.sum() * 0.1f)
        val into = IntArray(n - 1); val from = IntArray(n - 1); val at = FloatArray(n - 1); val big = IntArray(n)
        big[0] = talk.count { it >= real }
        for (s in 0 until n - 1) {
            var a = -1
            for (i in 0 until n) if (live[i] && (a < 0 || far[i][near[i]] < far[a][near[a]])) a = i
            val b = near[a]; into[s] = a; from[s] = b; at[s] = far[a][b]
            big[s + 1] = big[s] - (if (talk[a] >= real) 1 else 0) - (if (talk[b] >= real) 1 else 0) + (if (talk[a] + talk[b] >= real) 1 else 0)
            for (k in 0 until n) if (live[k] && k != a && k != b) { val d = (far[a][k] * size[a] + far[b][k] * size[b]) / (size[a] + size[b]); far[a][k] = d; far[k][a] = d }
            size[a] += size[b]; talk[a] += talk[b]; live[b] = false
            for (k in 0 until n) if (live[k]) { far[k][b] = 9f; if (k == a || near[k] == a || near[k] == b) near[k] = far[k].indices.minBy { far[k][it] } }
        }
        val steps = if (people > 0) (n - 1 downTo 0).firstOrNull { big[it] == people } ?: (0 until n).maxWith(compareBy({ -kotlin.math.abs(big[it] - people) }, { it })) else at.indices.count { at[it] <= APART }
        val of = IntArray(n) { it }
        for (s in steps - 1 downTo 0) of[from[s]] = of[into[s]]
        val groups = use.indices.groupBy { of[it] }.values
        fun sec(g: List<Int>) = g.sumOf { use[it].alone.toDouble() } * MOMENT / RATE / 2
        val keep = groups.filter { sec(it) >= real }.ifEmpty { listOf(groups.maxBy(::sec)) }
        return keep.map { g -> val v = FloatArray(use[0].sound!!.size); for (i in g) for (k in v.indices) v[k] += use[i].sound!![k]; unit(v) }
    }

    /** Who talks when, from everything heard and the [voices] found in it. */
    fun turns(heard: List<Heard>, voices: List<FloatArray>, samples: Long): List<Turn> {
        if (voices.isEmpty()) return emptyList()
        val n = (samples / MOMENT).toInt() + 1; val votes = Array(voices.size) { ByteArray(n) }
        for ((_, group) in heard.groupBy { it.piece }) {
            val taken = HashSet<Int>()
            for (h in group.sortedByDescending { it.alone }) {
                val s = h.sound ?: continue
                val order = voices.indices.sortedByDescending { dot(s, voices[it]) }
                // Two people in one piece are never the same voice.
                val v = order.firstOrNull { it !in taken } ?: order[0]
                taken += v; val f = (h.at.toLong() + MOMENT / 2).div(MOMENT).toInt()
                for (i in h.talks.indices) if (h.talks[i] && f + i < n) votes[v][f + i]++
            }
        }
        val first = LinkedHashMap<Int, Int>(); val out = ArrayList<Turn>(); var from = 0; var now = -1
        for (i in 0..n) {
            val w = if (i == n) -1 else voices.indices.maxBy { votes[it][i].toInt() }.takeIf { votes[it][i] > 0 } ?: -1
            if (w == now) continue
            if (now >= 0) out += Turn(ms(from), ms(i), first.getOrPut(now) { first.size })
            from = i; now = w
        }
        return out
    }

    private fun ms(moment: Int) = (moment.toLong() * MOMENT + FIRST) * 1000 / RATE

    /**
     * Writes the turns into a transcript. Every line gets the voice heard most during it. Names given before stay with the voice
     * that has most of the lines they were on. Words are never touched.
     */
    fun write(d: TranscriptDoc, turns: List<Turn>): TranscriptDoc {
        val people = (turns.maxOfOrNull { it.who } ?: -1) + 1
        if (people == 0) return d
        val share = d.lines.map { l -> LongArray(people).also { s -> for (t in turns) { val o = min(t.endMs, l.endMs) - max(t.startMs, l.startMs); if (o > 0) s[t.who] += o } } }
        val name = arrayOfNulls<String>(people)
        val pairs = d.speakers.indices.flatMap { sp -> (0 until people).map { w -> Triple(sp, w, d.lines.indices.sumOf { if (d.lines[it].speaker == sp) share[it][w] else 0L }) } }
        val used = HashSet<Int>()
        for ((sp, w, ms) in pairs.sortedByDescending { it.third }) if (ms > 0 && sp !in used && name[w] == null && !GENERIC.matches(d.speakers[sp])) { name[w] = d.speakers[sp]; used += sp }
        return d.copy(speakers = List(people) { name[it] ?: "Speaker ${it + 1}" },
            lines = d.lines.mapIndexed { i, l -> val w = share[i].indices.maxBy { share[i][it] }; l.copy(speaker = if (share[i][w] > 0) w else null) })
    }

    private val GENERIC = Regex("Speaker \\d+")
}
