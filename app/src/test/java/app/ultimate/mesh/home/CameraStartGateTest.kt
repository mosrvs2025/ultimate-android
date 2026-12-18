package app.ultimate.mesh.home

import app.ultimate.mesh.Cmd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Starting a camera from another phone: only an approved viewer the owner allowed ("Can start this camera"), signed for this camera, once. */
class CameraStartGateTest {
    private val grants = ViewerGrants()
    private val allowed = mutableSetOf<String>()
    private val gate = ViewerGate(grants, armed = { false }, policy = { NetworkPolicy.LOCAL_ONLY }, cameraId = { "camera-1" }, serving = { false })
    private val flip = SoftwareSigner()
    private val fp = ViewerAuth.fingerprint(flip.publicKey)
    private fun signed(signer: ViewerSigner = flip, cmd: String = Cmd.CAM_START, camera: String = "camera-1") = ViewerAuth.sign(signer, camera, cmd, emptyMap(), "Z Flip 6", System.currentTimeMillis())
    private fun start(args: Map<String, String> = signed()) = gate.checkStart("192.168.1.9", args) { it in allowed }
    private fun approve() { grants.decide(ViewerAuth.verify("camera-1", Cmd.CAM_START, signed(), System.currentTimeMillis())!!); assertTrue(grants.approve(fp)) }
    private fun code(r: ViewerGate.Result) = (r as ViewerGate.Result.Refuse).code

    @Test fun anUnsignedRequestIsRefused() = assertEquals(ViewerGate.Code.NO_PROOF, code(start(emptyMap())))

    @Test fun anUnknownViewerOnlyBecomesPending() {
        assertEquals(ViewerGate.Code.PENDING, code(start()))
        assertEquals(ViewerGrants.State.PENDING, grants.get(fp)!!.state)
    }

    @Test fun anApprovedViewerStillNeedsTheOwnersSwitch() {
        approve()
        val r = start() as ViewerGate.Result.Refuse
        assertEquals(ViewerGate.Code.NO_START, r.code)
        assertTrue(ViewerGate.isFinal(r.reason))
        assertTrue("Can start this camera" in r.reason)
    }

    @Test fun anAllowedViewerMayStartTheCameraWhileItIsOff() {
        approve(); allowed += fp
        assertTrue(start() is ViewerGate.Result.Allow)
        // The normal check still refuses everything else while the camera is off.
        assertEquals(ViewerGate.Code.NOT_ARMED, code(gate.check("192.168.1.9", Cmd.CAM_FRAME, signed(cmd = Cmd.CAM_FRAME))))
    }

    @Test fun aReplayedStartIsRefused() {
        approve(); allowed += fp
        val once = signed()
        assertTrue(start(once) is ViewerGate.Result.Allow)
        assertEquals(ViewerGate.Code.REPLAY, code(start(once)))
    }

    @Test fun aRequestSignedForAnotherCommandOrCameraIsRefused() {
        approve(); allowed += fp
        assertEquals(ViewerGate.Code.NO_PROOF, code(start(signed(cmd = Cmd.CAM_STOP))))
        assertEquals(ViewerGate.Code.NO_PROOF, code(start(signed(camera = "camera-2"))))
    }

    @Test fun aRemovedViewerCannotStartIt() {
        approve(); allowed += fp
        grants.revoke(fp)
        assertEquals(ViewerGate.Code.REVOKED, code(start()))
    }

    @Test fun aDeviceOffTheLocalNetworkIsRefused() {
        approve(); allowed += fp
        assertEquals(ViewerGate.Code.NETWORK, code(gate.checkStart("8.8.8.8", signed()) { it in allowed }))
    }
}
