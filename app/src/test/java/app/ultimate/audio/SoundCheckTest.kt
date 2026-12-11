package app.ultimate.audio

import app.ultimate.audio.model.AudioSettings
import app.ultimate.audio.model.OutFormat
import app.ultimate.audio.model.SilenceShortener
import app.ultimate.audio.model.SoundCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** Synthetic sound only: talking-like bursts with pauses, a held chord, and stereo that is or isn't really stereo. */
class SoundCheckTest {
    private val rate = 16_000
    private val noise = java.util.Random(7)

    /** Syllables (about 4 a second, each a 150 ms rise and fall of a buzzy 180 Hz voice), words, and a 2.5 s pause every 6 s. */
    private fun talk(seconds: Int): DoubleArray = DoubleArray(rate * seconds) { i ->
        val t = i.toDouble() / rate
        val inPause = (t % 6.0) > 3.5
        val syl = (t * 4.0) % 1.0
        val env = if (inPause || syl > 0.6) 0.0 else sin(PI * syl / 0.6).let { it * it }
        val voice = sin(2 * PI * 180 * t) + 0.5 * sin(2 * PI * 360 * t) + 0.3 * sin(2 * PI * 540 * t)
        0.25 * env * voice + noise.nextGaussian() * 0.0005
    }

    /** A held chord with a gentle swell: music doesn't keep dropping out. */
    private fun chord(seconds: Int): DoubleArray = DoubleArray(rate * seconds) { i ->
        val t = i.toDouble() / rate
        (0.8 + 0.2 * sin(2 * PI * 0.5 * t)) * 0.15 * (sin(2 * PI * 262 * t) + sin(2 * PI * 330 * t) + sin(2 * PI * 392 * t))
    }

    private fun pcm(l: DoubleArray, r: DoubleArray? = null): ShortArray {
        val ch = if (r == null) 1 else 2
        return ShortArray(l.size * ch) { k ->
            val v = if (ch == 1) l[k] else if (k % 2 == 0) l[k / 2] else r!![k / 2]
            (v.coerceIn(-1.0, 1.0) * 32767).toInt().toShort()
        }
    }

    private fun check(samples: ShortArray, channels: Int) =
        SoundCheck.Meter(rate, channels).apply { samples.toList().chunked(4096).forEach { c -> feed(c.toShortArray(), c.size) } }.result()

    @Test fun hearsTalkingAsTalkingAndAChordAsMusic() {
        val t = check(pcm(talk(30)), 1)
        val m = check(pcm(chord(30)), 1)
        assertTrue("talk ${t.lowEnergyShare}", t.speech)
        assertFalse("chord ${m.lowEnergyShare}", m.speech)
        assertFalse(t.stereo); assertFalse(t.sameChannels)
    }

    @Test fun stereoThatIsReallyMonoIsNoticed() {
        val v = talk(20)
        assertTrue(check(pcm(v, v.copyOf()), 2).sameChannels)
        // A whisper of difference (about -37 dB) still counts as the same sound.
        assertTrue(check(pcm(v, DoubleArray(v.size) { v[it] + 0.003 * sin(it * 0.01) }), 2).sameChannels)
        // A different instrument on each side is real stereo.
        val other = chord(20)
        assertFalse(check(pcm(v, other), 2).sameChannels)
    }

    @Test fun pauseShareMatchesWhatTheShortenerTakesOut() {
        val r = check(pcm(talk(60)), 1)
        // Every 6 s: a 2.5 s pause (plus the end of the last syllable) of which 0.7 s is kept, so roughly 1.9 / 6 ≈ 30%.
        assertEquals(0.31, r.pauseShare, 0.06)
        val shortener = SilenceShortener(rate, 1, r.quietDb)
        val input = pcm(talk(60))
        var out = 0
        input.toList().chunked(3000).forEach { c -> out += shortener.process(c.toShortArray(), c.size).second }
        out += shortener.finish().second
        assertEquals(input.size - shortener.removedBlocks * (rate / 100), out.toLong())
        assertEquals(r.pauseShare, shortener.removedMs / 60_000.0, 0.03)
        assertEquals(10, shortener.pauses)
    }

    @Test fun shortPausesAndLoudSoundPassUntouched() {
        // A 1 s pause between two tones: under the minimum, so not a sample is lost, and order is kept.
        val tone = DoubleArray(rate) { sin(2 * PI * 440 * it / rate) * 0.3 }
        val signal = tone + DoubleArray(rate) + tone
        val input = pcm(signal)
        val s = SilenceShortener(rate, 1, -45f)
        val (a, n) = s.process(input, input.size)
        val (b, m) = s.finish()
        val out = a.copyOf(n) + b.copyOf(m)
        assertTrue(out.contentEquals(input))
        assertEquals(0L, s.removedMs)
    }

    @Test fun aVeryLongPauseKeepsOnlyItsEdgesAndStaysStereo() {
        val tone = DoubleArray(rate) { sin(2 * PI * 440 * it / rate) * 0.3 }
        val signal = tone + DoubleArray(rate * 600) + tone   // ten minutes of nothing
        val input = pcm(signal, signal)
        val s = SilenceShortener(rate, 2, -45f)
        var out = 0
        input.toList().chunked(8192).forEach { c -> out += s.process(c.toShortArray(), c.size).second }
        out += s.finish().second
        assertEquals(2 * (2 * rate + rate * SilenceShortener.KEEP_MS / 1000).toInt(), out)
        assertEquals(1, s.pauses)
        assertEquals(0, out % 2)
    }

    @Test fun suggestsOpusForTalkingAndHighQualityMp3ForMusic() {
        val base = AudioSettings(speed = 1.5f, trimStartMs = 1000)
        val talk = SoundCheck.Result(speech = true, sameChannels = true, stereo = true, pauseShare = 0.1, quietDb = -45f, lowEnergyShare = 0.5, heardMs = 120_000)
        val opus = SoundCheck.suggest(talk, base, opus = true)
        assertEquals(OutFormat.Opus, opus.format); assertEquals(24, opus.kbps); assertTrue(opus.mono)
        assertEquals(1.5f, opus.speed); assertEquals(1000L, opus.trimStartMs)
        assertEquals(32, SoundCheck.suggest(talk.copy(sameChannels = false), base, opus = true).kbps)
        assertFalse(SoundCheck.suggest(talk.copy(sameChannels = false), base, opus = true).mono)
        val mp3 = SoundCheck.suggest(talk, base, opus = false)
        assertEquals(OutFormat.Mp3, mp3.format); assertEquals(7, mp3.vbr)
        val music = SoundCheck.suggest(talk.copy(speech = false, sameChannels = false), base, opus = true)
        assertEquals(OutFormat.Mp3, music.format); assertEquals(2, music.vbr); assertFalse(music.mono)
        assertEquals("Mostly talking · the same sound in both channels · about 10% long pauses", SoundCheck.describe(talk))
    }

    @Test fun samplesSpreadThroughLongFiles() {
        assertEquals(listOf(0L), SoundCheck.sampleStarts(60_000))
        val starts = SoundCheck.sampleStarts(8 * 3_600_000L)
        assertEquals(SoundCheck.SAMPLES, starts.size)
        assertEquals(0L, starts.first()); assertEquals(8 * 3_600_000L - SoundCheck.SAMPLE_MS, starts.last())
    }
}
