package app.ultimate.context

import app.ultimate.player.Reopen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class HabitWordsTest {
    @Test fun reasonsReadLikeAPersonSaidThem() {
        val names = mapOf("squeeze" to "Compress")
        for (h in 0..23) assertTrue(HabitWords.say(Situation.part(h), names::get)!!.contains(" "))
        assertEquals("in the evening", HabitWords.say("evening", names::get)); assertEquals("with headphones in", HabitWords.say("headphones", names::get))
        assertEquals("after Compress", HabitWords.say("after squeeze", names::get))
        assertNull("an app it can't name isn't named", HabitWords.say("after com.example.thing", names::get)); assertNull(HabitWords.say("sedentary", names::get))
        assertEquals("the first that can be said", "at night", HabitWords.first(listOf("after com.example.thing", "night"), names::get))
    }

    @Test fun recordingsGetNamesForPeople() {
        val now = SimpleDateFormat("yyyyMMddHHmmss", Locale.ROOT).parse("20261225200000")!!.time
        val today = Reopen.title("Camera_20261225_193425.mp4", now, Locale.US); assertTrue(today, today.startsWith("Video from 7:34") && today.endsWith("PM"))
        assertEquals("Screen recording from December 24", Reopen.title("Screen_20261224_101500.mp4", now, Locale.US))
        assertEquals("Holiday.final", Reopen.title("Holiday.final.mp4", now, Locale.US)); assertEquals("not a date", "Camera_20269999_999999", Reopen.title("Camera_20269999_999999.mp4", now, Locale.US))
    }
}
