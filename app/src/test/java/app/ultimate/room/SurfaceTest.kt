package app.ultimate.room

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/** The room in colour, on a made-up room with a red and a blue half and a pretend phone that makes mistakes. */
class SurfaceTest {
    private val world = SimWorld(3f, 4f, 2.4f)
    private fun scan(yaw: Float = 0f, tx: Float = 0f, tz: Float = 0f, step: Int = 4): Surface { val s = Surface(); val phone = SimPhone(hand = false, driftPos = 0f, driftYaw = 0f); val rnd = Random(3); val cams = Sim.walk(world, 1).filterIndexed { i, _ -> i % step == 0 }
        cams.forEachIndexed { k, c -> val rm = Sim.matrix(c); val sp = Sim.toSession(rm, yaw, tx, 0f, tz); val f = Sim.frame(world, rm, sp, phone, rnd, 1_000L + k, false)
            s.add(f, Paint3(f.w, f.h, IntArray(f.w * f.h) { i -> val d = (f.mm[i].toInt() and 0xFFFF) / 1000f; if (d == 0f) -1 else if (Depth.toWorld(i % f.w + 0.5f, i / f.w + 0.5f, d, f.fx, f.fy, f.cx, f.cy, rm).z < 2f) 0xC02020 else 0x2020C0 })) }
        return s }
    /** How far a corner is from the nearest wall, the floor or the ceiling. */
    private fun off(x: Float, y: Float, z: Float) = min(min(min(abs(x), abs(x - 3f)), min(abs(z), abs(z - 4f))), min(abs(y), abs(y - 2.4f)))
    private fun share(m: Mesh, ok: (Int) -> Boolean) = (0 until m.corners).count(ok) / m.corners.toFloat()

    @Test fun theWallsAreWhereTheyAre() { val m = scan().mesh(); assertTrue("${m.faces}", m.faces > 20_000)
        val near = share(m) { off(m.xyz[it * 3], m.xyz[it * 3 + 1], m.xyz[it * 3 + 2]) < 0.04f }; assertTrue("$near", near > 0.93f)
        // Every surface faces into the room, and the triangles are wound that way too, or half the room would be invisible.
        val inward = share(m) { (1.5f - m.xyz[it * 3]) * m.normal[it * 3] + (1.2f - m.xyz[it * 3 + 1]) * m.normal[it * 3 + 1] + (2f - m.xyz[it * 3 + 2]) * m.normal[it * 3 + 2] > 0 }; assertTrue("$inward", inward > 0.95f)
        var right = 0f; var all = 0f; for (t in 0 until m.faces) { fun p(k: Int) = m.tris[t * 3 + k].let { P3(m.xyz[it * 3], m.xyz[it * 3 + 1], m.xyz[it * 3 + 2]) }
            val a = p(0); val u = p(1) - a; val v = p(2) - a; val c = P3(u.y * v.z - u.z * v.y, u.z * v.x - u.x * v.z, u.x * v.y - u.y * v.x); val big = c.dist(P3(0f, 0f, 0f)); all += big; if (c.x * (1.5f - a.x) + c.y * (1.2f - a.y) + c.z * (2f - a.z) > 0) right += big }
        assertTrue("${right / all}", right > all * 0.97f) }

    @Test fun coloursStayWhereTheyWere() { val m = scan().mesh(); val right = share(m) { val z = m.xyz[it * 3 + 2]; val c = m.rgb[it]; abs(z - 2f) < 0.1f || (z < 2f) == ((c shr 16 and 255) > (c and 255)) }; assertTrue("$right", right > 0.97f) }

    @Test fun savedAndReadBack() { val s = scan(step = 8); val o = ByteArrayOutputStream(); s.write(o); val back = Surface.read(ByteArrayInputStream(o.toByteArray()))!!; assertEquals(s.cube, back.cube, 0f); val a = s.mesh(); val b = back.mesh(); assertTrue("${a.faces} ${b.faces}", abs(a.faces - b.faces) < a.faces * 0.05); assertNull(Surface.read(ByteArrayInputStream(ByteArray(40)))) }

    @Test fun anotherVisitLinesUp() { val home = scan(step = 8); val visit = scan(35f, 0.7f, -0.4f, 6); home.absorb(visit, Sim.truth(35f, 0.7f, 0f, -0.4f)); val m = home.mesh(); val near = share(m) { off(m.xyz[it * 3], m.xyz[it * 3 + 1], m.xyz[it * 3 + 2]) < 0.05f }; assertTrue("$near", near > 0.9f)
        val right = share(m) { val z = m.xyz[it * 3 + 2]; val c = m.rgb[it]; abs(z - 2f) < 0.12f || (z < 2f) == ((c shr 16 and 255) > (c and 255)) }; assertTrue("$right", right > 0.95f) }

    @Test fun undoBringsTheOldLookBack() { val dir = File.createTempFile("rooms", "").apply { delete(); mkdirs() }; try { val store = RoomStore(dir); val map = RoomMap(); Sim.scan(world, Sim.walk(world, 1), SimPhone(hand = false), 0f, 0f, 0f, map); val r = store.save("Den", map, emptyList())!!; assertFalse(store.hasLook(r.id)); val first = scan(step = 12); store.saveLook(r.id, first); assertTrue(store.hasLook(r.id)); assertNull(store.look(r.id, before = true))
        store.save("Den", map, emptyList(), id = r.id); store.saveLook(r.id, scan(step = 5)); assertNotNull(store.look(r.id, before = true)); assertTrue(store.look(r.id)!!.size >= first.size); assertTrue(store.undo(r.id)); assertEquals(first.mesh().faces.toFloat(), store.look(r.id)!!.mesh().faces.toFloat(), first.mesh().faces * 0.05f); assertNull(store.look(r.id, before = true)) } finally { dir.deleteRecursively() } }

    @Test fun aFileOtherProgramsOpen() { val m = scan(step = 10).mesh(); val o = ByteArrayOutputStream(); Glb.write(m, "Mo's \"den\"", o); val b = ByteBuffer.wrap(o.toByteArray()).order(ByteOrder.LITTLE_ENDIAN); assertEquals(0x46546C67, b.getInt(0)); assertEquals(2, b.getInt(4)); assertEquals(b.capacity(), b.getInt(8)); val n = b.getInt(12); assertEquals(0, n % 4)
        val j = String(o.toByteArray(), 20, n); assertTrue(j, j.trimEnd().endsWith("}") && "\"count\":${m.corners}" in j && "Mos den" in j); assertEquals(m.corners * 28 + m.tris.size * 4, b.getInt(20 + n)); assertEquals(m.xyz[0], b.getFloat(28 + n), 0f) }

    @Test fun lookingRound() { val lens = ModelView.lens(1000, 2000); val v = ModelView.stand(P3(1f, 1.5f, 2f), 0f, 0f); val p = Depth.toScreen(P3(1f, 1.5f, 0f), v, lens)!!; assertEquals(0.5f, p.first, 0.001f); assertEquals(0.5f, p.second, 0.001f); assertTrue(Depth.toScreen(P3(1.3f, 1.5f, 0f), v, lens)!!.first > 0.5f); assertTrue(Depth.toScreen(P3(1f, 1.8f, 0f), v, lens)!!.second < 0.5f)
        val o = ModelView.orbit(P3(1f, 0f, 1f), 40f, 60f, 5f); val c = Depth.toScreen(P3(1f, 0f, 1f), o, lens)!!; assertEquals(0.5f, c.first, 0.001f); assertEquals(0.5f, c.second, 0.001f); assertTrue(Guide.eye(o).y > 4f)
        // A ray through a spot goes back to the thing drawn there.
        val t = P3(1.6f, 0.4f, -0.5f); val at = Depth.toScreen(t, v, lens)!!; val r = ModelView.ray(v, lens, at.first, at.second); val far = t.dist(P3(1f, 1.5f, 2f)); assertArrayEquals(floatArrayOf(t.x, t.y, t.z), floatArrayOf(1f + r.x * far, 1.5f + r.y * far, 2f + r.z * far), 0.002f) }

    @Test fun walkingStaysInTheRoom() { val s = ModelShape(scan(step = 10).mesh()); val from = P3(1.5f, 1.5f, 2f); val a = ModelView.walk(from, P3(0f, -0.8f, -0.6f), 0f, s); assertEquals(1.5f, a.y, 0f); assertEquals(2f - 1.5f / 0.8f * 0.6f, a.z, 0.01f); assertTrue(ModelView.walk(from, P3(0f, 0.3f, -0.95f), 0f, s).z < 1f); val out = ModelView.walk(P3(0.3f, 1.5f, 2f), P3(-1f, 0f, 0f), 0f, s); assertTrue(out.x >= s.lo.x) }
}
