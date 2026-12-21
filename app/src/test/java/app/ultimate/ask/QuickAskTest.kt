package app.ultimate.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickAskTest {
    private fun c(t: String) = QuickAsk.of(t) as? Quick.Controls
    private fun sum(t: String) = (QuickAsk.of(t) as? Quick.Sum)?.answer

    @Test fun controlsByNameOrItsStart() {
        for ((t, want) in listOf("brightness" to PhoneControl.Brightness, "bri" to PhoneControl.Brightness, "Volume" to PhoneControl.Volume, "flash light" to PhoneControl.Flashlight, "torch" to PhoneControl.Flashlight,
            "turn on the flashlight" to PhoneControl.Flashlight, "wi-fi" to PhoneControl.Wifi, "wifi" to PhoneControl.Wifi, "bluetooth" to PhoneControl.Bluetooth, "do not disturb" to PhoneControl.Dnd, "auto rotate" to PhoneControl.Rotation, "battery saver" to PhoneControl.BatterySaver))
            assertEquals(t, want, c(t)?.list?.first())
        assertEquals(40, c("brightness 40")!!.value); assertEquals(40, c("set volume to 40%")!!.value); assertEquals(100, c("max brightness")!!.value); assertEquals(true, c("flashlight on")!!.on)
        assertTrue(c("brightness")!!.exact); assertTrue(!c("bri")!!.exact)
        for (t in listOf("lightroom", "discord", "how bright is the sun", "volume of a sphere formula", "br", "photos")) assertNull(t, c(t))
    }

    @Test fun sumsAndUnits() {
        assertEquals("54", sum("12*4.5")); assertEquals("12", sum("15% of 80")); assertEquals("1,024", sum("2^10")); assertEquals("14", sum("2+3*4")); assertEquals("20", sum("(2+3)*4"))
        assertEquals("8.0467 km", sum("5 miles in km")); assertEquals("68 °F", sum("20 c to f"))
        for (t in listOf("555-123-4567", "2026-12-21", "7/4/2026", "42", "1/0", "covid-19")) assertNull(t, sum(t))
    }

    @Test fun timersAndAlarms() {
        assertEquals(Quick.Timer(300), QuickAsk.of("timer 5 min")); assertEquals(Quick.Timer(5400), QuickAsk.of("set a timer for 1 hour 30 minutes")); assertEquals(Quick.Timer(600), QuickAsk.of("10 minute timer"))
        assertEquals(Quick.Alarm(7, 30), QuickAsk.of("alarm 7:30 am")); assertEquals(Quick.Alarm(19, 0), QuickAsk.of("wake me up at 7pm")); assertEquals(Quick.Alarm(0, 5), QuickAsk.of("set alarm for 12:05 am"))
        assertNull(QuickAsk.of("alarm 25")); assertNull(QuickAsk.of("timer"))
    }

    @Test fun offersWhatFitsTheMoment() {
        fun a(lux: Float? = 200f, b: Int? = 80, ch: Boolean = false, h: String? = null) = AroundMath.hint(Around(lux, 12, b, ch, h))
        assertNull(a()); assertNull(a(lux = null, b = null))
        assertEquals(PhoneControl.BatterySaver, a(b = 12)!!.controls[0]); assertNull(a(b = 12, ch = true))
        assertEquals(PhoneControl.Volume, a(h = "Buds")!!.controls[0]); assertEquals(PhoneControl.Flashlight, a(lux = 1f)!!.controls[0]); assertEquals(PhoneControl.Brightness, a(lux = 20_000f)!!.controls[0])
    }
}
