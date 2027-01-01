package app.ultimate

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ultimate.lanefall.LanefallLinks
import app.ultimate.lanefall.lanefallFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LanefallTest {
    @Test fun theWatchCanSend() {
        assertTrue(LanefallLinks.receive("lanefall:big")); assertTrue(LanefallLinks.receive("lanefall:cheap")); assertFalse(LanefallLinks.receive("lanefall:everything")); assertFalse(LanefallLinks.receive("board:next"))
    }

    @Test fun aFriendCanOnlyFetchTheGame() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("text/html; charset=utf-8", lanefallFile(c, "")!!.first)
        assertNotNull(lanefallFile(c, "lanefall-core.js"))
        for (other in listOf("board-bridge.js", "../x", "/etc/hosts", "lanefall-core.js.map", "AndroidManifest.xml")) assertNull(other, lanefallFile(c, other))
    }
}
