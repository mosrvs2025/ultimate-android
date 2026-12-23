package app.ultimate.drive

import org.junit.Assert.*
import org.junit.Test

class DriveJournalTest {
    @Test fun transitions() {
        val j = DriveJournal()
        j.record(1,"clip start")
        j.record(12,"end ok")
        j.record(19,"clip restart")
        listOf(true,false,false,true,false).forEach { j.check(20,88,it) }
        val s = j.render()
        assertTrue(s.contains("transitions 2"))
        assertTrue(s.contains("gap 7 ms"))
        assertTrue(s.contains("check 88ms"))
    }
    @Test fun separateConsent() {
        assertEquals("event\n",reportText("event"))
        assertFalse(reportText("",listOf(0.0 to 0.0)).contains("Wi-Fi"))
        assertFalse(reportText("",names=listOf("test")).contains("GPS"))
    }
}
