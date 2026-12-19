package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class SceneLinkTest {
    @Test fun estimatesTimeAndDropsUnsupportedOrStaleValues() {
        val wire = mapOf("Motion" to "9.7,30","Light" to "1,3000","Field" to "NaN,0","location" to "8,0")
        val f = checkNotNull(SceneFrame.read(wire,100,160))
        assertEquals(130L,f.atMs)
        assertEquals(listOf(SceneValue("Motion",9.7f,30)),f.values)
        assertNull(SceneFrame.read(wire,100,1900))
        assertNull(SceneFrame.read(wire,101,100))
    }
    @Test fun sharingRequiresSelectedPeerAndExpires() {
        try {
            SceneLink.offer = "a" to SceneFrame(100,listOf(SceneValue("Motion",10f,3)))
            assertTrue(SceneLink.reply("b",120).isEmpty())
            assertEquals("10.0,23",SceneLink.reply("a",120)["Motion"])
            assertTrue(SceneLink.reply("a",3000).isEmpty())
        } finally { SceneLink.offer=null }
    }
}
