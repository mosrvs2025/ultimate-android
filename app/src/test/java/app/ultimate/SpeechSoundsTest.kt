package app.ultimate

import app.ultimate.voice.say.SayNumber
import app.ultimate.voice.say.SoundList
import app.ultimate.voice.say.SpeechSounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SpeechSoundsTest {
    private val file = listOf(File("src/speech/assets/voice/sounds.txt"), File("app/src/speech/assets/voice/sounds.txt")).first { it.exists() }
    private val list = SoundList(file.readBytes()); private val sounds = SpeechSounds(list)

    @Test fun `every word in the list is found, and no other`() {
        val lines = file.readLines(); lines.indices.filter { it % 97 == 0 || it < 5 || it > lines.size - 5 }.forEach { i -> val (w, s) = lines[i].split('\t'); assertEquals(w, s, list[w]) }
        listOf("", "zzzzq", "alfi", "alfiee", "0", "~").forEach { assertNull(it, list[it]) }
        // The model knows every sound in it; an unknown one would be dropped without a word.
        val odd = lines.flatMap { it.substringAfter('\t').split('|').mapIndexed { i, s -> if (i == 0) s else s.drop(1) } }.firstOrNull { SpeechSounds.ids(it).size != it.length + 2 }; assertNull(odd, odd)
    }

    @Test fun `numbers are said like people say them`() {
        mapOf("5:30 PM" to "five thirty P M", "5:05" to "five oh five", "7 am" to "seven A M", "18%" to "eighteen percent", "$4.50" to "four dollars and fifty cents", "$1" to "one dollar", "24th" to "twenty fourth", "2026" to "twenty twenty six",
            "1,204 likes" to "one thousand two hundred four likes", "12.5 miles" to "twelve point five miles", "1.2K" to "one point two thousand", "3rd" to "third", "100" to "one hundred", "-4" to "minus four", "007" to "zero zero seven", "5, 6" to "five, six").forEach { (a, b) -> assertEquals(b, SayNumber.spell(a)) }
    }

    @Test fun `words sound right`() {
        assertEquals("ði ˈæpᵊl", sounds.of("the apple")); assertEquals("ðə tˈAbᵊl", sounds.of("the table"))
        assertEquals("fˈIv pˈipᵊl lˈIkt jʊɹ lˈAɾəst vˈɪdiO.", sounds.of("5 people liked your latest video."))
        assertEquals("ˌIm ˈælfi.", sounds.of("I’m Alfie.")); assertTrue(sounds.of("Splat! A little help?").endsWith("hˈɛlp?"))
        // Endings the list doesn't hold, and names nobody listed.
        listOf("Aetheris", "Xochitl", "bemoing", "squeezeboxes", "USB", "ThriftScouter").forEach { w -> val s = sounds.of(w); assertTrue("$w $s", s.any { it in SpeechSounds.VOWELS } && SpeechSounds.ids(s).size == s.length + 2) }
    }

    @Test fun `long answers are said in pieces`() {
        assertEquals(listOf("One thing is this.", "And another thing is that."), SpeechSounds.split("One thing is this. And another thing is that."))
        val long = "You drove to the store, then to the park, then all the way across town to see your friend, and after that you came home by the long road because the short one was closed, and it took an hour."
        SpeechSounds.split(long).let { p -> assertTrue(p.size > 1 && p.all { it.length <= 170 }); assertEquals(long, p.joinToString(" ")) }
        assertEquals(emptyList<String>(), SpeechSounds.split("... !")); assertTrue(SpeechSounds.split("x".repeat(400)).all { it.length <= 171 })
    }
}
