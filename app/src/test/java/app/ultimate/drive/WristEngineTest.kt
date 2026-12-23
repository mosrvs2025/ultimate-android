package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class WristEngineTest {
    private fun packet(direction:Int)= (1..36).joinToString(";") { i ->
        val speed=if (i in 10..22) direction*300 else 0
        "${i*40},0,0,981,$speed,0,0"
    }
    private fun stroke(direction:Int):FloatArray {
        val samples=mutableListOf<FloatArray>()
        val engine=WristEngine()
        repeat(2) { engine.receive(packet(direction)) { samples.add(it) } }
        return samples.single()
    }
    @Test fun directionalMatchesAndAmbiguity() {
        val right=stroke(1)
        val left=stroke(-1)
        val library=mapOf(0 to List(3){right},1 to List(3){left})
        assertEquals(0,WristEngine.match(right,library))
        assertEquals(1,WristEngine.match(left,library))
        assertNull(WristEngine.match(right,library+(2 to List(3){right})))
        assertNull(WristEngine.match(FloatArray(96),library))
    }
    @Test fun ignoresRestAndBrokenStrokes() {
        val engine=WristEngine()
        engine.receive(packet(0)) { fail() }
        val lines=packet(1).split(';')
        WristEngine().receive((lines.take(14)+lines.drop(21)).joinToString(";")) { fail() }
    }
}
