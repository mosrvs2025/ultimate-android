package app.ultimate

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.ultimate.launcher.LauncherRepo
import app.ultimate.launcher.People
import app.ultimate.launcher.PeopleMath
import app.ultimate.launcher.Person
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PeopleTest {
    @Test fun youAreAlwaysThereAndFirst() {
        assertEquals(listOf(Person("me", "Me")), PeopleMath.decode(null))
        val l = PeopleMath.add(PeopleMath.decode(null), " Sam\t ")!!
        assertEquals("Sam", l[1].name); assertEquals(l, PeopleMath.decode(PeopleMath.encode(l)))
        assertEquals(listOf("me", "p1"), PeopleMath.decode("p1\tSam\t1\nguest\tX\t0\n../x\tY\t0\nbroken").map { it.id })
    }

    @Test fun thereIsAnEndToIt() {
        var l = PeopleMath.decode(null); while (true) l = PeopleMath.add(l, "Someone") ?: break
        assertEquals(PeopleMath.MOST, l.size); assertEquals(l.size, l.map { it.id }.toSet().size); assertNull(PeopleMath.add(PeopleMath.decode(null), "  "))
    }

    @Test fun onlyYourHomeAsksForTheLock() {
        assertTrue(PeopleMath.asks("guest", "me")); assertTrue(PeopleMath.asks("p1", "me")); assertFalse(PeopleMath.asks("me", "p1")); assertFalse(PeopleMath.asks("me", "guest"))
    }

    @Test fun yourThingsKeepTheirNames() {
        assertEquals("launcher", PeopleMath.file("launcher", "me")); assertEquals("launcher@p1", PeopleMath.file("launcher", "p1"))
    }

    @Test fun aGuestReachesHomeAndTheAlarmOnly() {
        assertTrue(People.shut(true, "app.ultimate.MainActivity")); assertTrue(People.shut(true, "app.ultimate.voice.VoiceActivity")); assertTrue(People.shut(true, "app.ultimate.player.PlayerActivity"))
        assertFalse(People.shut(true, "app.ultimate.launcher.HomeActivity")); assertFalse(People.shut(true, "app.ultimate.orb.NightActivity")); assertFalse(People.shut(false, "app.ultimate.MainActivity"))
    }

    @Test fun everyoneHasTheirOwnHome() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        LauncherRepo(c).setDockPinned(listOf("mine"))
        val sam = People.get(c).add("Sam")!!
        c.getSharedPreferences("people", 0).edit().putString("now", sam.id).commit()
        // As after a restart: who is on is read from what was kept.
        People::class.java.getDeclaredField("one").apply { isAccessible = true }.set(null, null)
        assertEquals(sam.id, People.who(c)); assertEquals(emptyList<String>(), LauncherRepo(c).dockPinned.value)
        LauncherRepo(c).setDockPinned(listOf("theirs"))
        c.getSharedPreferences("people", 0).edit().putString("now", "me").commit()
        People::class.java.getDeclaredField("one").apply { isAccessible = true }.set(null, null)
        assertEquals(listOf("mine"), LauncherRepo(c).dockPinned.value)
        People.get(c).remove(sam.id); assertEquals(1, People.get(c).all.value.size); assertTrue(c.getSharedPreferences("launcher@${sam.id}", 0).all.isEmpty())
    }
}
