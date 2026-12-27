package app.ultimate.lens

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class OffersTest {
    private val now = LocalDateTime.of(2026, 12, 26, 15, 0)
    @Test fun codes() {
        assertEquals(listOf(Offer.Wifi("Blue Cafe", "latte;2026")), Offers.code("WIFI:T:WPA;S:Blue Cafe;P:latte\\;2026;;")); assertEquals(listOf(Offer.Wifi("Lobby", null)), Offers.code("WIFI:S:Lobby;T:nopass;;"))
        assertEquals("a bad password is no offer", emptyList<Offer>(), Offers.code("WIFI:T:WPA;S:x;P:short;;")); assertEquals(emptyList<Offer>(), Offers.code("WIFI:T:WEP;S:x;P:12345678;;"))
        assertEquals("Open example.com", Offers.code("https://example.com/menu?t=4").single().label); assertEquals("where it really goes", "Open evil.example", Offers.code("https://bank.com@evil.example/x").single().label)
        assertEquals(listOf(Offer.Copy("intent://x#Intent;end")), Offers.code("intent://x#Intent;end")); assertEquals(listOf(Offer.Mail("hi@example.com")), Offers.code("mailto:hi@example.com?subject=a")); assertEquals(emptyList<Offer>(), Offers.code("  "))
    }
    @Test fun aFlyer() {
        val o = Offers.text("WINTER JAZZ NIGHT\nSaturday, January 9 at 7:30 PM\nDoors 6 PM\nTickets www.example.com/jazz.\nCall (555) 010-4477 or jazz@example.com", now)
        assertEquals(Offer.Date(LocalDate.of(2027, 1, 9), LocalTime.of(19, 30), "WINTER JAZZ NIGHT"), o[0]); assertEquals(Offer.Link("https://www.example.com/jazz"), o[1]); assertEquals(Offer.Call("(555) 010-4477"), o[2]); assertTrue(o.last() is Offer.Copy); assertEquals(Offers.MOST, o.size)
    }
    @Test fun dates() {
        fun d(s: String) = Offers.date(s, now)?.let { it.day to it.time }
        assertEquals(LocalDate.of(2027, 3, 2) to null, d("Closed 2nd of March")); assertEquals(LocalDate.of(2027, 1, 4) to LocalTime.NOON, d("Return by 1/4/27, noon")); assertEquals(LocalDate.of(2027, 1, 1) to LocalTime.of(9, 0), d("Yoga this friday 9am"))
        assertNull("over", d("Sale ends Dec 1, 2026")); assertNull("earlier today", d("Dec 26, 2 PM")); assertNull(d("February 31")); assertNull("a price is no date", d("Coffee \$3.00, tea \$2.50")); assertNull("may isn't always a month", d("You may 2 step"  .replace("2 ", "")))
    }
    @Test fun numbersThatAreNotPhones() { for (s in listOf("\$1,234.56", "Order 123456789012", "2026-12-26", "192.168.1.1")) assertTrue(s, Offers.text(s, now).none { it is Offer.Call }) }
}
