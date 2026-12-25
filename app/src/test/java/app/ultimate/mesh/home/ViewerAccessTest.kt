package app.ultimate.mesh.home

import app.ultimate.mesh.Cmd
import app.ultimate.mesh.MeshNode
import app.ultimate.mesh.MeshWire
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Who may watch: real mesh nodes on loopback, a camera that serves a picture only through [ViewerGate], and viewers with their own keys.
 * Proves that an unpaired, unapproved, revoked, impersonating, replaying or tampering viewer gets no frames.
 */
class ViewerAccessTest {
    private val key = MeshWire.keyFromCode("471-902")
    private val nodes = mutableListOf<MeshNode>()
    @After fun tearDown() { nodes.forEach { it.stop() } }

    private val armed = AtomicBoolean(true)
    private val grants = ViewerGrants()
    private val revokedSessions = mutableListOf<String>()
    private val camera = MeshNode("camera", key, id = "camera-1", bindHost = "127.0.0.1", capacity = 1.0, heartbeatMs = 150).start().also { nodes += it }
    private val gate = ViewerGate(grants, armed::get, { NetworkPolicy.LOCAL_ONLY }, { camera.id })
    private val served = mutableListOf<String>()
    private val viewerNode = MeshNode("viewer", key, bindHost = "127.0.0.1", capacity = 1.0, heartbeatMs = 150).start().also { nodes += it }

    init {
        grants.onRevoked = { revokedSessions += it }
        camera.commands = MeshNode.CommandHandler { from, cmd, args ->
            when (val r = gate.check(from.host, cmd, args)) {
                is ViewerGate.Result.Allow -> { served += r.viewer.name; mapOf("frame" to "PICTURE-BYTES") }
                is ViewerGate.Result.Refuse -> throw IllegalStateException(r.reason)
            }
        }
        viewerNode.addSeed("127.0.0.1", camera.boundPort); camera.addSeed("127.0.0.1", viewerNode.boundPort)
        waitFor { viewerNode.peers().any { it.id == camera.id } && camera.peers().any { it.id == viewerNode.id } }
    }

    private fun waitFor(ms: Long = 5_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) { if (System.currentTimeMillis() > end) fail("timed out"); Thread.sleep(20) }
    }

    private fun signed(signer: ViewerSigner, cmd: String = Cmd.CAM_FRAME, args: Map<String, String> = mapOf("part" to "0"), cameraId: String = camera.id, now: Long = System.currentTimeMillis()) =
        ViewerAuth.sign(signer, cameraId, cmd, args, "Z Flip 6", now)

    private fun send(cmd: String, args: Map<String, String>): Result<Map<String, String>> = runCatching { viewerNode.command(camera.id, cmd, args) }
    private fun ask(signer: ViewerSigner, cmd: String = Cmd.CAM_FRAME) = send(cmd, signed(signer, cmd))
    private fun Result<*>.reason() = exceptionOrNull()?.message.orEmpty()
    private fun fp(s: ViewerSigner) = ViewerAuth.fingerprint(s.publicKey)

    @Test fun anUnpairedDeviceWithNoViewerKeyGetsNoFrames() {
        val r = send(Cmd.CAM_FRAME, mapOf("part" to "0"))
        assertTrue(r.isFailure); assertTrue(r.reason(), r.reason().contains("not signed in")); assertTrue(served.isEmpty()); assertTrue(grants.all().isEmpty())
    }

    @Test fun aNewViewerIsPendingUntilTheOwnerApprovesIt_thenGetsFrames() {
        val flip = SoftwareSigner()
        val first = ask(flip)
        assertTrue(first.isFailure); assertTrue(first.reason(), first.reason().startsWith(ViewerGate.PENDING_PREFIX)); assertTrue(first.reason().contains(fp(flip)))
        assertEquals(listOf(ViewerGrants.State.PENDING), grants.all().map { it.state }); assertEquals("Z Flip 6", grants.all().single().name)
        assertTrue(served.isEmpty())
        assertTrue(grants.approve(fp(flip)))
        assertEquals("PICTURE-BYTES", ask(flip).getOrThrow()["frame"]); assertEquals(listOf("Z Flip 6"), served)
    }

    @Test fun revokingOneViewerStopsExactlyThatViewer() {
        val flip = SoftwareSigner(); val pixel = SoftwareSigner()
        ask(flip); ask(pixel); grants.approve(fp(flip)); grants.approve(fp(pixel))
        assertTrue(ask(flip).isSuccess); assertTrue(ask(pixel).isSuccess)
        assertTrue(grants.revoke(fp(flip)))
        assertEquals("its live session is closed at once", listOf(fp(flip)), revokedSessions)
        val after = ask(flip)
        assertTrue(after.isFailure); assertTrue(after.reason(), after.reason().contains("removed this device"))
        assertTrue("the other viewer is untouched", ask(pixel).isSuccess)
        val framesBefore = served.size
        repeat(5) { ask(flip) }
        assertEquals("a revoked viewer gets no frames", framesBefore, served.size)
    }

    @Test fun aRevokedDeviceCannotComeBackJustByMakingANewKey() {
        val flip = SoftwareSigner(); ask(flip); grants.approve(fp(flip)); grants.revoke(fp(flip))
        val reborn = SoftwareSigner()
        val r = ask(reborn)
        assertTrue(r.reason(), r.reason().startsWith(ViewerGate.PENDING_PREFIX))
        assertTrue("it is just another unapproved device", served.isEmpty())
    }

    @Test fun anotherPairedDeviceCannotImpersonateAnApprovedViewer() {
        val flip = SoftwareSigner(); ask(flip); grants.approve(fp(flip))
        val attacker = SoftwareSigner()   // knows the pairing code (it is on the mesh) but not the viewer's private key
        val forged = signed(attacker) + ("vk" to signed(flip).getValue("vk"))   // claims the approved viewer's public key
        val r = send(Cmd.CAM_FRAME, forged)
        assertTrue(r.isFailure); assertTrue(r.reason(), r.reason().contains("not signed in")); assertTrue(served.isEmpty())
    }

    @Test fun aReplayedRequestIsRefused() {
        val flip = SoftwareSigner(); ask(flip); grants.approve(fp(flip))
        val once = signed(flip)
        assertTrue(send(Cmd.CAM_FRAME, once).isSuccess)
        val again = send(Cmd.CAM_FRAME, once)   // the same signed request, in a brand-new mesh frame
        assertTrue(again.isFailure); assertTrue(again.reason(), again.reason().contains("repeated request"))
        assertEquals(1, served.size)
    }

    @Test fun aModifiedRequestIsRefused() {
        val flip = SoftwareSigner(); ask(flip); grants.approve(fp(flip))
        val s = signed(flip, args = mapOf("part" to "0"))
        assertTrue(send(Cmd.CAM_FRAME, s + ("part" to "7")).isFailure)
        assertTrue(send(Cmd.CAM_FRAME, s + ("extra" to "1")).isFailure)
        assertTrue(send(Cmd.RTC_OFFER, s).isFailure)   // a proof for one command is not good for another
        assertTrue(served.isEmpty())
    }

    @Test fun aProofForAnotherCameraOrAnOldProofIsRefused() {
        val flip = SoftwareSigner(); ask(flip); grants.approve(fp(flip))
        assertTrue(send(Cmd.CAM_FRAME, signed(flip, cameraId = "some-other-camera")).isFailure)
        assertTrue(send(Cmd.CAM_FRAME, signed(flip, now = System.currentTimeMillis() - 2 * ViewerAuth.MAX_SKEW_MS)).isFailure)
        assertTrue(send(Cmd.CAM_FRAME, signed(flip, now = System.currentTimeMillis() + 2 * ViewerAuth.MAX_SKEW_MS)).isFailure)
        assertTrue(served.isEmpty())
    }

    @Test fun aCameraThatIsNotArmedAnswersNobodyAndRecordsNothing() {
        armed.set(false)
        val flip = SoftwareSigner()
        val r = ask(flip)
        assertTrue(r.reason(), ViewerGate.isOff(r.reason())); assertTrue(grants.all().isEmpty())
        grants.approve(fp(flip))   // nothing to approve; and even a previously approved viewer gets nothing while stopped:
        armed.set(true); ask(flip); grants.approve(fp(flip)); armed.set(false)
        assertTrue(ask(flip).isFailure); assertTrue(served.isEmpty())
    }

    @Test fun aDeviceOutsideTheLocalNetworkIsRefusedUnderLocalOnly() {
        val flip = SoftwareSigner(); gate.check("127.0.0.1", Cmd.CAM_FRAME, signed(flip)); grants.approve(fp(flip))
        val r = gate.check("8.8.8.8", Cmd.CAM_FRAME, signed(flip)) as ViewerGate.Result.Refuse
        assertEquals(ViewerGate.Code.NETWORK, r.code)
        assertEquals(ViewerGate.Code.NETWORK, (gate.check("100.101.102.103", Cmd.CAM_FRAME, signed(flip)) as ViewerGate.Result.Refuse).code)
        assertEquals(ViewerGate.Code.NETWORK, (gate.check(null, Cmd.CAM_FRAME, signed(flip)) as ViewerGate.Result.Refuse).code)
        assertTrue(gate.check("192.168.1.9", Cmd.CAM_FRAME, signed(flip)) is ViewerGate.Result.Allow)
    }

    /** Away from home too: Tailscale gets in, but only with the same approval as at home, and nobody else does. */
    @Test fun awayFromHomeStillNeedsTheOwnersYes() {
        val away = ViewerGate(grants, armed::get, { NetworkPolicy.PRIVATE_NETWORK }, { camera.id }); val at = "100.101.102.103"; val flip = SoftwareSigner()
        assertEquals("unknown", ViewerGate.Code.PENDING, (away.check(at, Cmd.CAM_FRAME, signed(flip)) as ViewerGate.Result.Refuse).code)
        assertEquals("no key", ViewerGate.Code.NO_PROOF, (away.check(at, Cmd.CAM_FRAME, mapOf("part" to "0")) as ViewerGate.Result.Refuse).code)
        grants.approve(fp(flip)); assertTrue(away.check(at, Cmd.CAM_FRAME, signed(flip)) is ViewerGate.Result.Allow)
        assertEquals("the open internet", ViewerGate.Code.NETWORK, (away.check("8.8.8.8", Cmd.CAM_FRAME, signed(flip)) as ViewerGate.Result.Refuse).code)
        assertEquals("may watch, not start", ViewerGate.Code.NO_START, (away.checkStart(at, signed(flip, Cmd.CAM_START)) { false } as ViewerGate.Result.Refuse).code)
        grants.revoke(fp(flip)); assertEquals("removed", ViewerGate.Code.REVOKED, (away.check(at, Cmd.CAM_FRAME, signed(flip)) as ViewerGate.Result.Refuse).code)
        val no = (gate.check(at, Cmd.CAM_FRAME, signed(flip)) as ViewerGate.Result.Refuse).reason; assertTrue(no, "Away from home too" in no && ViewerGate.isFinal(no) && !ViewerGate.isOff(no))
    }

    @Test fun makingUpKeysCannotFloodTheApprovalList() {
        repeat(25) { ask(SoftwareSigner()) }
        assertTrue(grants.all().size <= ViewerGrants.MAX_PENDING)
        assertTrue(grants.all().all { it.state == ViewerGrants.State.PENDING })
    }

    @Test fun grantsSurviveARestartIncludingRevocation_butNothingElseCanBeRead() {
        var saved = ""
        val g = ViewerGrants(persist = { saved = it })
        val a = SoftwareSigner(); val b = SoftwareSigner()
        val gate2 = ViewerGate(g, { true }, { NetworkPolicy.LOCAL_ONLY }, { "c" })
        for (s in listOf(a, b)) gate2.check("127.0.0.1", Cmd.CAM_FRAME, ViewerAuth.sign(s, "c", Cmd.CAM_FRAME, emptyMap(), "dev | with\nodd name", System.currentTimeMillis()))
        g.approve(fp(a)); g.approve(fp(b)); g.revoke(fp(b))
        val back = ViewerGrants(saved)
        assertEquals(ViewerGrants.State.APPROVED, back.get(fp(a))!!.state); assertEquals(ViewerGrants.State.REVOKED, back.get(fp(b))!!.state)
        assertEquals("dev | with" + "odd name", back.get(fp(a))!!.name.replace("\n", ""))
        assertTrue(ViewerGrants("garbage\n||||||\nx|NOPE|1|2|AA|BB").all().isEmpty())
    }

    @Test fun noCommandAViewerCanSendEverArmsACameraThatIsStopped() {
        // Every command the protocol defines, from an approved viewer, to a camera whose owner has not armed it.
        val flip = SoftwareSigner(); ask(flip); grants.approve(fp(flip))
        // The camera node here is wired to a real controller: its gate asks the controller whether it is armed, and the handler would serve a frame on Allow.
        val phone = SimPhone()
        val wired = MeshNode("wired-camera", key, id = "camera-2", bindHost = "127.0.0.1", capacity = 1.0, heartbeatMs = 150).start().also { nodes += it }
        val wiredGate = ViewerGate(grants, { phone.controller.state.armed }, { NetworkPolicy.LOCAL_ONLY }, { wired.id })
        val wiredServed = mutableListOf<String>()
        wired.commands = MeshNode.CommandHandler { from, cmd, args ->
            when (val r = wiredGate.check(from.host, cmd, args)) {
                is ViewerGate.Result.Allow -> { wiredServed += cmd; mapOf("frame" to "PICTURE-BYTES") }
                is ViewerGate.Result.Refuse -> throw IllegalStateException(r.reason)
            }
        }
        viewerNode.addSeed("127.0.0.1", wired.boundPort); wired.addSeed("127.0.0.1", viewerNode.boundPort)
        waitFor { viewerNode.peers().any { it.id == wired.id } && wired.peers().any { it.id == viewerNode.id } }
        val commands = Cmd::class.java.declaredFields.filter { java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == String::class.java }.map { it.get(null) as String }
        assertTrue(commands.size > 15)
        for (cmd in commands) assertTrue(cmd, runCatching { viewerNode.command(wired.id, cmd, ViewerAuth.sign(flip, wired.id, cmd, emptyMap(), "Z Flip 6", System.currentTimeMillis())) }.isFailure)
        assertEquals(CameraState.Stopped, phone.controller.state); assertTrue(phone.released); assertEquals(0, phone.capture.opens)
        assertTrue(wiredServed.isEmpty()); assertTrue(served.isEmpty())
        // The real host is exercised in CameraRemoteActivationTest (it needs Android).
    }

    @Test fun aKeyWithTheSameShortCodeAsAnApprovedViewerIsNotThatViewer() {
        val flip = SoftwareSigner(); ask(flip); grants.approve(fp(flip))
        val before = grants.get(fp(flip))!!
        // The 32-bit code can be matched by brute force; the key cannot. Same code, different key: refused and nothing recorded or changed.
        val impostor = VerifiedViewer(fp(flip), "some-other-key", "Boss")
        assertTrue(grants.decide(impostor) is ViewerGrants.Decision.Mismatch)
        assertEquals(before, grants.get(fp(flip))); assertEquals(1, grants.all().size)
        grants.revoke(fp(flip))
        assertTrue("also not able to ride a revoked entry's slot", grants.decide(impostor) is ViewerGrants.Decision.Mismatch)
    }

    @Test fun onlyAnOrdinaryP256KeyCanBeAViewer() {
        val pair = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp384r1")) }.generateKeyPair()
        val p384 = object : ViewerSigner {
            override val publicKey: ByteArray get() = pair.public.encoded
            override fun sign(message: ByteArray): ByteArray = java.security.Signature.getInstance(ViewerAuth.ALGORITHM).run { initSign(pair.private); update(message); sign() }
        }
        assertNull(ViewerAuth.verify("c", Cmd.CAM_FRAME, ViewerAuth.sign(p384, "c", Cmd.CAM_FRAME, emptyMap(), "x", 1_000), 1_000))
        assertNotNull(ViewerAuth.verify("c", Cmd.CAM_FRAME, ViewerAuth.sign(SoftwareSigner(), "c", Cmd.CAM_FRAME, emptyMap(), "x", 1_000), 1_000))
    }

    @Test fun theViewersNameIsSignedAndFixedOnceTheOwnerApproved() {
        val flip = SoftwareSigner()
        val signedArgs = ViewerAuth.sign(flip, "c", Cmd.CAM_FRAME, emptyMap(), "Z Flip 6", 1_000)
        assertEquals("Z Flip 6", ViewerAuth.verify("c", Cmd.CAM_FRAME, signedArgs, 1_000)!!.claimedName)
        assertNull("a relabelled request does not verify", ViewerAuth.verify("c", Cmd.CAM_FRAME, signedArgs + ("vname" to "Front door"), 1_000))
        assertNull("nor one with the name removed", ViewerAuth.verify("c", Cmd.CAM_FRAME, signedArgs - "vname", 1_000))
        // An approved viewer that signs a different name later still shows as the name the owner saw.
        var now = 1_000L
        val g = ViewerGrants(clock = { now })
        val gate2 = ViewerGate(g, { true }, { NetworkPolicy.LOCAL_ONLY }, { "c" }, { now })
        gate2.check("127.0.0.1", Cmd.CAM_FRAME, ViewerAuth.sign(flip, "c", Cmd.CAM_FRAME, emptyMap(), "Z Flip 6", now)); g.approve(fp(flip))
        val allow = gate2.check("127.0.0.1", Cmd.CAM_FRAME, ViewerAuth.sign(flip, "c", Cmd.CAM_FRAME, emptyMap(), "Boss's iPad", now)) as ViewerGate.Result.Allow
        assertEquals("Z Flip 6", allow.viewer.name); assertEquals("Z Flip 6", g.get(fp(flip))!!.name)
    }

    @Test fun peopleWhoCannotWatchCannotUseUpTheReplayMemoryOfThoseWhoCan() {
        var now = 1_000L
        val g = ViewerGrants(clock = { now }, maxNonces = 40)
        val gate2 = ViewerGate(g, { true }, { NetworkPolicy.LOCAL_ONLY }, { "c" }, { now })
        fun call(s: ViewerSigner) = gate2.check("127.0.0.1", Cmd.CAM_FRAME, ViewerAuth.sign(s, "c", Cmd.CAM_FRAME, emptyMap(), "d", now))
        val good = SoftwareSigner(); val gone = SoftwareSigner()
        call(good); call(gone); g.approve(fp(good)); g.approve(fp(gone)); g.revoke(fp(gone))
        repeat(200) { call(gone) }                       // a removed device hammers the camera
        repeat(200) { call(SoftwareSigner()) }           // and so do strangers
        assertTrue("the approved viewer is still served", call(good) is ViewerGate.Result.Allow)
    }

    @Test fun aReplayedPendingRequestIsStillNotServed() {
        val flip = SoftwareSigner()
        val once = signed(flip)
        assertTrue(gate.check("127.0.0.1", Cmd.CAM_FRAME, once) is ViewerGate.Result.Refuse)
        grants.approve(fp(flip))
        assertTrue(gate.check("127.0.0.1", Cmd.CAM_FRAME, once) is ViewerGate.Result.Allow)
        assertEquals(ViewerGate.Code.REPLAY, (gate.check("127.0.0.1", Cmd.CAM_FRAME, once) as ViewerGate.Result.Refuse).code)
    }

    @Test fun theHostArmsOnlyForAllowedStarters_andNoReceiverRestartsTheCamera() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "src/ultimateplus/java/app/ultimate/mesh/MeshHost.kt").exists() }
        assertNotNull("run from the app module", root)
        val host = File(root, "src/ultimateplus/java/app/ultimate/mesh/MeshHost.kt").readText()
        val node = File(root, "src/main/java/app/ultimate/mesh/MeshNode.kt").readText()
        fun code(text: String) = text.lines().filterNot { it.trim().startsWith("*") || it.trim().startsWith("//") || it.trim().startsWith("/*") }.joinToString("\n")
        val arms = Regex("\\.arm\\(|CameraNode\\.arm\\(|armLocally|startForegroundService|CameraArmActivity::class")
        assertFalse("MeshNode must not arm the camera", arms.containsMatchIn(code(node)))
        // MeshHost arms in exactly one place, startFor, and calls it only after checkStart (an approved viewer the owner allowed here) said yes.
        val h = code(host)
        assertEquals("MeshHost arms only in startFor", listOf("camera.arm()", "CameraArmActivity::class"), arms.findAll(h).map { it.value }.toList().map { if (it == ".arm(") "camera.arm()" else it })
        assertEquals("startFor is called once", 1, Regex("startFor\\(ok\\.").findAll(h).count())
        assertTrue("startFor runs after checkStart", h.indexOf("checkStart(") in 0 until h.indexOf("startFor(ok."))
        val arm = File(root, "src/ultimateplus/java/app/ultimate/mesh/CameraArmActivity.kt").readText()
        assertTrue("the start screen checks again", Regex("mayStart\\(asker\\)[^\\n]*\\.arm\\(\\)").containsMatchIn(arm))
        val manifest = File(root, "src/ultimateplus/AndroidManifest.xml").readText()
        val svc = Regex("<service[^>]*CameraNodeService[^>]*?(/>|>.*?</service>)", RegexOption.DOT_MATCHES_ALL).find(manifest)!!.value
        assertFalse("no intent filter can start the camera service from outside", svc.contains("intent-filter")); assertTrue(svc.contains("android:exported=\"false\""))
        val start = Regex("<activity[^>]*CameraArmActivity[^>]*?(/>|>.*?</activity>)", RegexOption.DOT_MATCHES_ALL).find(manifest)!!.value
        assertFalse(start.contains("intent-filter")); assertTrue(start.contains("android:exported=\"false\""))
        val boot = Regex("<receiver[^>]*>.*?</receiver>", RegexOption.DOT_MATCHES_ALL).findAll(manifest).filter { it.value.contains("BOOT_COMPLETED") }.map { it.value }.toList()
        assertTrue("no boot receiver mentions the camera", boot.none { it.contains("camera", ignoreCase = true) || it.contains("CameraNode") })
    }

    @Test fun aCameraThatIsNotLiveYetServesNothingAndDoesNotRecordTheAsker() {
        var live = false
        val g = ViewerGrants()
        val gate2 = ViewerGate(g, { true }, { NetworkPolicy.LOCAL_ONLY }, { "c" }, serving = { live })
        val flip = SoftwareSigner()
        val args = ViewerAuth.sign(flip, "c", Cmd.CAM_FRAME, emptyMap(), "Z Flip 6", System.currentTimeMillis())
        val r = gate2.check("127.0.0.1", Cmd.CAM_FRAME, args) as ViewerGate.Result.Refuse
        assertEquals(ViewerGate.Code.NOT_READY, r.code); assertTrue(g.all().isEmpty())
        assertFalse("a viewer keeps asking while the camera comes back, so this is not a final answer", ViewerGate.isFinal(r.reason))
        live = true
        gate2.check("127.0.0.1", Cmd.CAM_FRAME, ViewerAuth.sign(flip, "c", Cmd.CAM_FRAME, emptyMap(), "Z Flip 6", System.currentTimeMillis()))   // becomes pending
        g.approve(fp(flip))
        assertTrue(gate2.check("127.0.0.1", Cmd.CAM_FRAME, ViewerAuth.sign(flip, "c", Cmd.CAM_FRAME, emptyMap(), "Z Flip 6", System.currentTimeMillis())) is ViewerGate.Result.Allow)
    }

    @Test fun aViewerStopsAskingOnTheOwnersAnswersButKeepsAskingThroughHiccups() {
        val reasons = mutableMapOf<ViewerGate.Code, String>()
        var armedNow = false; var live = true; var policy = NetworkPolicy.LOCAL_ONLY; var host = "127.0.0.1"
        val g = ViewerGrants(); val gate2 = ViewerGate(g, { armedNow }, { policy }, { "c" }, serving = { live })
        val flip = SoftwareSigner()
        fun ask() = gate2.check(host, Cmd.CAM_FRAME, ViewerAuth.sign(flip, "c", Cmd.CAM_FRAME, emptyMap(), "Z Flip 6", System.currentTimeMillis())) as ViewerGate.Result.Refuse
        fun note(r: ViewerGate.Result.Refuse) { reasons[r.code] = r.reason }
        note(ask())                                  // not armed
        armedNow = true; host = "100.101.102.103"; note(ask())   // on Tailscale under local-only
        host = "127.0.0.1"; note(ask())              // pending
        g.approve(fp(flip)); g.revoke(fp(flip)); note(ask())     // removed
        live = false; note(ask())                    // starting / reconnecting
        for (c in listOf(ViewerGate.Code.NOT_ARMED, ViewerGate.Code.NETWORK, ViewerGate.Code.PENDING, ViewerGate.Code.REVOKED)) assertTrue("$c: ${reasons[c]}", ViewerGate.isFinal(reasons[c]))
        assertFalse(ViewerGate.isFinal(reasons[ViewerGate.Code.NOT_READY])); assertFalse(ViewerGate.isFinal("repeated request")); assertFalse(ViewerGate.isFinal("connection reset")); assertFalse(ViewerGate.isFinal(null))
    }
}
