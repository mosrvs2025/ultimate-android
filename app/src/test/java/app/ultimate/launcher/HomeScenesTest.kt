package app.ultimate.launcher

import app.ultimate.drive.Trip
import app.ultimate.schedule.CalEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class HomeScenesTest {
    private val zone = ZoneId.of("America/New_York")
    private val day = LocalDate.of(2026, 12, 23)   // a Wednesday
    private fun at(h: Int, m: Int = 0, d: LocalDate = day) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private val all = SceneKind.entries.toSet()
    private fun event(title: String, from: Long, place: String = "") = CalEvent(1, title, from, from + 3_600_000L, false, 1, "Mine", location = place)
    private fun facts(now: Long) = SceneFacts(now, zone)
    private val song = LastPlayed("Quiet fans", "Workshop Weekly", "p.tube", "Tube", live = true)

    @Test fun nothingGoingOnIsNoScene() { for (h in 4..19) assertNull("$h", HomeScenes.pick(facts(at(h)), all)) }

    @Test fun theCarComesFirstAndSaysHowItKnows() {
        val f = facts(at(8)).copy(driveSince = at(7, 50), carName = "Civic", maps = "p.maps", music = "p.music", budsSince = at(7, 58), last = song, wokeAt = at(7), sleepMin = 400)
        val s = HomeScenes.pick(f, all)!!
        assertEquals(SceneKind.Car, s.kind); assertEquals("Because Civic connected", s.because)
        assertEquals(listOf("p.maps", "p.music"), s.dockFirst); assertEquals(SideFace.Drive, s.dial); assertTrue(s.grow > 1f)
        assertEquals("Because you're moving at driving speed", HomeScenes.pick(f.copy(carName = null), all)!!.because)
        // Switched off, the next that fits takes its place.
        assertEquals(SceneKind.Buds, HomeScenes.pick(f, all - SceneKind.Car)!!.kind)
    }

    @Test fun earphonesOfferWhatYouLastPlayedUntilSomethingPlays() {
        val f = facts(at(14)).copy(budsSince = at(13, 55), budsName = "Buds3 Pro", last = song)
        val s = HomeScenes.pick(f, all)!!
        assertEquals("Because Buds3 Pro connected", s.because)
        assertEquals(SceneDo.Play, s.lines.single().does); assertEquals("Workshop Weekly · Tube", s.lines.single().sub)
        assertNull(HomeScenes.pick(f.copy(played = true), all)); assertNull(HomeScenes.pick(f.copy(now = at(14, 6)), all)); assertNull(HomeScenes.pick(f.copy(last = null), all))
        // A player that has gone can't carry on by itself, so the button only says it opens.
        val gone = HomeScenes.pick(f.copy(last = LastPlayed("", "", "p.tube", "Tube", live = false), budsName = null), all)!!
        assertEquals("Open", gone.lines.single().button); assertEquals("Tube", gone.lines.single().title); assertEquals("", gone.lines.single().sub); assertEquals("Because your earphones connected", gone.because)
    }

    @Test fun theMorningTellsOnlyWhatIsKnown() {
        val f = facts(at(7, 10)).copy(wokeAt = at(7), lastLook = at(1, 12), sleepMin = 432, usual = UsualDrive(8 * 60 + 9, 24), events = listOf(event("Dentist", at(9, 30), "12 Elm St\nTown"), event("Later", at(15))))
        val s = HomeScenes.pick(f, all)!!
        assertEquals("Because it's your first look since 1:12 am", s.because)
        assertEquals(listOf("7 h 12 min", "Dentist", "8:10 am"), s.lines.map { it.title })
        assertEquals("At 9:30 am · 12 Elm St", s.lines[1].sub); assertEquals("You usually leave, 24 min drive", s.lines[2].sub); assertEquals(SideFace.Next, s.dial)
        // Past your usual time it no longer says so; nothing known, no card; and it is over after two and a half hours.
        assertEquals(1, HomeScenes.pick(f.copy(now = at(8, 30), events = null), all)!!.lines.size)
        assertNull(HomeScenes.pick(f.copy(sleepMin = null, usual = null, events = null), all)); assertNull(HomeScenes.pick(f.copy(now = at(9, 31)), all))
    }

    @Test fun theFirstLookNeedsARestAndHappensOnceADay() {
        assertNull(FirstLook.woke(null, at(7), null, zone)); assertNull(FirstLook.woke(at(5), at(7), null, zone))
        assertEquals(at(7), FirstLook.woke(at(1), at(7), null, zone))
        assertEquals("kept", at(7), FirstLook.woke(at(7), at(11, 30), at(7), zone))
        assertNull("an afternoon away is not a morning", FirstLook.woke(at(8), at(14), at(7, 0, day.minusDays(1)), zone))
        assertEquals(at(6), FirstLook.woke(at(23, 0, day.minusDays(1)), at(6), at(7, 0, day.minusDays(1)), zone))
    }

    @Test fun theEveningBeginsByTheAlarmOrAtTen() {
        assertNull(HomeScenes.pick(facts(at(21, 59)), all)); assertEquals("Because it's late", HomeScenes.pick(facts(at(22)), all)!!.because)
        val tomorrow = day.plusDays(1)
        val early = facts(at(20, 45)).copy(alarm = at(5, 30, tomorrow))
        assertEquals("Because your alarm is at 5:30 am", HomeScenes.pick(early, all)!!.because); assertNull(HomeScenes.pick(early.copy(now = at(20, 15)), all))
        // A late alarm waits, but never past half past eleven.
        val late = facts(at(23)).copy(alarm = at(11, 0, tomorrow)); assertNull(HomeScenes.pick(late, all)); assertNotNull(HomeScenes.pick(late.copy(now = at(23, 30)), all))
    }

    @Test fun oneEveningGoesOnPastMidnight() {
        val tomorrow = day.plusDays(1)
        val events = listOf(event("Today's", at(9)), event("Stand-up", at(9, 0, tomorrow)), event("After", at(9, 0, tomorrow.plusDays(1))))
        val before = HomeScenes.pick(facts(at(23, 50)).copy(events = events, alarm = at(7, 0, tomorrow), battery = 23), all)!!
        val after = HomeScenes.pick(facts(at(0, 30, tomorrow)).copy(events = events, alarm = at(7, 0, tomorrow), battery = 23, charging = true), all)!!
        assertEquals(before.key, after.key); assertEquals("Stand-up", before.lines[0].title); assertEquals("Stand-up", after.lines[0].title)
        assertEquals("Tomorrow at 9 am", before.lines[0].sub); assertEquals("At 9 am", after.lines[0].sub)
        assertEquals(listOf("7 am", "23%"), before.lines.drop(1).map { it.title }); assertEquals("charging needs no reminder", 2, after.lines.size)
        assertNull(HomeScenes.pick(facts(at(4, 0, tomorrow)), all)); assertEquals(1f, before.dim)
        // Without calendar access it says nothing about tomorrow; with an empty day it says so.
        assertEquals(listOf("No alarm"), HomeScenes.pick(facts(at(23)), all)!!.lines.map { it.title }); assertEquals("Nothing on", HomeScenes.pick(facts(at(23)).copy(events = emptyList()), all)!!.lines[0].title)
    }

    private fun evening(d: Long) = HomeScenes.pick(facts(at(23, 0, day.plusDays(d))), all)!!
    @Test fun puttingAwayIsForThisOnceAndNoVoteAgainstIt() {
        var m = SceneMemory().putAway(evening(0)).fold(SceneKind.Evening, true); assertTrue(m.strikes.isEmpty()); assertTrue(evening(0).key in m.away); assertFalse(evening(1).key in m.away)
        assertEquals(m, SceneMemory.decode(m.encode())); m = m.fold(SceneKind.Evening, false); assertTrue(m.small.isEmpty())
    }
    @Test fun undoIsForThisTimeAndTwiceInARowIsForGood() {
        var m = SceneMemory().shown(evening(0))
        val (one, stop1) = m.undo(evening(0)); assertFalse(stop1)
        assertNull(HomeScenes.pick(facts(at(23, 30)), all, one)); assertNotNull("the next one shows", HomeScenes.pick(facts(at(23, 0, day.plusDays(1))), all, one))
        assertEquals("the same one twice counts once", false, one.undo(evening(0)).second)
        assertTrue(one.shown(evening(1)).undo(evening(1)).second)
        // One left alone in between starts the count again.
        m = one.shown(evening(1)).shown(evening(2)); assertFalse(m.undo(evening(2)).second)
        assertEquals(m, SceneMemory.decode(m.encode())); assertEquals(SceneMemory(), SceneMemory.decode(null)); assertEquals(SceneMemory(), SceneMemory.decode("|x=|Nope=3,Car"))
    }

    private fun trip(d: LocalDate, h: Int, m: Int, min: Int) = Trip(at(h, m, d), at(h, m, d) + min * 60_000L, 9_000.0, min * 60_000L, 0, 20f, 1, 0, 0, 0, 0, 0, 0, emptyList())

    @Test fun yourUsualDriveNeedsAHabit() {
        val work = (1..7).map { day.minusDays(it.toLong()) }.filter { it.dayOfWeek.value <= 5 }
        val trips = work.mapIndexed { i, d -> trip(d, 8, 5 + i * 2, 22 + i) } + work.map { trip(it, 17, 30, 40) }
        val u = UsualDrive.find(trips, at(7), zone)!!
        assertTrue("$u", u.leaveMin in 485..495 && u.takesMin in 23..25)
        assertNull("too few", UsualDrive.find(trips.take(3), at(7), zone)); assertNull("not on a Saturday", UsualDrive.find(trips, at(7, 0, LocalDate.of(2026, 12, 26)), zone))
        val scattered = work.mapIndexed { i, d -> trip(d, 5 + i, 0, 20) }; assertNull(UsualDrive.find(scattered, at(7), zone))
    }

    @Test fun theDockKeepsWhatYouChose() {
        assertEquals(listOf("music", "a", "b"), HomeScenes.dock(listOf("maps", "music"), listOf("a", "music", "b"), pinned = listOf("maps"), hidden = emptySet()))
        assertEquals(listOf("a"), HomeScenes.dock(listOf("maps"), listOf("a"), emptyList(), hidden = setOf("maps"))); assertEquals(listOf("a"), HomeScenes.dock(emptyList(), listOf("a"), emptyList(), emptySet()))
    }

    @Test fun biggerNeverSqueezesAnAppOut() {
        assertEquals(1.18f, HomeScenes.grow(1.18f, 4, 62f, 400f), 0f); assertEquals(1f, HomeScenes.grow(1.18f, 5, 62f, 250f), 0f)
        val g = HomeScenes.grow(1.18f, 5, 62f, 340f); assertTrue(g > 1f && 5 * 62f * g <= 340.01f)
    }

    @Test fun theDialGivesWayToBiggerNames() {
        assertEquals(116f, SideRoom.width(336f)!!, 0f); assertEquals(336f - 58f - 162f * 1.18f, SideRoom.width(336f, 1.18f)!!, 0.01f)
        assertEquals(84f, SideRoom.width(300f, 1.18f)!!, 0f); assertNull(SideRoom.width(280f)); assertEquals(190f, SideRoom.width(700f, 1.18f)!!, 0f)
    }

    @Test fun switchedOffStaysOff() {
        assertEquals(emptySet<SceneKind>(), SceneKind.decode(SceneKind.encode(emptySet()))); assertEquals(all, SceneKind.decode(SceneKind.encode(all)))
        val s = LauncherSettings(scenes = setOf(SceneKind.Car), tilt = false); val x = SettingsCodec.extras(s)
        assertEquals(s, SettingsCodec.withExtras(LauncherSettings()) { x[it] }); assertEquals(all, SettingsCodec.withExtras(LauncherSettings()) { null }.scenes)
    }

    @Test fun aStillPhoneDrawsNothingAndAnyPoseIsLevel() {
        val t = TiltMath(); var ms = 0L; var drawn = 0; val r = java.util.Random(1)
        fun hold(x: Float, y: Float, z: Float, n: Int, noise: Float = 0.02f): Int { drawn = 0; repeat(n) { ms += 20; if (t.take(ms, x + (r.nextFloat() - 0.5f) * noise, y, z)) drawn++ }; return drawn }
        assertEquals(0, hold(0f, 6f, 7.7f, 500))
        assertTrue(hold(3f, 6f, 7f, 15) > 3); assertTrue("${t.outX}", t.outX > 0.5f)
        hold(3f, 6f, 7f, 1_000); assertEquals("held there, it is level again", 0f, t.outX, 0.03f)
        assertEquals(0, hold(3f, 6f, 7f, 300))
        assertFalse(t.take(ms + 20, 0f, 0f, 0f)); hold(-9.8f, 0f, 0f, 50); assertTrue(t.outX >= -1f)
    }

    @Test fun openingAFoldGlidesAndTheKeyboardDoesNot() {
        val u = Unfold(); u.sized(1080, 0); assertFalse(u.moving(10))
        u.sized(1080, 1_000); assertFalse(u.moving(1_001)); u.sized(2160, 2_000); assertTrue(u.moving(2_300)); assertFalse(u.moving(2_500))
    }
}
