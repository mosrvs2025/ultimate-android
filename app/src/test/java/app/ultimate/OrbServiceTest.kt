package app.ultimate

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import app.ultimate.orb.OrbService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

/** Starts the real orb service and its overlay windows, so a crash while drawing them fails here instead of on a phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OrbServiceTest {
    @Before fun useExplicitAnimationClock() {
        // The orb animates continuously. Auto-advancing vsync prevents idle() from ever draining.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
    }

    // Robolectric adds its own security provider to the whole test JVM; remove it so TLS tests in the same run see the JDK's.
    @After fun restoreSecurityProviders() {
        java.security.Security.getProviders().filter { it.name.contains("Conscrypt", ignoreCase = true) }.forEach { java.security.Security.removeProvider(it.name) }
    }

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private fun windows(): List<View> = org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(context.getSystemService(WindowManager::class.java)).views.filter { it.tag != "tail" }
    private fun tail(): View = org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(context.getSystemService(WindowManager::class.java)).views.single { it.tag == "tail" }

    /** Small editions like Squeeze share this code but have no floating helper. */
    @Before fun onlyWhereThereIsOne() = org.junit.Assume.assumeTrue(BuildConfig.HAS_ORB)

    @Test fun orbAppearsAndBloomsWithoutCrashing() {
        ShadowSettings.setCanDrawOverlays(true)
        val controller = Robolectric.buildService(OrbService::class.java).create()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
        val orb = windows().single()
        orb.measure(View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.AT_MOST), View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.AT_MOST))
        assertTrue(orb.isAttachedToWindow)

        // A tap talks to it.
        val t = SystemClock.uptimeMillis()
        orb.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, 10f, 10f, 0))
        orb.dispatchTouchEvent(MotionEvent.obtain(t, t + 50, MotionEvent.ACTION_UP, 10f, 10f, 0))
        assertEquals(app.ultimate.voice.VoiceActivity::class.java.name, shadowOf(context).nextStartedActivity.component!!.className); assertEquals(1, windows().size)
        // Holding opens the bloom window over the screen.
        orb.dispatchTouchEvent(MotionEvent.obtain(t + 100, t + 100, MotionEvent.ACTION_DOWN, 10f, 10f, 0))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(450))
        orb.dispatchTouchEvent(MotionEvent.obtain(t + 100, t + 600, MotionEvent.ACTION_UP, 10f, 10f, 0))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
        assertEquals(2, windows().size)

        // The start counted as healthy, so the next launch starts it again.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5))
        assertFalse(context.getSharedPreferences("orb", 0).getBoolean("starting", true))
        controller.destroy()
        assertTrue(windows().isEmpty())
    }

    /** Being nice to him starts the trick that goes with his clothes. That runs in the service, where nothing brings a frame clock, and once took the whole app down. */
    @Test fun heMakesRoomForTheMusicButtonsAndGoesBack() {
        ShadowSettings.setCanDrawOverlays(true)
        val controller = Robolectric.buildService(OrbService::class.java).create(); val main = shadowOf(Looper.getMainLooper())
        main.idleFor(java.time.Duration.ofMillis(1_500))
        val at = windows().single().layoutParams as WindowManager.LayoutParams; val x = at.x; val y = at.y; val size = maxOf(at.width, 40)
        val player = android.graphics.Rect(x - 100, y - 10, x + size + 100, y + size + 10)
        try {
            app.ultimate.orb.KeepClear.taken.value = player; repeat(250) { main.idleFor(java.time.Duration.ofMillis(16)) }
            assertTrue("$y to ${at.y}", at.y >= player.bottom || at.y + size <= player.top); assertEquals(x, at.x)
            app.ultimate.orb.KeepClear.taken.value = null; repeat(250) { main.idleFor(java.time.Duration.ofMillis(16)) }
            assertEquals(x to y, at.x to at.y)
        } finally { app.ultimate.orb.KeepClear.taken.value = null; controller.destroy() }
    }

    @Test fun pettingHimPlaysHisTrick() {
        ShadowSettings.setCanDrawOverlays(true); val controller = Robolectric.buildService(OrbService::class.java).create(); val broke = ArrayList<Throwable>(); val me = Thread.currentThread(); val was = me.uncaughtExceptionHandler
        me.setUncaughtExceptionHandler { _, e -> broke += e }
        try {
            fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
            idle(100); val orb = windows().single(); val d = context.resources.displayMetrics.density; val from = SystemClock.uptimeMillis(); var x = 100f * d; val y = 300f * d
            fun touch(what: Int) { val e = MotionEvent.obtain(from, SystemClock.uptimeMillis(), what, x, y, 0); orb.dispatchTouchEvent(e); e.recycle() }
            touch(MotionEvent.ACTION_DOWN)
            // Back and forth over him, thirty dp each way, then held still and let go.
            for (way in 0 until 10) for (step in 0 until 10) { x += (if (way % 2 == 0) 3f else -3f) * d; idle(16); touch(MotionEvent.ACTION_MOVE) }
            repeat(12) { idle(16); touch(MotionEvent.ACTION_MOVE) }
            touch(MotionEvent.ACTION_UP)
            var played = false; var said = false; repeat(300) { idle(16); played = played || app.ultimate.orb.Buddy.act.busy; said = said || controller.get().thought.value?.kind == app.ultimate.orb.ThoughtKind.Play }
            assertEquals(emptyList<Throwable>(), broke); assertTrue("he says something nice", said); assertTrue("he does his trick", played); assertFalse("and finishes it", app.ultimate.orb.Buddy.act.busy)
        } finally { me.uncaughtExceptionHandler = was; controller.destroy() }
    }

    @Test fun heCatchesAMomentAndUndoLetsItGo() {
        ShadowSettings.setCanDrawOverlays(true); val controller = Robolectric.buildService(OrbService::class.java).create()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        idle(100); val orb = windows().single(); val keeps = app.ultimate.keeps.Keeps.get(context); val before = keeps.all.value.size
        val k = keeps.save("First snow")!!; idle(200)
        val light = windows().single { it !== orb }; assertTrue("touches must pass through", (light.layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        idle(1_600); assertFalse(light.isAttachedToWindow); assertEquals("kept:${k.at}", controller.get().thought.value?.key)
        controller.get().choose(controller.get().thought.value!!, controller.get().thought.value!!.choices.single { it.label == "Undo" }); idle(100); assertEquals(before, keeps.all.value.size)
        controller.destroy()
    }

    @Test fun heBringsWhatYouAskedForAndSendsItOnlyWhenYouSay() {
        ShadowSettings.setCanDrawOverlays(true); val controller = Robolectric.buildService(OrbService::class.java).create()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        idle(100); val u = android.net.Uri.parse("content://media/external/video/media/7")
        fun bring(m: app.ultimate.make.Made) { app.ultimate.make.Maker.bring(m); idle(400) }
        bring(app.ultimate.make.Made(1, "Your video fits Discord now", true, u, "video/mp4", "Discord"))
        val t = controller.get().thought.value!!; assertEquals("made:1", t.key); assertEquals(listOf("Send it", "Show me"), t.choices.map { it.label }); assertNull(shadowOf(context).nextStartedActivity)
        controller.get().choose(t, t.choices[0]); idle(100); val sent = shadowOf(context).nextStartedActivity; assertEquals(android.content.Intent.ACTION_CHOOSER, sent.action)
        @Suppress("DEPRECATION") val inner = sent.getParcelableExtra<android.content.Intent>(android.content.Intent.EXTRA_INTENT)!!; @Suppress("DEPRECATION") assertEquals(u, inner.getParcelableExtra(android.content.Intent.EXTRA_STREAM))
        idle(1_200)
        // Too big for where it had to go: it is shown, not offered for sending.
        bring(app.ultimate.make.Made(2, "Still too big", false, u, "video/mp4", "Discord")); assertEquals(listOf("Show me"), controller.get().thought.value!!.choices.map { it.label })
        controller.destroy()
    }

    @Test fun withoutPermissionItStopsQuietly() {
        ShadowSettings.setCanDrawOverlays(false)
        Robolectric.buildService(OrbService::class.java).create().destroy()
        assertTrue(windows().isEmpty())
    }

    /** From setting it to the alarm, the notification, the bubble and Done. */
    @Test fun aReminderGoesOffAndTheHelperSaysIt() {
        ShadowSettings.setCanDrawOverlays(true)
        val all = app.ultimate.orb.Reminders.get(context); all.all.value.forEach { all.remove(it.id) }
        val am = shadowOf(context.getSystemService(android.app.AlarmManager::class.java))
        val r = all.add("Call Mom", java.time.LocalDateTime.now().plusSeconds(1), app.ultimate.orb.Again.Daily)!!
        assertEquals(1, am.scheduledAlarms.size); assertEquals(r.at, am.scheduledAlarms[0].triggerAtTime)
        val c = Robolectric.buildService(OrbService::class.java).create(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); val before = windows().size
        val got = app.ultimate.orb.ReminderReceiver()
        got.onReceive(context, android.content.Intent(app.ultimate.orb.ReminderReceiver.RING + r.id).putExtra("id", r.id)); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
        val nm = shadowOf(context.getSystemService(android.app.NotificationManager::class.java)); assertEquals("Call Mom", nm.allNotifications.single().extras.getString("android.title"))
        assertEquals(before + 1, windows().size)
        // Tomorrow's is already set, and this one waits for an answer.
        assertTrue(all.find(r.id)!!.at > r.at); assertEquals(1, all.open().size)
        got.onReceive(context, android.content.Intent(app.ultimate.orb.ReminderReceiver.DONE + r.id).putExtra("id", r.id))
        assertTrue(all.open().isEmpty()); assertTrue(nm.allNotifications.isEmpty()); assertEquals(1, all.all.value.size)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(32)); assertEquals(before, windows().size)
        all.remove(r.id); assertTrue(am.scheduledAlarms.isEmpty()); c.destroy()
    }

    @Test fun laterMovesItAndUndoSetsItAgain() {
        val all = app.ultimate.orb.Reminders.get(context); all.all.value.forEach { all.remove(it.id) }
        val r = all.add("Trash", java.time.LocalDateTime.now().minusSeconds(1), app.ultimate.orb.Again.Once)!!; all.rang(r.id); assertEquals(1, all.open().size)
        all.later(r.id, 60); assertTrue(all.open().isEmpty()); assertTrue(all.find(r.id)!!.at > System.currentTimeMillis() + 3_500_000)
        val gone = all.remove(r.id)!!; all.restore(gone); assertEquals(1, shadowOf(context.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.size); all.remove(r.id)
    }

    /** Home asks for it again right after leaving the app. That was once taken for a crash. */
    @Test fun askingTwiceIsNotACrash() {
        ShadowSettings.setCanDrawOverlays(true)
        context.getSharedPreferences("orb", 0).edit().putBoolean("on", true).commit()
        val c = Robolectric.buildService(OrbService::class.java).create()
        OrbService.resume(context); assertTrue(OrbService.on(context)); c.destroy()
        context.getSharedPreferences("orb", 0).edit().clear().commit()
    }

    @Test fun pushedIntoTheSideItPeeksAndATapBringsItOut() {
        ShadowSettings.setCanDrawOverlays(true)
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val t = SystemClock.uptimeMillis()
        fun touch(a: Int, x: Float, at: Long) = orb.dispatchTouchEvent(MotionEvent.obtain(t, t + at, a, x, 10f, 0))
        touch(MotionEvent.ACTION_DOWN, 1000f, 0); touch(MotionEvent.ACTION_MOVE, 500f, 40); touch(MotionEvent.ACTION_MOVE, -2000f, 80); touch(MotionEvent.ACTION_MOVE, -2000f, 260); touch(MotionEvent.ACTION_UP, -2000f, 280)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        val prefs = context.getSharedPreferences("orb", 0); assertTrue(prefs.getBoolean("tucked", false)); assertTrue(prefs.getInt("tuckX", 0) < 0)
        touch(MotionEvent.ACTION_DOWN, 10f, 500); touch(MotionEvent.ACTION_UP, 10f, 540)
        assertFalse(prefs.getBoolean("tucked", true)); assertEquals(null, shadowOf(context).nextStartedActivity)
        c.destroy(); prefs.edit().clear().commit()
    }

    /** Thrown for real: it flies off, comes down, and settles inside the screen at the height it started from. */
    @Test fun thrownItFliesAndSettles() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().putInt("x", 100).putInt("y", 200).putString("place", "Free").commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val t = SystemClock.uptimeMillis()
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
        fun at() = (orb.layoutParams as WindowManager.LayoutParams).let { it.x to it.y }
        fun touch(a: Int, x: Float, ms: Long) = orb.dispatchTouchEvent(MotionEvent.obtain(t, t + ms, a, x, 10f, 0))
        touch(MotionEvent.ACTION_DOWN, 10f, 0); for (k in 1..5) touch(MotionEvent.ACTION_MOVE, 10f + 20f * k, 10L * k); touch(MotionEvent.ACTION_UP, 130f, 60)
        val seen = HashSet<Pair<Int, Int>>(); repeat(120) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32)); seen += at() }
        assertTrue("it moved through ${seen.size} places", seen.size > 15); assertTrue("it never fell: $seen", seen.any { it.second > 230 })
        repeat(200) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32)) }
        assertEquals(200, at().second); assertEquals(prefs.getInt("x", -1), at().first)
        c.destroy(); prefs.edit().clear().commit()
    }

    /** As hard as it goes: it sticks, a tap gets it off, and it comes down with something to say. Nothing is left over the screen. */
    @Test fun thrownReallyHardItSplatsAndATapGetsItOff() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().putInt("x", 100).putInt("y", 200).putString("place", "Free").putBoolean("aloud", false).commit(); app.ultimate.orb.Buddy.setGames(context, false)
        // Do Not Disturb, as when recording the screen: a bubble is fine, you are playing with it.
        shadowOf(context.getSystemService(android.app.NotificationManager::class.java)).setNotificationPolicyAccessGranted(true); context.getSystemService(android.app.NotificationManager::class.java).setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val t = SystemClock.uptimeMillis()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        idle(50)
        fun touch(v: View, a: Int, x: Float, ms: Long) = v.dispatchTouchEvent(MotionEvent.obtain(t, t + ms, a, x, 10f, 0))
        fun toss(ms: Long, step: Float = 80f) { touch(orb, MotionEvent.ACTION_DOWN, 10f, ms); for (k in 1..5) touch(orb, MotionEvent.ACTION_MOVE, 10f + step * k, ms + 10L * k); touch(orb, MotionEvent.ACTION_UP, 10f + step * 6, ms + 60) }
        toss(-20_000, 45f); repeat(20) { idle(32); assertEquals("a quick flick only bounces", 1f, orb.alpha, 0f) }; idle(12_000)
        toss(0); idle(32); assertEquals("its tail", View.VISIBLE, tail().visibility); assertEquals("the tail is under it", 0, org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(context.getSystemService(WindowManager::class.java)).views.indexOf(tail()))
        idle(400); assertEquals("flat against the wall", 0f, orb.alpha, 0f); val splat = windows().single { it.contentDescription?.contains("stuck") == true }; assertEquals(2, windows().size)
        idle(500); assertEquals("it says so", 3, windows().size)
        touch(splat, MotionEvent.ACTION_DOWN, 50f, 2_000); assertEquals("a finger on him is not a pull yet", 0f, orb.alpha, 0f); touch(splat, MotionEvent.ACTION_UP, 50f, 2_050); idle(200); assertEquals("a tap gets him off", 1f, orb.alpha, 0f)
        assertFalse(splat.isAttachedToWindow); assertEquals("a tap here only gets it off", null, shadowOf(context).nextStartedActivity)
        idle(4_500); assertTrue("back, and it talks", windows().size == 2); idle(4_000); assertEquals(listOf(orb), windows()); assertEquals("hidden again", View.GONE, tail().visibility)
        // Left alone it comes off by itself, and with talking off it is quiet about it.
        prefs.edit().putBoolean("banter", false).commit(); toss(20_000); idle(1_500); assertEquals(0f, orb.alpha, 0f); assertEquals(2, windows().size); idle(13_000); assertEquals(1f, orb.alpha, 0f); assertEquals(listOf(orb), windows())
        c.destroy(); assertTrue(windows().isEmpty()); prefs.edit().clear().commit()
    }

    /** Pulled away from the wall he stretches and holds on; pulled far enough he comes along with the finger. */
    @Test fun aSlowPullStretchesHimBeforeHeLetsGo() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().putInt("x", 100).putInt("y", 200).putString("place", "Free").putBoolean("aloud", false).putBoolean("banter", false).commit(); app.ultimate.orb.Buddy.setGames(context, false)
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val t = SystemClock.uptimeMillis(); val dp = context.resources.displayMetrics.density
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        fun touch(v: View, a: Int, x: Float, ms: Long) = v.dispatchTouchEvent(MotionEvent.obtain(t, t + ms, a, x, 10f, 0))
        idle(50); touch(orb, MotionEvent.ACTION_DOWN, 10f, 0); for (k in 1..5) touch(orb, MotionEvent.ACTION_MOVE, 10f + 80f * k, 10L * k); touch(orb, MotionEvent.ACTION_UP, 490f, 60); idle(432)
        val splat = windows().single { it.contentDescription?.contains("stuck") == true }
        // Let go of by Android halfway (a call comes in): he stays stuck, and still comes off by himself later.
        touch(splat, MotionEvent.ACTION_DOWN, 100f, 2_000); assertTrue("the finger is on him", splat.width > 100); touch(splat, MotionEvent.ACTION_MOVE, 100f - 15 * dp, 2_050); assertEquals("he holds on", 0f, orb.alpha, 0f); touch(splat, MotionEvent.ACTION_CANCEL, 100f - 15 * dp, 2_060); idle(200); assertTrue(splat.isAttachedToWindow)
        touch(splat, MotionEvent.ACTION_DOWN, 100f, 3_000); touch(splat, MotionEvent.ACTION_MOVE, 100f - 15 * dp, 3_050); assertEquals(0f, orb.alpha, 0f); touch(splat, MotionEvent.ACTION_MOVE, 100f - 45 * dp, 3_400); assertEquals("and lets go", 1f, orb.alpha, 0f)
        touch(splat, MotionEvent.ACTION_UP, 100f - 45 * dp, 4_000); idle(3_000); assertFalse(splat.isAttachedToWindow); assertEquals(listOf(orb), windows())
        c.destroy(); prefs.edit().clear().commit()
    }

    /** As hard as anyone can: out through the side, gone for a moment, and up through the bottom. The points are kept, and nothing stays over the screen. */
    @Test fun thrownHardestItGoesThroughTheEdgeAndComesInOnTheOtherSide() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().putInt("x", 100).putInt("y", 200).putString("place", "Free").putBoolean("aloud", false).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val t = SystemClock.uptimeMillis()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        fun at() = (orb.layoutParams as WindowManager.LayoutParams).y
        fun across() = (orb.layoutParams as WindowManager.LayoutParams).x
        fun touch(a: Int, x: Float, ms: Long) = orb.dispatchTouchEvent(MotionEvent.obtain(t, t + ms, a, x, 10f, 0))
        fun toss(at: Long, step: Float, wind: Boolean = false) { touch(MotionEvent.ACTION_DOWN, 10f, at); var ms = at; if (wind) for (k in 1..50) { ms += 40; touch(MotionEvent.ACTION_MOVE, if (k % 2 == 1) 80f else 10f, ms) }
            for (k in 1..5) touch(MotionEvent.ACTION_MOVE, 10f + step * k, ms + 10L * k); touch(MotionEvent.ACTION_UP, 10f + step * 6, ms + 60) }
        idle(50); toss(0, 95f); idle(600); assertNotNull("however hard, without winding him up he only splats", windows().singleOrNull { it.contentDescription?.contains("stuck") == true }); assertEquals(903, prefs.getInt("best", 0)); assertEquals(0, prefs.getInt("through", 0)); idle(14_000)
        toss(30_000, 60f, wind = true); idle(500); assertEquals("gone", 0f, orb.alpha, 0f); assertEquals("and no splat", 1, windows().size); assertEquals("the best stays", 903, prefs.getInt("best", 0)); assertEquals(1, prefs.getInt("through", 0))
        repeat(190) { if (orb.alpha == 0f) idle(16) }; assertEquals("back", 1f, orb.alpha, 0f); val from = across(); idle(200); assertTrue("thrown out on the right, in from the left, still going right: $from ${across()}", from < 60 && across() > from + 40)
        idle(12_000); assertEquals(listOf(orb), windows()); assertEquals(View.GONE, tail().visibility); assertEquals(200, at()); assertEquals(0f, orb.rotation, 0f)
        // Stopped while it is out there: nothing is left behind.
        toss(60_000, 60f, wind = true); idle(700); c.destroy(); assertTrue(windows().isEmpty()); prefs.edit().clear().commit()
    }

    /** Through the edge onto another phone: a hole stays here, a tap on it brings him back, and he can be sent over from there. */
    @Test fun throughTheEdgeHeComesOutOnTheOtherPhone() {
        ShadowSettings.setCanDrawOverlays(true)
        val asked = ArrayList<Map<String, String>>(); var no: String? = null
        app.ultimate.mesh.DeviceFling.provider = object : app.ultimate.mesh.DeviceFling.Provider {
            override fun targets() = listOf(app.ultimate.mesh.DeviceFling.Target("web:1", "A browser", "other", true), app.ultimate.mesh.DeviceFling.Target("f", "SM-F741U", "fold", true))
            override suspend fun app(targetId: String, pkg: String, label: String) = null
            override suspend fun text(targetId: String, text: String) = null
            override suspend fun file(targetId: String, name: String, mime: String, bytes: ByteArray, progress: (Float) -> Unit) = null
            override suspend fun buddy(targetId: String, args: Map<String, String>): String? { assertEquals("f", targetId); asked += args; no?.let { error(it) }; return null }
        }
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().clear().putBoolean("on", true).putInt("x", 100).putInt("y", 200).putString("place", "Free").putBoolean("aloud", false).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val t = SystemClock.uptimeMillis()
        try {
            fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
            fun at() = (orb.layoutParams as WindowManager.LayoutParams).x
            fun touch(a: Int, x: Float, ms: Long) = MotionEvent.obtain(t + ms, t + ms, a, x, 10f, 0).let { orb.dispatchTouchEvent(it) }
            fun toss(at: Long) { touch(MotionEvent.ACTION_DOWN, 10f, at); var ms = at; for (k in 1..50) { ms += 40; touch(MotionEvent.ACTION_MOVE, if (k % 2 == 1) 80f else 10f, ms) }
                for (k in 1..5) touch(MotionEvent.ACTION_MOVE, 10f + 60f * k, ms + 10L * k); touch(MotionEvent.ACTION_UP, 370f, ms + 60) }
            idle(50); toss(0); idle(2_000)
            assertEquals("come", asked.single()["do"]); assertEquals("in through the other side", "Left", asked.single()["wall"]); assertEquals("only onto a screen that is on", "1", asked.single()["awake"])
            assertEquals("Galaxy Z Flip6", app.ultimate.orb.Travel.away.value?.name); assertEquals("half a hole at the edge", 320 - 30, at()); assertEquals(1f, orb.alpha, 0f); idle(7_000); assertEquals("only the hole", listOf(orb), windows())
            // Closed and started again he is still over there.
            app.ultimate.orb.Travel.away.value = null; app.ultimate.orb.Travel.load(context); assertNotNull(app.ultimate.orb.Travel.away.value)
            touch(MotionEvent.ACTION_DOWN, 10f, 40_000); touch(MotionEvent.ACTION_UP, 10f, 40_050); idle(1_000); assertEquals("call", asked.last()["do"]); assertNull(app.ultimate.orb.Travel.away.value)
            idle(14_000); assertEquals(listOf(orb), windows()); assertTrue(at() in 0..260)
            // The other phone doesn't want him: he comes back in on the other side, as before.
            no = "its screen is off"; toss(60_000); idle(500); assertEquals(0f, orb.alpha, 0f); repeat(220) { if (orb.alpha == 0f) idle(16) }; assertEquals("back within four seconds", 1f, orb.alpha, 0f); assertNull(app.ultimate.orb.Travel.away.value); idle(14_000)
            // He is sent here, and called back there.
            no = null; assertEquals("1", app.ultimate.orb.Travel.receive(context, "f", "SM-F741U", mapOf("do" to "come", "wall" to "Left", "y" to "0.5"))["ok"]); idle(400); assertTrue(at() < 260); idle(6_000); assertEquals("he says where he came from", 2, windows().size)
            app.ultimate.orb.Travel.receive(context, "f", "SM-F741U", mapOf("do" to "call")); idle(3_000); assertEquals("f", app.ultimate.orb.Travel.away.value?.id)
        } finally { app.ultimate.mesh.DeviceFling.provider = null; c.destroy(); app.ultimate.orb.Travel.gone(context, null); prefs.edit().clear().commit() }
        assertTrue(windows().isEmpty())
    }

    /** Three throws in a row: do you want to play? Once, and he is out of the way while a game is on. */
    @Test fun threeThrowsInARowAndItAsksToPlay() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().putInt("x", 100).putInt("y", 200).putString("place", "Free").putBoolean("aloud", false).putBoolean("banter", false).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val t = SystemClock.uptimeMillis()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        fun touch(a: Int, x: Float, ms: Long) = orb.dispatchTouchEvent(MotionEvent.obtain(t, t + ms, a, x, 10f, 0))
        fun toss(ms: Long) { touch(MotionEvent.ACTION_DOWN, 10f, ms); for (k in 1..5) touch(MotionEvent.ACTION_MOVE, 10f + 18f * k, ms + 10L * k); touch(MotionEvent.ACTION_UP, 10f + 18f * 6, ms + 60) }
        idle(50); toss(0); idle(5_000); toss(20_000); idle(5_000); assertEquals("not after two", 1, windows().size)
        toss(40_000); idle(5_000); assertEquals("it asks", 2, windows().size); idle(12_000); assertEquals("and lets it go", 1, windows().size)
        app.ultimate.orb.Buddy.playing.value = true; idle(50); assertEquals(View.GONE, orb.visibility); app.ultimate.orb.Buddy.playing.value = false; idle(50); assertEquals(View.VISIBLE, orb.visibility)
        c.destroy(); prefs.edit().clear().commit()
    }

    @Test fun itHangsWhenTheScreenTurnsAndFliesWhenThePhoneIsJerked() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().clear().putBoolean("aloud", false).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val s = c.get(); val orb = windows().single()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        fun at() = (orb.layoutParams as WindowManager.LayoutParams).let { it.x to it.y }
        idle(50); assertTrue(s.hangs(1, 320, 470)); idle(300); assertEquals("still the way it was", -90f, orb.rotation, 12f); val hung = at(); idle(300); assertEquals("in the same place", hung, at())
        idle(5_000); assertEquals("upright again", 0f, orb.rotation, 0f); assertEquals("it says whoa", 2, windows().size); idle(4_000); assertEquals(1, windows().size)
        var n = 1L; fun jerk(a: Float) { repeat(5) { s.sense(a, 0f, 0f, 0f, 9.8f, 0f, n++ * 20_000_000L); idle(16) }; repeat(5) { s.sense(-a, 0f, 0f, 0f, 9.8f, 0f, n++ * 20_000_000L); idle(16) }; repeat(4) { s.sense(0f, 0f, 0f, 0f, 9.8f, 0f, n++ * 20_000_000L) } }
        jerk(6f); idle(200); assertEquals("a small move is nothing", 0f, orb.rotation, 0f)
        jerk(40f); idle(600); assertNotNull("splat", windows().singleOrNull { it.contentDescription?.contains("stuck") == true })
        idle(600); jerk(40f); idle(300); assertNull("shaken off", windows().singleOrNull { it.contentDescription?.contains("stuck") == true })
        idle(9_000); assertEquals(0f, orb.rotation, 0f)
        prefs.edit().putBoolean("senses", false).commit(); val rest = at(); jerk(40f); idle(300); assertEquals("switched off", rest, at()); assertFalse(s.hangs(1, 320, 470))
        c.destroy(); assertTrue(windows().isEmpty()); prefs.edit().clear().commit()
    }

    @Test fun itHasAWordWhenThePhoneIsPluggedInUnlessYouDontWantThat() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().clear().putBoolean("aloud", false).putBoolean("on", true).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val before = windows().size
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        idle(200); app.ultimate.glow.GlowShow.plugged.value = true; app.ultimate.glow.GlowShow.felt.tryEmit(app.ultimate.glow.Moment.Plug())
        idle(1_000); assertEquals("after the light", before, windows().size); idle(2_000); assertEquals(before + 1, windows().size); idle(6_000); assertEquals(before, windows().size)
        // Pulled out again before it got to say it.
        app.ultimate.glow.GlowShow.felt.tryEmit(app.ultimate.glow.Moment.Plug()); idle(500); app.ultimate.glow.GlowShow.plugged.value = false; idle(3_000); assertEquals(before, windows().size)
        prefs.edit().putBoolean("vibes", false).commit(); app.ultimate.glow.GlowShow.felt.tryEmit(app.ultimate.glow.Moment.Low(20)); idle(3_000); assertEquals(before, windows().size)
        c.destroy(); prefs.edit().clear().commit()
    }

    /** Thrown down past the ✕ it flies on. Only held still there is it put away, and then there are two ways back. */
    @Test fun onlyHeldOverTheXIsItPutAwayAndItCanComeBack() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().clear().putBoolean("aloud", false).putBoolean("banter", false).putBoolean("on", true).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single(); val s = c.get()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        fun touch(what: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); val e = android.view.MotionEvent.obtain(t, t, what, x, y, 0); orb.dispatchTouchEvent(e); e.recycle() }
        val dm = context.resources.displayMetrics; val w = dm.widthPixels; val h = dm.heightPixels; val x = w / 2f; val y = h - 90 * dm.density
        idle(100)
        // Straight down over it, and let go right on it while moving.
        touch(0, x, 100f); for (k in 1..5) { idle(16); touch(2, x, 100f + (y - 100f) * k / 5f) }; touch(1, x, y); idle(200)
        assertTrue("a throw keeps it", OrbService.on(context)); assertEquals(View.VISIBLE, orb.visibility); idle(9_000)
        fun hold() { val from = 100f; touch(0, x, from); for (k in 1..12) { idle(48); touch(2, x, from + (y - from) * k / 12f) }; idle(700); touch(1, x, y); idle(300) }
        hold(); assertFalse("held there, it goes", OrbService.on(context)); assertEquals(View.GONE, orb.visibility); assertFalse(shadowOf(s).isStoppedBySelf)
        // Asked for again while the goodbye is up.
        prefs.edit().putBoolean("on", true).commit(); s.onStartCommand(android.content.Intent(), 0, 2); idle(300)
        assertEquals(View.VISIBLE, orb.visibility); assertEquals(listOf(orb), windows()); idle(9_000); assertFalse("and it stays", shadowOf(s).isStoppedBySelf)
        hold(); idle(8_500); assertTrue("left alone, it is off", shadowOf(s).isStoppedBySelf); c.destroy(); assertTrue(windows().isEmpty())
        // Off for an hour: home brings it back once the hour is up, not before.
        prefs.edit().putBoolean("on", false).putLong("backAt", System.currentTimeMillis() + 60_000).commit(); OrbService.resume(context); assertFalse(OrbService.on(context))
        prefs.edit().putLong("backAt", System.currentTimeMillis() - 1).commit(); OrbService.resume(context); assertTrue(OrbService.on(context))
        prefs.edit().clear().commit()
    }

    @Test fun waveAtItAndItWavesBack() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().clear().putBoolean("aloud", false).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val s = c.get(); val before = windows().size
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        var t = 1_000_000_000L; idle(100)
        // Three hertz, four centimetres.
        fun wave(ms: Int) = repeat(ms / 16) { t += 16_000_000L; s.sense(6f * kotlin.math.sin(2 * Math.PI * 3 * t / 1e9).toFloat(), 0.5f, 0f, 0f, 9.8f, 0f, t); idle(16) }
        wave(2_000); idle(400); assertEquals("it says hi", before + 1, windows().size); idle(6_000); assertEquals(before, windows().size)
        c.destroy(); prefs.edit().clear().commit()
    }

    @Test fun touchedOnItsWayBackItStillGetsThere() {
        ShadowSettings.setCanDrawOverlays(true)
        val prefs = context.getSharedPreferences("orb", 0); prefs.edit().clear().putBoolean("aloud", false).putBoolean("banter", false).commit()
        val c = Robolectric.buildService(OrbService::class.java).create(); val orb = windows().single()
        fun idle(ms: Long) = repeat((ms / 16).toInt()) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)) }
        fun x() = (orb.layoutParams as WindowManager.LayoutParams).x
        fun touch(what: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); val e = android.view.MotionEvent.obtain(t, t, what, x, y, 0); orb.dispatchTouchEvent(e); e.recycle() }
        idle(100); val home = x()
        // Put down in the middle, then touched while it slides back: pressed and taken away, tapped, and held.
        fun away() { touch(0, home + 20f, 200f); repeat(6) { idle(48); touch(2, home + 20f - it * 20f, 200f) }; idle(400); touch(1, home - 80f, 200f); idle(110); assertTrue("on its way at ${x()}, home $home", x() in 1 until home) }
        away(); touch(0, x() + 20f, 200f); touch(3, x() + 20f, 200f); idle(3_000); assertEquals("let go of", home, x())
        away(); touch(0, x() + 20f, 200f); idle(48); touch(1, x() + 20f, 200f); idle(5_000); assertEquals("tapped", home, x())
        away(); touch(0, x() + 20f, 200f); idle(600); touch(1, x() + 20f, 200f); idle(5_000)
        c.get().onStartCommand(android.content.Intent(OrbService.CLOSE), 0, 1); idle(3_000); assertEquals("held", home, x())
        c.destroy(); prefs.edit().clear().commit()
    }

    @Test fun theNumberCountsDownWhenOneIsClearedAndOpensItsCard() {
        ShadowSettings.setCanDrawOverlays(true)
        val live = app.ultimate.inbox.LiveNotifications; val soon = System.currentTimeMillis() + 60_000
        val c = Robolectric.buildService(OrbService::class.java).create(); org.junit.Assume.assumeTrue(BuildConfig.HAS_INBOX)
        fun idle() = shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(64))
        for (k in listOf("a", "b")) live.wait(k, app.ultimate.inbox.Waiting(k, "p.$k", k, "Hello", "there", soon))
        app.ultimate.orb.Buddy.news.value = app.ultimate.inbox.News.fresh(live.waiting.value.values, app.ultimate.orb.Buddy.seen(context)); assertEquals(2, app.ultimate.orb.Buddy.news.value)
        live.remove("a"); assertEquals(1, live.waiting.value.size)
        val before = windows().size; c.get().onStartCommand(android.content.Intent(OrbService.NEWS), 0, 1); idle()
        assertEquals(before + 1, windows().size); assertEquals(0, app.ultimate.orb.Buddy.news.value)
        c.destroy(); live.waiting.value = emptyMap(); context.getSharedPreferences("orb", 0).edit().clear().commit()
    }

    @Test fun aStartThatNeverFinishedLeavesTheOrbOff() {
        context.getSharedPreferences("orb", 0).edit().putBoolean("on", true).putBoolean("starting", true).commit()
        ShadowSettings.setCanDrawOverlays(true)
        OrbService.resume(context)
        assertFalse(OrbService.on(context))
        assertTrue(OrbService.crashed(context))
        assertFalse(OrbService.crashed(context))
    }
}
