package app.ultimate.voice

import app.ultimate.alfie.BrainTalk
import app.ultimate.alfie.Measure
import app.ultimate.alfie.Note
import app.ultimate.alfie.NoteKind
import app.ultimate.alfie.Notes
import app.ultimate.insights.AlfieCheck
import app.ultimate.insights.AlfieLog
import app.ultimate.insights.AlfieReport
import app.ultimate.insights.AlfieTurn
import app.ultimate.insights.BrainRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Talk that only sounds like an order does nothing. All of it is made up. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class)
class LooseTalkTest {
    private val p = VoiceParser(emptyList())
    @Test fun talkIsNotAPlaceToGo() {
        for (s in listOf("I have an easy way to turn that off too", "I gotta turn I have an easy way to turn that off too", "there's no way to know", "there is a better way to do this", "that's the way to go", "I drive to school every day", "we usually head to the lake"))
            assertFalse(s, p.parse(s) is Say.Go)
        for ((s, to) in listOf("what's the fastest way to the airport" to "airport", "show me the way to Riverside Park" to "riverside park", "directions to Target" to "target", "give me the best route to the library" to "library", "I want to go to Riverside Park" to "riverside park"))
            assertTrue("$s -> ${p.parse(s)}", (p.parse(s) as? Say.Go)?.to?.contains(to) == true)
    }
    @Test fun aGuessNeedsYourWords() {
        for ((c, s) in listOf("record my screen" to "maybe I hit something can you see the screen", "take me to Walmart" to "my day was long", "open Spotify" to "what a mess", "call Sam" to "my phone is hot", "turn on flashlight" to "I like this", "goodnight" to "that was good", "play Drake" to "he is tall")) assertFalse("$c / $s", BrainTalk.holds(c, s))
        for ((c, s) in listOf("record my screen" to "can you capture my screen", "take me to Walmart" to "I need to be at Walmart", "take me to work" to "my shift starts soon", "call my brother" to "ring my brother", "turn on flashlight" to "it's pitch black in this garage", "note milk and bread" to "write down milk and bread",
            "goodnight" to "ok I'm going to sleep", "remind me to go to the dentist at 3" to "make sure I go to the dentist at 3", "play some music" to "I need some tunes", "where did I park" to "I forgot where I left the truck")) assertTrue("$c / $s", BrainTalk.holds(c, s))
    }
    /** Every example he learns the commands from still gets through. */
    @Test fun hisOwnExamplesHold() { for ((s, c) in BrainTalk.EXAMPLES) if (c != "CHAT") assertTrue("$s -> $c", BrainTalk.holds(c, s)) }
    @Test fun whatHeSees() {
        for (s in listOf("Okay so maybe I accidentally hit something, can you see the screen?", "can you see my screen", "are you looking at my screen")) assertTrue(s, Seeing.screen(s))
        for (s in listOf("clean the screen", "can you see this", "record my screen", "how much screen time did I have")) assertFalse(s, Seeing.screen(s))
        assertTrue("the question may come last", Seeing.about("okay so I put it down here, what is this")); assertFalse(Seeing.about("I was wondering what song is this"))
    }
    @Test fun aRemarkIsShortAndTrue() {
        assertEquals("Wow, you were really active!", BrainTalk.remark("Wow, you were really active! \uD83D\uDCAA")); assertEquals("Ooh, that sounds a bit short for you.", BrainTalk.remark("Ooh, that sounds a bit short for you."))
        for (s in listOf("You slept 8 hours!", "Did you dream?", "Nice. Did you dream?", "Hmm", "", "This goes on and on ".repeat(12) + ".")) assertEquals(s, null, BrainTalk.remark(s))
    }
    @Test fun heStopsWhenItIsSaid() {
        val t = "You spent the morning at the library. I bet it was quiet. Did you find anything interesting?"
        assertEquals("You spent the morning at the library. I bet it was quiet.", BrainTalk.settled(t)); assertEquals("Which day do you mean?", BrainTalk.settled("Which day do you mean?")); assertEquals("At 3.5 miles, a good walk", BrainTalk.settled("At 3.5 miles, a good walk"))
        // Growing, it never shows something it has to take back.
        var last = ""; for (i in 1..t.length) { val g = BrainTalk.settled(t.take(i), true); assertTrue("$last | $g", g.startsWith(last)); assertFalse('?' in g); last = g }; assertTrue(BrainTalk.settled(t).startsWith(last))
        assertFalse(BrainTalk.holds("note I accidentally hit something", "okay so maybe I accidentally hit something")); assertTrue(BrainTalk.holds("note milk", "we need milk"))
    }
    @Test fun longTimesAreHours() { assertEquals("15 h 47 min", Measure.Screen.say(947.0)); assertEquals("2 h", Measure.Music.say(120.0)); assertEquals("45 min", Measure.Driving.say(45.0)); assertEquals("1 h", Measure.Screen.say(59.7)); assertEquals("9,120 steps", Measure.Steps.say(9_120.0)) }
    @Test fun whatShowsWhileHeThinks() {
        val l = listOf(Note(NoteKind.Told, "yesterday, you wrote: hello"), Note(NoteKind.Phone, "Screen time: 3 h yesterday"), Note(NoteKind.Phone, "Notifications: 90 notifications yesterday"), Note(NoteKind.Places, "yesterday: at Library from 9:00 AM"), Note(NoteKind.Music, "About 4 h a week"))
        assertEquals(listOf("Screen time: 3 h yesterday", "yesterday: at Library from 9:00 AM", "Notifications: 90 notifications yesterday"), Notes.first(l, listOf("yesterday")).map { it.text }); assertEquals(emptyList<Note>(), Notes.first(l, emptyList()))
    }
    @Test fun theReportTellsAndKeepsQuiet() {
        val run = BrainRun(5_000, 7_400, 9_900, "the graphics chip", 60); val l = listOf(AlfieTurn(1, "directions", 20, 40, null, "an easy way to turn it", "Finding the way", true), AlfieTurn(2, "a question", 600, 9_900, run, "What did I do yesterday", "You were busy"))
        assertEquals(l, AlfieLog.parse(AlfieLog.text(l)))
        val open = AlfieLog.markdown(AlfieReport(listOf("Brain" to "here"), l, listOf(AlfieCheck("A hint", true, run), AlfieCheck("A whole day", false, null)), true)); val shut = AlfieLog.markdown(AlfieReport(emptyList(), l, emptyList(), false))
        assertTrue(open, "WRONG, took it for: directions. Heard \"an easy way to turn it\"" in open && "A hint: right, first word 7.4 s, all of it 9.9 s, of which loading 5.0 s" in open && "A whole day: WRONG, no answer" in open)
        assertFalse(shut, "easy way" in shut || "busy" in shut || "yesterday" in shut); assertTrue(shut, "WRONG, took it for: directions" in shut)
    }
}
