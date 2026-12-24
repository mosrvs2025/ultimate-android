package app.ultimate.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateNewsTest {
    @Test fun readsWhatThePhoneOffers() {
        assertEquals(18L to "1.17.0", UpdateNews.parse("update:offer:18:1.17.0")); assertNull(UpdateNews.parse("update:offer:soon")); assertEquals(19L to "", UpdateNews.parse("update:offer:19"))
    }
    @Test fun onlyWhatNeedsYouInterrupts() {
        assertTrue(UpdateNews.needsYou("confirm")); assertTrue(UpdateNews.needsYou("needs-permission"))
        for (s in listOf(null, "receiving", "got:40", "installing", "failed:x", "installed")) assertFalse("$s", UpdateNews.needsYou(s))
    }
}
