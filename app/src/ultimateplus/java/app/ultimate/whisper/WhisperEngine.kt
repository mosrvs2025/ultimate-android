package app.ultimate.whisper

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import app.ultimate.UltimateApp
import app.ultimate.mesh.MeshManager
import app.ultimate.orb.Fresh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** WHISPER's voice and ear on this phone. The microphone is on only while its page is showing; nothing it hears is kept, except a sound you name. */
class WhisperEngine(private val app: UltimateApp) {
    data class Bird(val id: String, val name: String, val call: Birdcall, val heardAt: Long, /** How loud it came in, in decibels. */ val loud: Float)
    data class Said(val from: String?, val text: String, val at: Long, val mine: Boolean = false, val open: Boolean = false, val sos: Boolean = false)
    enum class Check { Not, Running, Good, Weak, Deaf }
    data class State(val on: Boolean = false, val why: String? = null, val linked: Boolean = false, val birds: List<Bird> = emptyList(), val said: List<Said> = emptyList(), val sky: List<FloatArray> = emptyList(), val hum: Hum? = null, val humName: String? = null, val named: Map<String, List<Hum>> = emptyMap(),
        val speaking: Boolean = false, val asking: Boolean = false, val strangers: Int = 0, val check: Check = Check.Not, val music: Boolean = true, val lower: Boolean = false, val singing: Pair<String, Long>? = null, /** This phone's own song. */ val mine: Birdcall? = null)
    private val prefs = app.getSharedPreferences("whisper", Context.MODE_PRIVATE); private val mesh = MeshManager.get(app)
    private val _state = MutableStateFlow(State(named = Hums.read(prefs.getString("hums", "").orEmpty()), music = prefs.getBoolean("music", true))); val state: StateFlow<State> = _state.asStateFlow()
    private var scope: CoroutineScope? = null; private val ear = WhisperEar(); private val mouth = Mutex(); @Volatile private var deafUntil = 0L; @Volatile private var self = false; private var talk: WhisperTalk? = null; private var me = ""

    private fun names() = mesh.state.value.known.associate { it.id to mesh.label(it.id, it.name) }

    fun start() {
        if (scope != null) return; val s = CoroutineScope(SupervisorJob() + Dispatchers.Default); scope = s; me = mesh.store.nodeId; val code = mesh.store.loadCode(); talk = code?.let { WhisperTalk(it, me) }
        _state.update { it.copy(mine = Birdcall.of(me, android.os.Build.MODEL), linked = talk != null, why = null, birds = emptyList(), strangers = 0) }; s.launch(Dispatchers.IO) { listen() }
    }
    fun stop() { scope?.cancel(); scope = null; ear.clear(); _state.update { it.copy(on = false, asking = false, speaking = false, sky = emptyList(), lower = false, hum = null, humName = null) } }

    @SuppressLint("MissingPermission")
    private suspend fun listen() {
        val size = maxOf(AudioRecord.getMinBufferSize(WhisperCode.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), BLOCK * 8)
        val rec = listOf(MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.VOICE_RECOGNITION).firstNotNullOfOrNull { s -> runCatching { AudioRecord(s, WhisperCode.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size) }.getOrNull()?.let { if (it.state == AudioRecord.STATE_INITIALIZED) it else { it.release(); null } } }
        if (rec == null) { _state.update { it.copy(why = "The microphone didn't open. Another app may be using it.") }; return }
        val low = Lower(); var out: AudioTrack? = null; val pcm = ShortArray(BLOCK); val window = FloatArray(Spectrum.SIZE); var filled = 0; val frames = ArrayDeque<FloatArray>(); var looks = 0
        try { rec.startRecording(); _state.update { it.copy(on = true) }
            while (scope?.isActive == true) { var n = 0; while (n < BLOCK) { val k = rec.read(pcm, n, BLOCK - n); if (k <= 0) break; n += k }; if (n < BLOCK) { _state.update { it.copy(on = false, why = "The microphone stopped. Open this page again.") }; break }
                val x = FloatArray(BLOCK) { pcm[it] / 32_768f }; val now = System.currentTimeMillis(); val own = now < deafUntil
                if (own && !self) ear.clear() else for (h in ear.feed(x)) got(h, x, now)
                if (_state.value.lower && !own) { val t = out ?: track(BLOCK * 6, stream = true, rate = WhisperCode.RATE, stereo = false)?.also { it.play(); out = it }; val y = low.of(x); t?.write(ShortArray(BLOCK) { (y[it] * 32_000).toInt().toShort() }, 0, BLOCK, AudioTrack.WRITE_NON_BLOCKING) } else out?.let { runCatching { it.stop() }; it.release(); out = null }
                // A line of the picture for every full window, and now and then a look for something steady in it.
                var i = 0; while (i < BLOCK) { val take = minOf(BLOCK - i, Spectrum.SIZE - filled); x.copyInto(window, filled, i, i + take); filled += take; i += take; if (filled == Spectrum.SIZE) { filled = 0; val f = Spectrum.of(window); if (!own) frames.addLast(f); while (frames.size > 16) frames.removeFirst(); val line = line(f); _state.update { it.copy(sky = (it.sky + line).takeLast(LINES)) }
                    if (++looks % 8 == 0 && frames.size >= 12) { val h = Hums.of(frames.toList()); val w = h?.let { Hums.which(it, _state.value.named) }; _state.update { it.copy(hum = h, humName = w?.first) } } } } }
        } catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; _state.update { it.copy(on = false, why = "The microphone stopped. Open this page again.") } } finally { runCatching { rec.stop() }; rec.release(); out?.let { runCatching { it.stop() }; it.release() } }
    }
    /** 96 steps from 14 to 22 kHz, 0 to 1. */
    private fun line(f: FloatArray) = FloatArray(STEPS) { k -> val a = ((LOW + (HIGH - LOW) * k / STEPS) / Spectrum.HZ).toInt(); val b = ((LOW + (HIGH - LOW) * (k + 1) / STEPS) / Spectrum.HZ).toInt().coerceAtLeast(a + 1); var top = -200f; for (i in a until b) top = maxOf(top, f[i]); ((top + 105) / 60).coerceIn(0f, 1f) }

    private fun got(h: WhisperCode.Heard, x: FloatArray, now: Long) {
        if (self) { _state.update { it.copy(check = if (h.fixed <= 2) Check.Good else Check.Weak) }; return }
        val t = talk; val names = names(); val loud = _state.value.sky.takeLast(6).maxOfOrNull { l -> l.max() }?.let { it * 60 - 105 } ?: -100f
        when (val c = WhisperTalk.read(h)) {
            // Everyone answers in turn, by their place in the list, so two never speak at once.
            is Call.Who -> if (t != null) { val turn = (names.keys + me).toSortedSet().indexOf(me); say(t.answer(c), after = FIRST + turn * SLOT) }
            is Call.Me -> { val id = t?.who(c, names.keys, now); if (id == null) _state.update { it.copy(strangers = it.strangers + 1) } else { val call = Birdcall.of(id, names[id].orEmpty()); _state.update { s -> s.copy(birds = (s.birds.filter { it.id != id } + Bird(id, names[id].orEmpty(), call, now, loud)).sortedByDescending { it.loud }) }; sing(id, call); Fresh.did(app, "whisper") } }
            is Call.Private -> t?.open(c, names.keys, now)?.let { (from, text) -> hear(Said(from?.let { names[it] }, text, now)); from?.let { sing(it, Birdcall.of(it, names[it].orEmpty())) } }
            is Call.Open -> hear(Said(null, c.text, now, open = true))
            is Call.Sos -> { hear(Said(null, c.text, now, open = true, sos = true)) }
            null -> Unit }
    }
    private fun hear(s: Said) = _state.update { it.copy(said = (it.said + s).takeLast(30)) }
    private fun sing(id: String, call: Birdcall) { _state.update { it.copy(singing = id to System.currentTimeMillis()) }; if (_state.value.music) aloud(call) }

    // ---- speaking

    private fun say(c: Call, after: Long = 0, testing: Boolean = false, then: () -> Unit = {}) { scope?.launch { delay(after); mouth.withLock { val w = WhisperTalk.write(c); val long = w.size * 1000L / WhisperCode.RATE; val t = track(w.size, stream = false, rate = WhisperCode.RATE, stereo = false) ?: return@withLock
        try { t.write(ShortArray(w.size) { (w[it] * 32_767).toInt().toShort() }, 0, w.size); self = testing; if (!testing) deafUntil = System.currentTimeMillis() + long + 200; _state.update { it.copy(speaking = true) }; t.play(); delay(long + 250) } finally { _state.update { it.copy(speaking = false) }; runCatching { t.stop() }; t.release() } }; then() } }
    fun whosThere() { val t = talk ?: return; _state.update { it.copy(asking = true, birds = emptyList()) }; say(t.ask(System.currentTimeMillis())); scope?.launch { delay(2_500 + FIRST + SLOT * (names().size + 1)); _state.update { it.copy(asking = false) } } }
    fun send(text: String, open: Boolean) { val t = talk; val now = System.currentTimeMillis(); if (text.isBlank() || (!open && t == null)) return; val cut = WhisperTalk.cut(text, if (open) WhisperCode.MOST else WhisperTalk.TEXT); hear(Said(null, cut, now, mine = true, open = open)); say(if (open || t == null) Call.Open(cut) else t.seal(cut, now)) }
    /** Three times over, since nobody may be close at the first. */
    fun sos(text: String) { val s = Call.Sos(WhisperTalk.cut(text, WhisperCode.MOST)); hear(Said(null, s.text, System.currentTimeMillis(), mine = true, open = true, sos = true)); repeat(3) { say(s) } }
    /** Says something and listens for it with its own ear: does this phone reach that high? */
    fun check() { _state.update { it.copy(check = Check.Running) }; ear.clear(); say(Call.Open("test"), testing = true) { scope?.launch { delay(900); self = false; _state.update { it.copy(check = if (it.check == Check.Running) Check.Deaf else it.check) } } } }
    fun aloud(call: Birdcall) = play(listOf(Choir.Part(call, 0.02)), call.seconds + 1.2)
    /** Everyone who is here, one after the other and then over each other: the more there are, the richer it gets. */
    fun choir() { val b = _state.value.birds.map { it.call } + listOfNotNull(_state.value.mine); if (b.isEmpty()) return; var at = 0.02; val parts = ArrayList<Choir.Part>(); repeat(3) { for (c in b) { parts += Choir.Part(c, at); at += c.seconds * 0.55 } }; play(parts, parts.maxOf { it.at + it.call.seconds } + 1.6) }
    private fun play(parts: List<Choir.Part>, long: Double) { scope?.launch { val x = Choir.mix(parts, long, false); val t = track(x.size, stream = false, rate = Choir.RATE, stereo = true) ?: return@launch; try { t.write(ShortArray(x.size) { (x[it] * 32_000).toInt().toShort() }, 0, x.size); t.play(); delay(x.size * 500L / Choir.RATE + 100) } finally { runCatching { t.stop() }; t.release() } } }

    fun music(on: Boolean) { prefs.edit().putBoolean("music", on).apply(); _state.update { it.copy(music = on) } }
    fun lower(on: Boolean) = _state.update { it.copy(lower = on) }
    fun name(n: String) { val h = _state.value.hum ?: return; val name = n.trim().take(30); if (name.isEmpty()) return; keep(_state.value.named.let { it + (name to (it[name].orEmpty() + h).takeLast(6)) }) }
    fun forget(n: String) = keep(_state.value.named - n)
    private fun keep(m: Map<String, List<Hum>>) { prefs.edit().putString("hums", Hums.write(m)).apply(); _state.update { it.copy(named = m, humName = it.hum?.let { h -> Hums.which(h, m)?.first }) } }

    /** [size] in samples for each ear together. */
    private fun track(size: Int, stream: Boolean, rate: Int, stereo: Boolean): AudioTrack? = runCatching { AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(if (stereo) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO).build()).setTransferMode(if (stream) AudioTrack.MODE_STREAM else AudioTrack.MODE_STATIC).setBufferSizeInBytes(size * 2).build() }.getOrNull()
    /** Whether the media volume is too low for another phone to hear. */
    fun quiet(): Boolean = app.getSystemService(AudioManager::class.java).let { it.getStreamVolume(AudioManager.STREAM_MUSIC) < it.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * 0.5f }

    companion object { const val BLOCK = 4_800; const val STEPS = 96; const val LINES = 60; const val LOW = 14_000.0; const val HIGH = 22_000.0; /** After speaking, a phone is deaf for a moment. The others wait that out, so nobody is missed. */ const val FIRST = 600L; const val SLOT = 1_650L }
}
