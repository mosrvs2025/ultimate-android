package app.ultimate.drive

import app.ultimate.drive.BeltStrap.Look
import app.ultimate.drive.BeltStrap.Pt
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** Synthetic pictures only: a grey "shirt" with noise, and a dark band drawn where a strap would be. */
class BeltStrapTest {
    private val w = 240
    private val h = 320
    private val ls = Pt(70f, 90f)
    private val rs = Pt(170f, 90f)
    private val lh = Pt(80f, 260f)
    private val rh = Pt(160f, 260f)

    private fun shirt(base: Int = 150, seed: Int = 1): IntArray { val r = Random(seed); return IntArray(w * h) { (base + r.nextInt(-12, 13)).coerceIn(0, 255) } }

    /** Darkens a band [width] px wide around the line from [a] to [b]. */
    private fun band(img: IntArray, a: Pt, b: Pt, width: Float = 14f, value: Int = 40) {
        val dx = b.x - a.x; val dy = b.y - a.y; val len2 = dx * dx + dy * dy
        for (y in 0 until h) for (x in 0 until w) {
            val t = ((x - a.x) * dx + (y - a.y) * dy) / len2
            val px = a.x + t * dx; val py = a.y + t * dy
            if (t in -0.1f..1.1f && kotlin.math.hypot(x - px, y - py) < width / 2) img[y * w + x] = value
        }
    }

    private fun look(img: IntArray, hips: Boolean = true) = BeltStrap.look(img, w, h, ls, rs, if (hips) lh else null, if (hips) rh else null)

    @Test fun strapFromLeftShoulderIsSeen() {
        val img = shirt(); band(img, ls, rh)
        assertEquals(Look.Seen, look(img).look)
    }

    @Test fun strapFromRightShoulderIsSeen() {
        val img = shirt(seed = 2); band(img, rs, lh)
        assertEquals(Look.Seen, look(img).look)
    }

    @Test fun strapIsSeenWithHipsOutOfView() {
        val img = shirt(seed = 3); band(img, ls, Pt(rs.x, rs.y + 140f))
        assertEquals(Look.Seen, look(img, hips = false).look)
    }

    @Test fun plainShirtIsNotSeen() {
        assertEquals(Look.NotSeen, look(shirt(seed = 4)).look)
    }

    @Test fun stripedShirtsAreNotSeen() {
        val across = shirt(seed = 5).also { for (i in it.indices) if ((i / w) % 12 < 6) it[i] = 60 }
        val down = shirt(seed = 6).also { for (i in it.indices) if ((i % w) % 12 < 6) it[i] = 60 }
        assertEquals(Look.NotSeen, look(across).look)
        assertEquals(Look.NotSeen, look(down).look)
    }

    @Test fun darkOrMissingIsCantTell() {
        val dark = shirt(base = 10); band(dark, ls, rh, value = 0)
        assertEquals(Look.CantTell, look(dark).look)
        assertEquals(Look.CantTell, BeltStrap.look(shirt(), w, h, null, rs, lh, rh).look)
        assertEquals(Look.CantTell, BeltStrap.look(shirt(), w, h, Pt(100f, 90f), Pt(110f, 90f), null, null).look)
    }

    @Test fun lightStrapOnDarkShirtIsSeen() {
        val img = shirt(base = 70, seed = 7); band(img, ls, rh, value = 200)
        val r = look(img)
        assertEquals(Look.Seen, r.look)
        assert(abs(r.a - r.b) >= BeltStrap.APART)
    }

    @Test fun steadyNeedsAgreement() {
        val s = BeltStrap.Steady()
        assertEquals(Look.CantTell, s.add(Look.Seen))
        assertEquals(Look.Seen, s.add(Look.Seen))
        assertEquals(Look.Seen, s.add(Look.NotSeen))
        assertEquals(Look.CantTell, s.add(Look.NotSeen))
        assertEquals(Look.NotSeen, s.add(Look.NotSeen))
    }
}
