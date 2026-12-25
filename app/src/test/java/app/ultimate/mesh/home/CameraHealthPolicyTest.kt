package app.ultimate.mesh.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraHealthPolicyTest {
    // ---- health on the wire ----

    @Test fun healthRoundTripsThroughThePayload() {
        val h = CameraHealth(batteryPct = 63, charging = true, tempC = 36.4, thermal = ThermalLevel.WARM, link = LinkQuality.FAIR, uptimeMs = 3_725_000, lastError = "router rebooted",
            profile = CaptureProfile(640, 480, 20), throttled = true)
        assertEquals(h.copy(uptimeMs = 3_725_000), CameraHealth.fromPayload(h.toPayload()))
    }

    @Test fun unknownValuesStayUnknownNeverZero() {
        val p = CameraHealth(thermal = ThermalLevel.NORMAL).toPayload()
        assertFalse(p.containsKey("h.bat")); assertFalse(p.containsKey("h.tmp")); assertFalse(p.containsKey("h.chg"))
        val back = CameraHealth.fromPayload(p)!!
        assertNull(back.batteryPct); assertNull(back.tempC); assertNull(back.charging)
        assertNull("no health at all is not a healthy camera", CameraHealth.fromPayload(emptyMap()))
    }

    @Test fun hostileHealthPayloadsAreBounded() {
        val h = CameraHealth.fromPayload(mapOf("h.th" to "bogus", "h.bat" to "9999", "h.tmp" to "NaN", "h.up" to "-5", "h.err" to "x".repeat(10_000), "h.prof" to "99999999x1@1", "h.lq" to "?"))!!
        assertNull(h.batteryPct); assertNull(h.tempC); assertEquals(0, h.uptimeMs); assertEquals(CameraHealth.MAX_ERROR, h.lastError!!.length); assertNull(h.profile)
        assertEquals(ThermalLevel.NORMAL, h.thermal); assertEquals(LinkQuality.NONE, h.link)
        assertTrue(CameraHealth(lastError = "y".repeat(500)).toPayload().getValue("h.err").length <= CameraHealth.MAX_ERROR)
    }

    @Test fun uptimeText() {
        assertEquals("just now", CameraHealth.uptimeText(30_000)); assertEquals("42 min", CameraHealth.uptimeText(42 * 60_000L)); assertEquals("3 h 12 min", CameraHealth.uptimeText(192 * 60_000L))
    }

    // ---- thermal governor ----

    @Test fun thermalStatusMapsToLevels() {
        assertEquals(listOf(ThermalLevel.NORMAL, ThermalLevel.WARM, ThermalLevel.WARM, ThermalLevel.HOT, ThermalLevel.CRITICAL, ThermalLevel.CRITICAL, ThermalLevel.CRITICAL), (0..6).map(ThermalLevel::ofStatus))
    }

    @Test fun severeStatusOrHotBatteryLowersTheProfile() {
        val g = ThermalGovernor()
        assertEquals(0, g.update(2, 40.0, 0)); assertEquals(CaptureProfile(640, 480, 20), g.profile(CameraQuality.STANDARD))
        assertEquals(1, g.update(3, 40.0, 1)); assertEquals(CaptureProfile(320, 240, 8), g.profile(CameraQuality.STANDARD))
        assertEquals(CaptureProfile(640, 480, 10), g.profile(CameraQuality.HIGH))
        assertEquals(2, g.update(4, null, 2)); assertEquals(CaptureProfile(320, 240, 5), g.profile(CameraQuality.HIGH))
        val h = ThermalGovernor(); assertEquals("battery temperature alone throttles", 1, h.update(0, 42.5, 0)); assertEquals(2, h.update(0, 47.0, 1))
    }

    @Test fun everyDegradedProfileIsLowerThanTheChosenOneAndNeverAboveIt() {
        for (q in CameraQuality.entries) for (level in 1..2) {
            val p = ThermalGovernor.degrade(q, level)
            assertTrue("$q@$level", p.fps <= q.fps && p.width <= q.width && p.height <= q.height)
        }
    }

    @Test fun recoveryNeedsCoolingAndTime_soItDoesNotFlap() {
        val g = ThermalGovernor(holdMs = 60_000)
        g.update(3, 43.0, 0)
        assertEquals("still hot", 1, g.update(3, 43.0, 100_000))
        assertEquals("cool but held", 1, g.update(0, 30.0, 30_000))
        assertEquals("just under the line is not cool enough", 1, g.update(0, 41.0, 120_000))
        assertEquals("cooled and held", 0, g.update(0, 36.0, 120_000))
        assertEquals("a flicker back above the line steps down at once", 1, g.update(3, 43.0, 121_000))
    }

    @Test fun criticalStepsDownOneLevelAtATime() {
        val g = ThermalGovernor(holdMs = 10_000); g.update(5, null, 0)
        assertEquals(2, g.level); assertEquals(1, g.update(0, null, 20_000)); assertEquals(0, g.update(0, null, 40_000))
    }

    // ---- link quality ----

    @Test fun linkQualityFollowsStateAndRecentReconnects() {
        val t = LinkQualityTracker(windowMs = 600_000)
        assertEquals(LinkQuality.NONE, t.quality(CameraState.Stopped, 0)); assertEquals(LinkQuality.NONE, t.quality(CameraState.Offline(0), 0))
        assertEquals(LinkQuality.GOOD, t.quality(CameraState.Live(), 0))
        t.noteDrop(1_000); assertEquals(LinkQuality.FAIR, t.quality(CameraState.Live(), 2_000))
        t.noteDrop(2_000); t.noteDrop(3_000); assertEquals(LinkQuality.POOR, t.quality(CameraState.Live(), 4_000))
        assertEquals(LinkQuality.POOR, t.quality(CameraState.Reconnecting(1, 0, ""), 4_000))
        assertEquals("old drops age out", LinkQuality.GOOD, t.quality(CameraState.Live(), 4_000_000))
    }

    // ---- network policy ----

    @Test fun localOnlyAdmitsLanAddressesAndRefusesEverythingElse() {
        val p = NetworkPolicy.LOCAL_ONLY
        for (ok in listOf("192.168.1.20", "10.0.0.5", "172.16.0.1", "172.31.255.254", "169.254.3.4", "127.0.0.1", "::1", "fe80::1%wlan0", "fd12:3456:789a::1", "::ffff:192.168.0.9", "[fe80::abcd]"))
            assertTrue(ok, p.allowsPeer(ok))
        for (no in listOf("8.8.8.8", "172.32.0.1", "172.15.0.1", "100.64.0.1", "100.101.102.103", "fd7a:115c:a1e0::1", "2001:4860:4860::8888", "::ffff:8.8.8.8", "192.169.1.1", "", "example.com", "300.1.1.1", "1.2.3", "fe80::g", null.toString()))
            assertFalse(no, p.allowsPeer(no))
        assertFalse(p.allowsPeer(null))
    }

    @Test fun awayFromHomeAlsoAdmitsTailscaleAndIsOffUntilChosen() {
        val p = NetworkPolicy.PRIVATE_NETWORK
        assertTrue(p.allowsPeer("100.101.102.103")); assertTrue(p.allowsPeer("fd7a:115c:a1e0::1")); assertTrue(p.allowsPeer("192.168.1.2"))
        assertFalse(p.allowsPeer("8.8.8.8")); assertFalse(p.allowsPeer("100.128.0.1"))
        assertEquals(NetworkPolicy.LOCAL_ONLY, NetworkPolicy.DEFAULT)
        assertEquals("kept", p, app.ultimate.mesh.home.CameraConfig.decode(app.ultimate.mesh.home.CameraConfig(policy = p).encode()).policy); assertEquals("nonsense is the safe one", NetworkPolicy.LOCAL_ONLY, NetworkPolicy.of("ANYTHING"))
        // The watching phone gives its Tailscale address away only to a camera it reaches that way.
        assertEquals(p, NetworkPolicy.toWatch("100.101.102.103")); for (h in listOf("192.168.1.20", "8.8.8.8", null)) assertEquals("$h", NetworkPolicy.LOCAL_ONLY, NetworkPolicy.toWatch(h))
    }

    @Test fun stunIsNeverAllowed() { NetworkPolicy.entries.forEach { assertFalse(it.stunAllowed) } }

    private val sdp = listOf(
        "v=0", "m=video 9 UDP/TLS/RTP/SAVPF 96", "c=IN IP4 203.0.113.9",
        "a=candidate:1 1 udp 2122260223 192.168.1.20 50000 typ host generation 0",
        "a=candidate:2 1 udp 2122194687 100.101.102.103 50001 typ host generation 0",
        "a=candidate:3 1 udp 1686052607 203.0.113.9 50000 typ srflx raddr 192.168.1.20 rport 50000",
        "a=candidate:4 1 udp 41885439 198.51.100.7 60000 typ relay raddr 0.0.0.0 rport 0",
        "a=candidate:5 1 udp 2122129151 2001:db8::5 50002 typ host generation 0",
        "a=candidate:6 1 udp 2122063615 fe80::1 50003 typ host generation 0",
        "a=candidate:7 1 udp 2122000000 abcd-1234.local 50004 typ host generation 0",
        "a=end-of-candidates", "",
    ).joinToString("\r\n")

    @Test fun localOnlyStripsPublicRelayedAndOverlayCandidatesFromACall() {
        val out = SdpPolicy.filter(sdp, NetworkPolicy.LOCAL_ONLY)
        assertEquals(listOf("192.168.1.20", "fe80::1", "abcd-1234.local"), SdpPolicy.candidateAddresses(out))
        assertTrue(out.contains("c=IN IP4 0.0.0.0")); assertFalse(out.contains("203.0.113.9")); assertTrue(out.contains("a=end-of-candidates")); assertTrue(out.contains("\r\n"))
    }

    @Test fun awayFromHomeKeepsTheOverlayAddressButStillNoPublicOnes() {
        val out = SdpPolicy.filter(sdp, NetworkPolicy.PRIVATE_NETWORK)
        assertEquals(listOf("192.168.1.20", "100.101.102.103", "fe80::1", "abcd-1234.local"), SdpPolicy.candidateAddresses(out))
    }

    @Test fun mixedLineBreaksCannotSmuggleACandidateOrAddressPastTheFilter() {
        val smuggled = "v=0\r\no=- 1 2 IN IP4 203.0.113.50\nm=video 9 UDP/TLS/RTP/SAVPF 96\nc=IN IP4 203.0.113.9\n" +
            "a=candidate:3 1 udp 1 203.0.113.9 50000 typ srflx raddr 0.0.0.0 rport 0\na=rtcp:9 IN IP4 198.51.100.7\n" +
            "a=candidate:2 1 udp 1 100.101.102.103 50001 typ host\ra=candidate:1 1 udp 1 192.168.1.20 50000 typ host\n"
        val out = SdpPolicy.filter(smuggled, NetworkPolicy.LOCAL_ONLY)
        for (bad in listOf("203.0.113", "198.51.100", "100.101.102.103", "srflx")) assertFalse(bad + " left in: " + out, out.contains(bad))
        assertEquals(listOf("192.168.1.20"), SdpPolicy.candidateAddresses(out))
        assertTrue(out.contains("c=IN IP4 0.0.0.0")); assertTrue(out.contains("a=rtcp:9 IN IP4 0.0.0.0")); assertTrue(out.contains("o=- 1 2 IN IP4 0.0.0.0"))
        assertFalse("every line ends the same way", out.replace("\r\n", "").contains("\n") || out.replace("\r\n", "").contains("\r"))
    }

    @Test fun aCandidateLineThatDoesNotParseIsDroppedNotPassedThrough() {
        val odd = listOf("a=candidate:9  1 udp 1 8.8.8.8 5 typ  HOST", "A=CANDIDATE:9 1 udp 1 8.8.8.8 5 typ host", "a=candidate:9 1 udp 1 8.8.8.8 5 TYP RELAY", "a=candidate:garbage 8.8.8.8",
            "a=remote-candidates:1 8.8.8.8 5000", "a=candidate:1 1 udp 1 192.168.1.20 50000 typ host").joinToString("\n")
        val out = SdpPolicy.filter(odd, NetworkPolicy.LOCAL_ONLY)
        assertFalse(out, out.contains("8.8.8.8")); assertEquals(listOf("192.168.1.20"), SdpPolicy.candidateAddresses(out))
    }

    @Test fun anAddressWithLeadingZerosIsNotALocalAddress() {
        for (no in listOf("010.0.0.1", "192.168.001.1", "192.168.1.01", "00.0.0.1", "0127.0.0.1")) assertFalse(no, NetworkPolicy.LOCAL_ONLY.allowsPeer(no))
        assertTrue(NetworkPolicy.LOCAL_ONLY.allowsPeer("10.0.0.1")); assertTrue(NetworkPolicy.LOCAL_ONLY.allowsPeer("192.168.0.1"))
        assertFalse(SdpPolicy.filter("a=candidate:1 1 udp 1 010.0.0.1 5 typ host", NetworkPolicy.LOCAL_ONLY).contains("010.0.0.1"))
    }

    // ---- config ----

    @Test fun configRoundTripsAndSanitises() {
        val c = CameraConfig("Garage", CameraQuality.HIGH, audio = true, policy = NetworkPolicy.LOCAL_ONLY)
        assertEquals(c, CameraConfig.decode(c.encode()))
        val d = CameraConfig.decode(mapOf("name" to "a\u0000b\nc" + "x".repeat(99), "quality" to "ULTRA", "audio" to "yes", "policy" to "WORLD"))
        assertEquals(CameraQuality.STANDARD, d.quality); assertFalse("anything but 1 is off", d.audio); assertEquals(NetworkPolicy.LOCAL_ONLY, d.policy)
        assertTrue(d.name.length <= CameraConfig.MAX_NAME && d.name.none { it.isISOControl() })
        assertEquals(CameraConfig(), CameraConfig.decode(emptyMap()))
        assertEquals("Pixel 3", CameraConfig(name = "  ").displayName("Pixel 3"))
    }

    @Test fun nothingInTheConfigCanArmTheCamera() {
        // The configuration has no field that says "start by itself"; only the marker records that it was armed, and only a notice reads it.
        assertEquals(setOf("name", "quality", "audio", "policy"), CameraConfig().encode().keys)
        assertEquals(RestoreNotice.None, CameraRestore.notice(ArmMarker(false, 0), false))
        assertEquals(RestoreNotice.Interrupted(5), CameraRestore.notice(ArmMarker(true, 5), false))
        assertEquals(RestoreNotice.None, CameraRestore.notice(ArmMarker(true, 5), true))
    }
}
