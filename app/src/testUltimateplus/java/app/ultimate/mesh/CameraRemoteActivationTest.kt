package app.ultimate.mesh

import app.ultimate.mesh.home.ViewerGate
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.mesh.home.CameraState
import app.ultimate.mesh.home.SoftwareSigner
import app.ultimate.mesh.home.ViewerAuth
import app.ultimate.mesh.home.ViewerGrants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real [MeshHost], wired to the real [CameraNode]: nothing a paired, approved viewer can send turns the camera on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = UltimateApp::class)
class CameraRemoteActivationTest {
    private val app get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private fun peer(host: String) = MeshNode.Peer("viewer-1", "Z Flip 6", host, 47801, 1.0, 0.0, null, 0, 1.0, 0)

    @Test fun noCommandFromAnApprovedViewerArmsOrStartsAnythingOnARealHost() {
        CameraNode.reset()
        val node = CameraNode.get(app)
        val host = MeshHost(app, lends = { true }, onChange = {}, notifyPing = {}, accepts = { false }, selfId = { "camera-1" })
        val flip = SoftwareSigner(); val fp = ViewerAuth.fingerprint(flip.publicKey)
        fun signed(cmd: String) = ViewerAuth.sign(flip, "camera-1", cmd, emptyMap(), "Z Flip 6", System.currentTimeMillis())
        // A stopped camera does not even list askers, so the viewer is made pending directly; then the owner approves it on the camera phone. The camera itself stays stopped.
        node.grants.decide(ViewerAuth.verify("camera-1", Cmd.CAM_FRAME, signed(Cmd.CAM_FRAME), System.currentTimeMillis())!!)
        assertTrue(node.grants.approve(fp)); assertEquals(ViewerGrants.State.APPROVED, node.grants.get(fp)!!.state)

        val commands = Cmd::class.java.declaredFields.filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }.map { it.get(null) as String }
        assertTrue(commands.size > 15)
        for (cmd in commands) runCatching { host.handle(peer("192.168.1.9"), cmd, signed(cmd)) }
        for (cmd in listOf(Cmd.CAM_FRAME, Cmd.RTC_OFFER, Cmd.RTC_ANSWER, Cmd.RTC_BYE)) {
            val e = runCatching { host.handle(peer("192.168.1.9"), cmd, signed(cmd)) }.exceptionOrNull()
            assertTrue("$cmd must be refused while stopped: $e", e is IllegalStateException && ViewerGate.isOff(e.message))
        }
        assertEquals(CameraState.Stopped, node.controller.state)
        assertNull("no service was started by any command", shadowOf(app).nextStartedService)
        assertEquals(0, node.controller.status.value.session)
    }
}
