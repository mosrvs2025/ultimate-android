package app.ultimate.orb

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class MakingTest {
    private val full = Making(Shape.Dragon, Skin.Scales, Eyes.Cat, Mouth.Fangs, Aura.Flames, 0x00FF7F, 0xABCDEF, 0, Art(listOf(Line(2, 1, floatArrayOf(-0.5f, 0f, 0.25f, 0.5f)), Line(11, 2, floatArrayOf(1.3f, -1.3f, 0f, 0f, 0.1f, 0.1f)))))
    @Test fun `what you made comes back as it was`() { val s = Style(Paint.Mint, Topper.Crown, made = full); val back = Style.decode(s.encode()); assertEquals(s, back); assertEquals(0, back.made.eye)
        val l = back.made.art.lines; assertEquals(2, l.size); assertEquals(-0.5f, l[0].dots[0], 0.001f); assertFalse('|' in s.encode() || ':' in s.encode()) }
    @Test fun `an outfit from before stays short and the same`() { assertEquals("Sky,None,None,None,Cheeky", Style().encode()); assertEquals(Making.NONE, Style.decode("Galaxy,Wizard,None,Cloak,Hype").made) }
    @Test fun `rubbish is left off`() { val s = Style.decode("Mint,Cap,None,None,Hype,Teapot,Spots,Laser,Fangs,None,zzzzzz,12345,-12345,ab.CB!!!!.****"); assertEquals(Making(skin = Skin.Spots, mouth = Mouth.Fangs), s.made); assertEquals(Topper.Cap, s.top) }
    @Test fun `he is never fuller than full`() { var a = Art(); repeat(40) { a = a.plus(Line(0, 0, FloatArray(200))) }; assertTrue(a.size <= Art.MOST); assertTrue(Art.decode(a.encode() + "." + a.encode()).size <= Art.MOST); assertTrue(Style(made = Making(art = a)).encode().length < 20_000)
        assertEquals(2, Art.thin(listOf(Offset(0f, 0f))).size / 2); assertTrue(Art.thin(List(1_000) { Offset(it * 0.001f, 0f) }).size / 2 < 30) }
    @Test fun `every body holds his face and stays in its place`() { for (s in Shape.entries) { val c = Cuts.of(s); val b = c.body.getBounds(); val all = c.all.getBounds()
        assertTrue("$s holds the eyes: $b", b.left < -0.56f && b.right > 0.56f && b.top < -0.5f && b.bottom > 0.6f); assertTrue("$s fits: $all", all.left > -1.3f && all.right < 1.3f && all.top > -1.6f && all.bottom < 1.25f) } }
    @Test fun `colours go round`() { for (t in listOf(0f, 0.2f, 0.5f, 0.8f, 1f)) { val (s, v) = ColourMath.at(t); assertEquals(t, ColourMath.along(s, v), 0.02f) } }
    @Test fun `every rack has what he wears now`() { val s = Style(made = full); for (r in listOf(Rack.Body, Rack.Skin, Rack.Eyes, Rack.Mouth, Rack.Aura)) assertEquals("$r", 1, Racks.of(r, s).count { it.on }); assertTrue(Racks.of(Rack.Color, s).none { it.on }); for ((n, x) in Style.SETS) assertEquals(n, x, Style.decode(x.encode())) }
}
