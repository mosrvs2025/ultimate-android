package app.ultimate.alfie

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    private val all = listOf(Note(NoteKind.Told, "my dog is called Rex"), Note(NoteKind.Body, "You sleep less after late nights: 5h 20m against 6h 50m."), Note(NoteKind.Body, "You walk about 11,000 steps a day."), Note(NoteKind.Places, "Gym: usually there 09-11, last seen there Monday")) +
        (1..20).map { Note(NoteKind.Phone, "App habit number $it") } + Note(NoteKind.Music, "About 14 h a week, most time with: The Lanterns")

    @Test fun aQuestionAboutYou() {
        for (s in listOf("What do you know about me?", "do I sleep worse after late shifts?", "how much did I walk last week", "so what's my dog's name", "why am I so tired lately?", "roast me", "tell me about my week", "can you tell me if I'm slacking", "Have I been slacking at the gym?")) assertTrue(s, Notes.mine(s))
        for (s in listOf("I had a long day", "how far is the moon?", "help me write a poem", "tell me a joke", "why do cats purr?", "give me a wild idea for a music video", "can you help me with a recipe?", "my boss moved my shift again")) assertFalse(s, Notes.mine(s))
    }
    @Test fun onlyTheWideOnesSkipTheQuickAnswer() {
        for (s in listOf("What do you know about me?", "do I sleep worse after late shifts?", "have I been walking less?", "how do I usually spend my Sundays?")) assertTrue(s, Notes.wide(s))
        for (s in listOf("where did I park?", "how many steps did I take today?", "when is my dentist appointment?", "why is the sky blue?")) assertFalse(s, Notes.wide(s))
    }
    @Test fun whatFitsComesAndNothingCrowdsTheRest() {
        val sleep = Notes.pick(all, "Do I sleep worse after late nights?"); assertTrue(all[1] in sleep); assertTrue(sleep.size <= Notes.MOST)
        val me = Notes.pick(all, "What do you know about me?"); assertEquals("something of every kind", all.map { it.kind }.toSet(), me.map { it.kind }.toSet()); assertEquals(Notes.MOST, me.size)
        assertTrue(Notes.pick(emptyList(), "what do you know about me").isEmpty())
    }
    @Test fun heSaysWhatHeUsed() {
        val (t, used) = Notes.read("You sleep less after late nights [2]. And Rex misses you [1, 2].", all); assertEquals("You sleep less after late nights. And Rex misses you.", t); assertEquals(listOf(all[1], all[0]), used)
        assertEquals("still arriving", "You sleep less", Notes.read("You sleep less [2", all).first)
        assertTrue("one that isn't there", Notes.read("Sure [99].", all).second.isEmpty())
        val ten = all.take(10); assertTrue("pointing at everything is not knowing", Notes.read("I don't know [1, 2, 3, 4, 5, 6, 7, 8, 9, 10].", ten).second.isEmpty())
        assertEquals("a year stays", "Since 2024 (a while) you walk.", Notes.read("Since 2024 (a while) you walk.", all).first)
    }
    @Test fun thePromptIsNumberedAndShort() { val p = Notes.prompt(all.take(3)); assertTrue("\n2. Health: You sleep less" in p); assertTrue(Notes.prompt(List(14) { Note(NoteKind.Phone, "x".repeat(900)) }).length < 4_600); assertTrue("no notes" in Notes.prompt(emptyList())) }
}
