package app.ultimate.mesh.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class CameraPairingTest {
    private fun key(): String = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair().public.encoded
        .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    @Test fun roundTrip() {
        val t = CameraPairing.Ticket("kite-moon-river-7", key(), "Galaxy Z Fold6")
        val back = CameraPairing.decode(CameraPairing.encode(t))
        assertEquals(t, back)
        assertEquals(ViewerAuth.fingerprint(Base64.getUrlDecoder().decode(t.viewerKey)), back!!.fingerprint)
    }

    @Test fun rejectsOtherQrsAndBrokenTickets() {
        assertNull(CameraPairing.decode("https://example.com"))
        assertNull(CameraPairing.decode("ultimate-look:abc"))
        assertNull(CameraPairing.decode(CameraPairing.PREFIX + "c=;k=;n="))
        // A code too short to protect the mesh.
        assertNull(CameraPairing.decode(CameraPairing.encode(CameraPairing.Ticket("abc", key(), "x"))))
        // A key that is not a key.
        assertNull(CameraPairing.decode(CameraPairing.encode(CameraPairing.Ticket("long enough code", "AAAA", "x"))))
        assertNull(CameraPairing.decode(CameraPairing.PREFIX + "c=%%%;k=@@;n=!!"))
    }

    @Test fun namesAreCleanedAndBlankNamesGetOne() {
        val t = CameraPairing.decode(CameraPairing.encode(CameraPairing.Ticket("long enough code", key(), "")))!!
        assertEquals("Unnamed device", t.viewerName)
        val dirty = CameraPairing.decode(CameraPairing.encode(CameraPairing.Ticket("long enough code", key(), "Bad\nname\u0007")))!!
        assertEquals("Badname", dirty.viewerName)
    }

    @Test fun newCodesAreStrongAndDifferent() {
        val a = CameraPairing.newCode(); val b = CameraPairing.newCode()
        assertNotEquals(a, b)
        assertTrue(Regex("[a-z2-9]{4}(-[a-z2-9]{4}){3}").matches(a))
        assertTrue(app.ultimate.mesh.MeshWire.codeBits(a) >= 40)
    }

    @Test fun scanningApprovesExactlyThatKey() {
        val g = ViewerGrants()
        val k = key()
        val fp = g.preApprove(k, "Z Flip6")
        assertEquals(ViewerGrants.State.APPROVED, g.get(fp)!!.state)
        assertEquals(k, g.get(fp)!!.publicKeyB64)
        // The same device asking later is allowed straight away.
        assertTrue(g.decide(VerifiedViewer(fp, k, "Z Flip6")) is ViewerGrants.Decision.Allow)
        // Another key under the same short code is never allowed.
        assertTrue(g.decide(VerifiedViewer(fp, key(), "imposter")) is ViewerGrants.Decision.Mismatch)
    }

    @Test fun scanningAgainRestoresARemovedViewer() {
        val g = ViewerGrants(); val k = key()
        val fp = g.preApprove(k, "Z Flip6"); g.revoke(fp)
        assertEquals(ViewerGrants.State.REVOKED, g.get(fp)!!.state)
        g.preApprove(k, "Z Flip6")
        assertEquals(ViewerGrants.State.APPROVED, g.get(fp)!!.state)
    }

    @Test fun watcherWords() {
        assertEquals("Nobody is watching yet", EasyCameras.watchers(emptyList()))
        assertEquals("Z Flip6 is watching", EasyCameras.watchers(listOf("Z Flip6", "Z Flip6")))
        assertEquals("A and B are watching", EasyCameras.watchers(listOf("A", "B")))
        assertEquals("A, B and C are watching", EasyCameras.watchers(listOf("A", "B", "C")))
        assertEquals("A, B and 3 more are watching", EasyCameras.watchers(listOf("A", "B", "C", "D", "E")))
    }

    @Test fun headlinesAndFreshness() {
        assertEquals("Camera off", EasyCameras.headline(CameraState.Stopped))
        assertEquals("Camera on", EasyCameras.headline(CameraState.Live(listOf("A"))))
        assertEquals("Camera stopped", EasyCameras.headline(CameraState.Error("x", ErrorKind.CAPTURE)))
        assertEquals("live", EasyCameras.freshness(400))
        assertEquals("3 s ago", EasyCameras.freshness(3_200))
        assertNull(EasyCameras.freshness(7_000))
    }
}
