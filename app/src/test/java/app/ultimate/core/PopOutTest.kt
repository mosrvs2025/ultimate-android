package app.ultimate.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PopOutTest {
    @After fun clear() { PopOut.offer.value = null }

    @Test fun shapesStayWithinWhatAndroidAccepts() {
        assertEquals(16 to 9, PopOut.ratio(16, 9))
        assertEquals(9 to 16, PopOut.ratio(9, 16))
        assertEquals(239 to 100, PopOut.ratio(1000, 100))
        assertEquals(100 to 239, PopOut.ratio(100, 1000))
        assertEquals(16 to 9, PopOut.ratio(0, 0))
    }

    @Test fun onlyTheScreenThatOfferedCanWithdraw() {
        PopOut.offer(PopOut.Offer("drive", 16, 9))
        PopOut.withdraw("other")
        assertEquals("drive", PopOut.offer.value?.owner)
        PopOut.withdraw("drive")
        assertNull(PopOut.offer.value)
    }
}
