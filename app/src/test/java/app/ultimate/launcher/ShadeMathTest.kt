package app.ultimate.launcher

import app.ultimate.edge.EdgeLayout
import app.ultimate.edge.EdgeSettings
import app.ultimate.edge.TopPull
import app.ultimate.inbox.News
import app.ultimate.inbox.Waiting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadeMathTest {
    @Test fun aFlickDecidesAndOtherwiseHowFarItCame() {
        assertTrue("a quick flick down opens it from almost nothing", ShadeMath.opens(0.05f, 2_000f, 0f))
        assertFalse("a flick back up closes it though it was nearly out", ShadeMath.opens(0.9f, -2_000f, 0f))
        assertTrue(ShadeMath.opens(0.35f, 0f, 0f)); assertFalse(ShadeMath.opens(0.2f, 0f, 0f))
        assertFalse("lifted a fifth of the way from open, it goes", ShadeMath.opens(0.8f, 0f, 1f)); assertTrue(ShadeMath.opens(0.95f, 0f, 1f))
    }

    @Test fun theLineSaysWhatWaitsAndKeepsHiddenOnesToItself() {
        val mail = Waiting("1", "mail", "Mail", "Sam", "Lunch?", 10); val chat = Waiting("2", "chat", "Chat", "Ana", "Hi", 20)
        assertEquals("All clear. Nothing needs you.", ShadeMath.line(emptyList(), false))
        assertEquals("1 from Mail.", ShadeMath.line(News.groups(listOf(mail), 0), false))
        assertEquals("2 waiting. The newest is from Chat.", ShadeMath.line(News.groups(listOf(mail, chat), 0), false))
        assertFalse(ShadeMath.line(News.groups(listOf(mail, chat), 0), true).contains("Chat"))
    }

    @Test fun theTopStripIsOffUntilChosenAndLeavesAndroidItsHalf() {
        assertEquals(TopPull.OFF, EdgeSettings().top)
        val s = EdgeSettings(top = TopPull.LEFT); assertEquals(s, EdgeSettings.decode(EdgeSettings.encode(s)))
        assertEquals(TopPull.OFF, EdgeSettings.decode(mapOf("top" to "SIDEWAYS")).top)
        assertNull(EdgeLayout.top(TopPull.OFF, 1000, 2000, 3f))
        assertEquals(500, EdgeLayout.top(TopPull.LEFT, 1000, 2000, 3f)); assertEquals(1000, EdgeLayout.top(TopPull.WHOLE, 1000, 2000, 3f))
        assertNull("a phone on its side keeps its whole screen", EdgeLayout.top(TopPull.WHOLE, 2000, 1000, 3f))
        assertEquals("an unfolded one doesn't lose it", 2160, EdgeLayout.top(TopPull.WHOLE, 2160, 1856, 2.6f))
        assertEquals(EdgeLayout.windowCount(EdgeSettings()) + 1, EdgeLayout.windowCount(s))
    }

    @Test fun theBlurChangesInAFewStepsOnly() = assertEquals(6, (0..100).map { ShadeMath.blur(it / 100f) }.distinct().size)
}
