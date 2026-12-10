package app.ultimate.home

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TabSwipeMathTest {
    private val w = 1000f

    @Test fun followsTheFingersWhereThereIsAScreen() {
        assertEquals(-300f, TabSwipeMath.follow(-300f, w, canPrev = false, canNext = true), 1e-3f)
        assertEquals(250f, TabSwipeMath.follow(250f, w, canPrev = true, canNext = false), 1e-3f)
    }

    @Test fun rubberBandsPastTheEnds() {
        val a = TabSwipeMath.follow(100f, w, canPrev = false, canNext = true)
        val b = TabSwipeMath.follow(800f, w, canPrev = false, canNext = true)
        assertTrue(a in 0f..100f); assertTrue(b > a); assertTrue("never past a tenth", b < w * 0.1f)
        assertTrue(TabSwipeMath.follow(-800f, w, canPrev = true, canNext = false) > -w * 0.1f)
    }

    @Test fun commitsByDistanceOrFlick() {
        assertEquals(1, TabSwipeMath.direction(-300f, w, 0f, canPrev = true, canNext = true))
        assertEquals(-1, TabSwipeMath.direction(300f, w, 0f, canPrev = true, canNext = true))
        assertEquals("short drag stays", 0, TabSwipeMath.direction(-100f, w, 0f, true, true))
        assertEquals("quick flick goes", 1, TabSwipeMath.direction(-100f, w, -2000f, true, true))
        assertEquals("flick against the drag stays", 0, TabSwipeMath.direction(-100f, w, 2000f, true, true))
        assertEquals("nothing that way", 0, TabSwipeMath.direction(-600f, w, 0f, canPrev = true, canNext = false))
    }

    @Test fun depthGrowsWithProgress() {
        assertEquals(0f, TabSwipeMath.progress(0f, w), 0f)
        assertEquals(0.5f, TabSwipeMath.progress(-500f, w), 1e-6f)
        assertEquals(1f, TabSwipeMath.scale(0f), 0f)
        assertTrue(TabSwipeMath.scale(1f) < TabSwipeMath.scale(0.5f))
    }

    @Test fun onlySidewaysMovesStartASwipe() {
        assertTrue(TabSwipeMath.starts(Offset(40f, 5f), 16f))
        assertFalse("a pinch or scroll is mostly vertical", TabSwipeMath.starts(Offset(20f, 30f), 16f))
        assertFalse(TabSwipeMath.starts(Offset(10f, 0f), 16f))
        assertTrue(abs(TabSwipeMath.follow(0f, w, true, true)) < 1e-6f)
    }
}
