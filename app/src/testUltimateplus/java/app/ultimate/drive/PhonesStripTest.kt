package app.ultimate.drive

import app.ultimate.mesh.MeshDevices
import org.junit.Assert.assertEquals
import org.junit.Test

/** Drive mode's "Your phones": one clear thing per phone, the picture or the one button that gets you there. */
class PhonesStripTest {
    private fun d(online: Boolean = true, camOn: Boolean = false, watching: Boolean = false, live: Boolean = false) =
        MeshDevices.Device("id", "Galaxy S10+", online, "", camOn, false, false, false, watching, live)

    @Test fun eachStateShowsOneThing() {
        assertEquals(PhoneTile.Away, phoneTile(d(online = false, camOn = true, watching = true, live = true)))
        assertEquals(PhoneTile.Start, phoneTile(d()))
        assertEquals(PhoneTile.Watch, phoneTile(d(camOn = true)))
        assertEquals(PhoneTile.Connecting, phoneTile(d(camOn = true, watching = true)))
        assertEquals(PhoneTile.Live, phoneTile(d(camOn = true, watching = true, live = true)))
    }
}
