package app.ultimate

import app.ultimate.skate.*
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class BigScreenTest {
    @Test fun aPictureIsWhatTheRideIs() { val r = Ride(3).apply { start() }; r.trick(Flick(Trick.Kickflip, 1, -1)); repeat(20) { r.step(1 / 60f, 0.2f, 0f) }; val j = JSONObject(BigScreen.line(r, 700)); assertEquals(Ride.Phase.Go.ordinal, j.getInt("p")); assertEquals(700, j.getInt("r")); assertEquals("Kickflip", j.getString("c")); val b = j.getJSONArray("b"); assertEquals(10, b.length()); assertEquals(r.z.toDouble(), b.getDouble(2), 0.001); assertEquals(r.roll.toDouble(), b.getDouble(4), 0.001)
        assertEquals(r.things.size, j.getJSONArray("o").length()); assertEquals("the page counts on this order", listOf("Rail", "Box", "Ramp", "Star"), Kind.entries.map { it.name }); assertEquals(listOf("Push", "Pop", "Land", "Grind", "Star", "Bail", "Bank", "Over"), Beat.entries.map { it.name }); assertTrue("small enough for 60 a second", j.toString().length < 4_000) }

    /** Over a real socket, as a browser gets it. */
    @Test fun aBrowserGetsIt() { val server = ServerSocket(0); var open = true; val t = thread { server.accept().use { s -> runCatching { BigScreen.stream(s.getOutputStream()) { open } } } }
        Socket("127.0.0.1", server.localPort).use { c -> c.soTimeout = 5_000; val l = c.getInputStream().bufferedReader(); assertEquals("HTTP/1.1 200 OK", l.readLine()); generateSequence { l.readLine() }.first { it.isEmpty() }; assertEquals("data: {\"p\":-1}", l.readLine()); assertEquals(1, BigScreen.watching.value)
            val r = Ride(1); BigScreen.show(BigScreen.line(r, 0)); val first = generateSequence { l.readLine() }.first { it.startsWith("data: {\"p\":0") }; assertEquals(0, JSONObject(first.removePrefix("data: ")).getInt("s")); open = false; BigScreen.show(null) }
        t.join(5_000); assertFalse(t.isAlive); assertEquals(0, BigScreen.watching.value); server.close() }

    @Test fun itSounds() { val m = RideMix(); val b = ShortArray(4_800); m.fill(b); assertTrue(b.all { it.toInt() == 0 }); assertTrue(m.silent); m.speed = 8f; m.rolling = true; repeat(4) { m.fill(b) }; val roll = b.maxOf { kotlin.math.abs(it.toInt()) }; assertTrue("$roll", roll in 400..20_000); m.rolling = false; m.grinding = true; repeat(4) { m.fill(b) }; val steel = b.maxOf { kotlin.math.abs(it.toInt()) }; assertTrue("$steel", steel in 400..24_000)
        m.grinding = false; for (x in Beat.entries) { m.beat(x); m.fill(b); assertTrue("$x", b.maxOf { kotlin.math.abs(it.toInt()) } in 500..30_000) }; repeat(60) { m.fill(b) }; assertTrue("and stops", m.silent) }
}
