package app.ultimate.shots

import android.app.NotificationManager
import android.content.Intent
import android.os.Environment
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.ToolLaunch
import app.ultimate.core.UltimateTheme
import app.ultimate.files.FileKind
import app.ultimate.footprint.Access
import app.ultimate.footprint.AppAccess
import app.ultimate.footprint.Evt
import app.ultimate.footprint.FootprintReaders
import app.ultimate.footprint.FootprintScreen
import app.ultimate.footprint.Loaded
import app.ultimate.footprint.NetUse
import app.ultimate.footprint.UsageAccumulator
import app.ultimate.footprint.UsageEvt
import app.ultimate.footprint.UsageSummary
import app.ultimate.home.AboutContent
import app.ultimate.home.HomeScreen
import app.ultimate.rules.RuleParser
import app.ultimate.sshclient.Host
import app.ultimate.sshclient.HostKind
import app.ultimate.sshclient.HostsTool
import app.ultimate.storage.AppSize
import app.ultimate.storage.BigFile
import app.ultimate.storage.Folder
import app.ultimate.storage.FolderMap
import app.ultimate.storage.StorageReport
import app.ultimate.storage.StorageTool
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowStatFs
import java.io.File
import app.ultimate.inbox.BehindMath
import app.ultimate.inbox.BehindRows
import app.ultimate.inbox.Fate
import app.ultimate.inbox.InboxInsights
import app.ultimate.inbox.NotificationLog
import app.ultimate.footprint.MediaLog
import app.ultimate.footprint.Played
import app.ultimate.footprint.MediaHistoryContent
import app.ultimate.focus.Check
import app.ultimate.focus.FocusScreen
import app.ultimate.focus.FocusStore
import app.ultimate.focus.Verdict
import app.ultimate.timeline.TimelineScreen
import app.ultimate.Month

/**
 * Renders the app's real screens to PNG files for the README: the actual Compose code, drawn on a simulated phone with sample
 * data. They are renderings, not photos from a device. Runs only when asked: `gradle -Pscreenshots :app:testUltimateplusDebugUnitTest --tests '*ScreenshotTest'`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w411dp-h891dp-notnight-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()

    @Before fun phone() {
        assumeTrue(dir != null)
        // A 256 GB phone with 98 GB free, 78% charged, with Do Not Disturb and overlay access allowed.
        ShadowStatFs.registerStats(Environment.getDataDirectory(), 62_500_000, 23_900_000, 23_900_000)
        ShadowStatFs.registerStats(Environment.getExternalStorageDirectory(), 62_500_000, 23_900_000, 23_900_000)
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra("level", 78).putExtra("scale", 100).putExtra("plugged", 0).putExtra("status", 3))
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationPolicyAccessGranted(true)
    }

    @After fun restoreSecurityProviders() {
        java.security.Security.getProviders().filter { it.name.contains("Conscrypt", ignoreCase = true) }.forEach { java.security.Security.removeProvider(it.name) }
    }

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } } }
        compose.waitForIdle()
    }

    /** Saves the whole screen, or only the part of it holding the node tagged [tag] (cropped from its measured bounds). */
    private fun save(name: String, tag: String? = null) {
        val out = dir!!.apply { mkdirs() }.resolve("$name.png")
        val scale = 0.5
        compose.onRoot().captureRoboImage(out.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = scale)))
        if (tag != null) {
            val box = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val whole = android.graphics.BitmapFactory.decodeFile(out.path)
            val crop = android.graphics.Bitmap.createBitmap(whole, (box.left * scale).toInt(), (box.top * scale).toInt(), (box.width * scale).toInt().coerceAtMost(whole.width), (box.height * scale).toInt())
            out.outputStream().use { crop.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        println("SHOT>>> $name ${out.length()} bytes")
    }

    @Test fun home() {
        listOf("studio", "squeeze", "terminal", "storage", "studio", "rules", "storage", "terminal", "studio").forEach { app.insights.entered(it); app.insights.left() }
        show { HomeScreen(app, PaddingValues(0.dp)) }
        save("home")
    }

    @Test fun storage() {
        val tool = app.tools.filterIsInstance<StorageTool>().single()
        tool.last = sampleStorage()
        show { tool.ScreenWithAccess {} }
        save("storage")
    }

    @Test fun rules() {
        listOf(
            "Every night at 10pm, silence the phone and turn on do not disturb",
            "When I connect my headphones, set the volume to 40 and put it back when I disconnect",
            "When the battery drops below 15%, show a notification saying \"Battery at %battery% - time to charge\"",
        ).forEach { (RuleParser.parse(it) as RuleParser.Result.Ok).let { ok -> app.rules.add(ok.rule) } }
        val tool = app.tools.first { it.id == "rules" }
        show { tool.Screen({}, ToolLaunch()) }
        compose.onNode(hasSetTextAction()).performTextInput("when I plug in the charger, set the volume to 30% and turn on do not disturb")
        compose.onNodeWithContentDescription("Make a rule").performClick()
        compose.waitForIdle()
        save("rules")
    }

    @Test fun hosts() {
        val tool = app.tools.filterIsInstance<HostsTool>().single()
        val now = System.currentTimeMillis(); val h = 3_600_000L
        listOf(
            Host("1", "acme-api-prod", "api.acme.example", user = "deploy", group = "Work", tags = listOf("api", "ubuntu"), kind = HostKind.Linux, lastConnected = now - 2 * h),
            Host("2", "acme-db-prod", "db.acme.example", user = "deploy", group = "Work", tags = listOf("postgres"), kind = HostKind.Linux, lastConnected = now - 26 * h),
            Host("3", "build-box", "10.0.4.20", user = "ci", group = "Work", kind = HostKind.Linux, lastConnected = now - 70 * h),
            Host("4", "naspi", "192.168.2.178", user = "pi", group = "Home", tags = listOf("nas"), kind = HostKind.Pi, lastConnected = now - 5 * h),
            Host("5", "openwrt", "192.168.1.1", user = "root", group = "Home", kind = HostKind.Router, lastConnected = now - 200 * h),
            Host("6", "studio-mac", "studio.local", user = "sam", kind = HostKind.Mac),
        ).forEach { tool.vault.saveHost(it) }
        show { tool.Screen({}, ToolLaunch()) }
        save("hosts")
    }

    /** A folder that holds only files, like Movies/Sora: the map shows each file instead of one block. */
    @Test fun storageFolder() {
        val sora = Folder("Sora", "/sdcard/Movies/Sora")
        fun f(name: String, mb: Long, kind: FileKind) = BigFile(sora.path + "/" + name, name, mb * 1_000_000, System.currentTimeMillis(), kind).also { sora.addFile(it); sora.own += it.bytes; sora.ownFiles++; sora.bytes += it.bytes; sora.files++ }
        f("sora-city-walk.mp4", 612, FileKind.Video); f("sora-ocean-4k.mp4", 431, FileKind.Video); f("sora-forest.mp4", 287, FileKind.Video)
        f("sora-desert-loop.mp4", 150, FileKind.Video); f("storyboard.pdf", 64, FileKind.Document); f("sora-cat.mp4", 52, FileKind.Video); f("notes.txt", 1, FileKind.Document)
        sora.children["Drafts"] = Folder("Drafts", sora.path + "/Drafts").also { it.bytes = 74_000_000; it.files = 9; sora.bytes += it.bytes }
        show { androidx.compose.foundation.layout.Column(Modifier.wrapContentSize(androidx.compose.ui.Alignment.TopStart).testTag("frame").background(MaterialTheme.colorScheme.background).padding(16.dp)) { androidx.compose.material3.Text("All  ›  Movies  ›  Sora", color = MaterialTheme.colorScheme.primary); FolderMap(sora, { _, _ -> }, { }) } }
        compose.mainClock.advanceTimeBy(1200)
        save("storage-folder", "frame")
    }

    /** A believable week, fed through the same engine the real screen uses: work days, an evening habit, a few late nights. */
    private fun sampleWeek(): UsageSummary {
        val zone = java.util.TimeZone.getTimeZone("UTC"); val h = 3_600_000L; val min = 60_000L; val day = 24 * h
        val now = 20_000L * day + 12 * h
        val acc = UsageAccumulator(now, zone)
        val events = ArrayList<UsageEvt>()
        fun use(ago: Int, hour: Int, minute: Int, mins: Int, pkg: String) {
            val t = now - ago * day - 12 * h + hour * h + minute * min
            events += UsageEvt(t, Evt.Resumed, pkg); events += UsageEvt(t + mins * min, Evt.Paused, pkg)
        }
        fun session(ago: Int, hour: Int, minute: Int, mins: Int) {
            val t = now - ago * day - 12 * h + hour * h + minute * min
            events += UsageEvt(t, Evt.ScreenOn); events += UsageEvt(t, Evt.Unlocked)
            events += UsageEvt(t + mins * min, Evt.ScreenOff)
        }
        for (ago in 0..6) {
            session(ago, 7, 10, 25); use(ago, 7, 10, 12, "com.whatsapp"); use(ago, 7, 24, 10, "com.instagram.android")
            session(ago, 8, 15, 20); use(ago, 8, 15, 20, "com.google.android.apps.maps")
            repeat(5) { k -> session(ago, 9 + k, 5 + k * 7, 8); use(ago, 9 + k, 5 + k * 7, 8, if (k % 2 == 0) "com.whatsapp" else "com.google.android.gm") }
            session(ago, 12, 30, 35); use(ago, 12, 30, 20, "com.instagram.android"); use(ago, 12, 50, 15, "com.zhiliaoapp.musically")
            session(ago, 19, 0, 60); use(ago, 19, 0, 25, "com.google.android.youtube"); use(ago, 19, 25, 35, "com.whatsapp")
            session(ago, 21, 0, 90); use(ago, 21, 0, 50, "com.google.android.youtube"); use(ago, 21, 50, 40, "com.instagram.android")
            session(ago, 22, 40, 50); use(ago, 22, 40, 50, "com.zhiliaoapp.musically")
            if (ago % 2 == 0) { session(ago, 0, 40, 40); use(ago, 0, 40, 40, "com.zhiliaoapp.musically") }
            session(ago, 23, 45, 10)
        }
        events.sortedBy { it.at }.forEach(acc::add)
        return acc.finish()
    }

    @Test fun footprint() {
        val access = listOf(
            AppAccess("com.instagram.android", "Instagram", false, setOf(Access.Location, Access.Camera, Access.Microphone, Access.Contacts, Access.Photos, Access.Internet)),
            AppAccess("com.whatsapp", "WhatsApp", false, setOf(Access.Contacts, Access.Microphone, Access.Camera, Access.Photos, Access.Calls, Access.Internet)),
            AppAccess("com.google.android.apps.maps", "Maps", true, setOf(Access.BackgroundLocation, Access.Internet)),
            AppAccess("com.zhiliaoapp.musically", "TikTok", false, setOf(Access.Location, Access.Camera, Access.Microphone, Access.Contacts, Access.Photos, Access.AppList, Access.Internet)),
            AppAccess("com.google.android.youtube", "YouTube", true, setOf(Access.Microphone, Access.Internet)),
        )
        val gb = 1_000_000_000L
        val net = listOf(NetUse("com.google.android.youtube", 6 * gb, gb / 20), NetUse("com.zhiliaoapp.musically", 4 * gb, gb / 10), NetUse("com.instagram.android", 2 * gb, gb / 5), NetUse("com.whatsapp", gb / 2, gb / 3))
        val facts = FootprintReaders.facts(app)
        val loaded = Loaded(sampleWeek(), access, net, facts)
        show { FootprintScreen(app, {}, loaded) }
        compose.mainClock.advanceTimeBy(1500)
        save("footprint")
    }

    @Test fun inboxInsights() {
        // Two weeks of a made-up phone: chats you open fast, a shop that won't stop, a game that nags, a few codes.
        val log = app.notificationLog
        val rnd = java.util.Random(7)
        val now = System.currentTimeMillis()
        var k = 0
        fun ping(pkg: String, label: String, ago: Double, title: String, text: String, who: String? = null, cat: String? = null, fate: Fate, openMs: Long = 60_000) {
            val at = now - (ago * 86_400_000L).toLong(); val key = "k${k++}"
            log.add(pkg, label, at, title, text, null, key, cat, who)
            if (fate != Fate.Waiting) log.markFate(key, fate, at + openMs)
        }
        val T = Fate.Tapped; val S = Fate.Swiped; val W = Fate.Waiting
        for (d in 0 until 14) {
            repeat(6) { ping("com.whatsapp", "WhatsApp", d + (8 + rnd.nextInt(14)) / 24.0, "Mom", "Did you eat?", "Mom", "msg", T, 30_000L + rnd.nextInt(60_000)) }
            repeat(4) { ping("com.whatsapp", "WhatsApp", d + (10 + rnd.nextInt(12)) / 24.0, "Climbing crew", "Sam: who's in for Saturday?", "Climbing crew", "msg", if (rnd.nextInt(3) == 0) S else T, 600_000L + rnd.nextInt(1_200_000)) }
            repeat(5) { ping("com.shopping.app", "ShopMart", d + (9 + rnd.nextInt(12)) / 24.0, "Flash sale ends tonight", "Up to 60% off, don't miss out", cat = null, fate = if (rnd.nextInt(20) == 0) T else S) }
            repeat(3) { ping("com.game.puzzle", "Puzzle Quest", d + (12 + rnd.nextInt(10)) / 24.0, "Your lives are full!", "Come back and play", fate = S) }
            repeat(3) { ping("com.slack", "Slack", d + (9 + rnd.nextInt(9)) / 24.0, "#ops", "Deploy finished", "#ops", "msg", if (rnd.nextBoolean()) T else W, 900_000) }
            if (d % 3 == 0) ping("com.slack", "Slack", d + 2.5 / 24.0, "#alerts", "CPU above 90% on api-2", "#alerts", "msg", W)
            if (d % 4 == 0) ping("com.google.android.gms", "Google", d + 0.5, "Google", "G-482913 is your verification code", fate = T, openMs = 8_000)
        }
        repeat(14) { ping("com.whatsapp", "WhatsApp", 2 + it * 0.0004, "Climbing crew", "msg $it", "Climbing crew", "msg", S) }
        show { InboxInsights(log, 0, {}) }
        compose.mainClock.advanceTimeBy(1500)
        save("inbox-insights")
    }

    @Test fun whoIsBehindTheNumber() {
        // Two weeks of a made-up busy chat app: a loud group, a friend, a notice that repeats, and one-offs.
        val log = NotificationLog(app); val now = System.currentTimeMillis(); var k = 0
        fun ping(hoursAgo: Double, title: String, text: String, who: String?) = log.add("com.example.chat", "Chatterbox", now - (hoursAgo * 3_600_000L).toLong(), title, text, null, "b${k++}", if (who != null) "msg" else null, who)
        repeat(312) { ping(1 + it * 1.0, "Climbing crew", (if (it % 3 == 0) "Ana: " else "Sam: ") + "Beta for wall ${it}", "Climbing crew") }
        repeat(120) { ping(2 + it * 2.5, "Mom", "Dinner on day $it?", "Mom") }; repeat(60) { ping(3 + it * 5.0, "${it + 2} people reacted to your post", "See who", null) }; repeat(9) { ping(5.0 + it, "Welcome tip " + "abcdefghi"[it], "Try this", null) }
        val b = BehindMath.of(log.of("com.example.chat", 0L))
        show { androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) { BehindRows(b, now) {} } }
        compose.mainClock.advanceTimeBy(1200); compose.onNodeWithText("Climbing crew").performClick(); compose.waitForIdle(); compose.mainClock.advanceTimeBy(1200)
        compose.onNodeWithText("Writing most: Sam (208), Ana (104)").assertExists(); save("inbox-behind")
    }

    @Test fun watchHistory() {
        // Two weeks of made-up viewing and listening.
        val log = MediaLog(app)
        val now = System.currentTimeMillis(); val min = 60_000L; val day = 86_400_000L
        val yt = "com.google.android.youtube"; val sp = "com.spotify.music"; val nf = "com.netflix.mediaclient"
        for (d in 0 until 14) {
            log.add(Played(yt, "How to climb your first V4", "Movement for Climbers", now - d * day - 3 * 3_600_000L, (12 + d % 5) * min))
            log.add(Played(sp, "Midnight City", "M83", now - d * day - 9 * 3_600_000L, (20 + d % 7) * min))
            if (d % 2 == 0) log.add(Played(nf, "Arcane", "", now - d * day - 2 * 3_600_000L, 42 * min))
            if (d % 3 == 0) log.add(Played(yt, "Lo-fi beats to study to", "Lofi Girl", now - d * day - 6 * 3_600_000L, 55 * min))
        }
        show { MediaHistoryContent {} }
        compose.mainClock.advanceTimeBy(1500)
        save("watch-history")
    }

    @Test fun focus() {
        // Twelve minutes into a 30 minute session: mostly on task, one drift into Instagram that got a nudge.
        java.io.File(app.filesDir, "focus.json").delete()
        val store = FocusStore(app)
        val now = System.currentTimeMillis(); val start = now - 12 * 60_000L
        store.start("Write the intro to my essay", 30, setOf("com.google.android.apps.docs"), now = start)
        for (i in 1..24) {
            val at = start + i * 30_000L
            val drift = i in 9..12
            store.addCheck(Check(at, if (drift) "com.instagram.android" else "com.google.android.apps.docs", if (drift) Verdict.Drift else if (i == 5) Verdict.Unsure else Verdict.OnTask, if (drift) 0.9f else 0f))
            if (i == 10) store.addNudge(at)
        }
        show { FocusScreen(store) {} }
        compose.mainClock.advanceTimeBy(1200)
        save("focus")
        store.end()
    }

    @Test fun timeline() {
        val moments = Month.build().map { it.copy(at = it.at - Month.now + System.currentTimeMillis(), end = it.end - Month.now + System.currentTimeMillis()) }
        show { TimelineScreen(app, "", {}, preset = moments) }
        compose.mainClock.advanceTimeBy(1200)
        save("timeline")
    }

    @Test fun about() {
        // The simulator has no install date; say it was installed ten days ago and updated yesterday.
        org.robolectric.Shadows.shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).apply {
            firstInstallTime = System.currentTimeMillis() - 10 * 86_400_000L; lastUpdateTime = System.currentTimeMillis() - 86_400_000L
        }
        show { AboutContent(app) {} }
        save("about")
    }

    private fun sampleStorage(): StorageReport {
        val gb = 1_000_000_000L
        val root = Folder("Internal storage", "/sdcard")
        fun add(parent: Folder, name: String, size: Double, files: Int): Folder = Folder(name, parent.path + "/" + name).also { it.bytes = (size * gb).toLong(); it.files = files; parent.children[name] = it }
        val dcim = add(root, "DCIM", 41.0, 9800).also { add(it, "Camera", 38.6, 8100); add(it, "Screenshots", 1.9, 1700) }
        add(root, "WhatsApp", 17.4, 21000); add(root, "Movies", 11.2, 140); add(root, "Download", 9.6, 410)
        add(root, "Music", 6.3, 1900); add(root, "Pictures", 4.8, 3600); add(root, "Documents", 2.2, 780); add(root, "Android", 1.5, 90)
        root.bytes = root.children.values.sumOf { it.bytes }; root.files = root.children.values.sumOf { it.files }
        check(dcim.bytes > 0)
        fun big(name: String, size: Double, kind: FileKind, months: Int) = BigFile("/sdcard/$name", name, (size * gb).toLong(), System.currentTimeMillis() - months * 2_592_000_000L, kind)
        val biggest = listOf(
            big("Movies/trip-2024-4k.mp4", 3.9, FileKind.Video, 14), big("DCIM/Camera/20250811_190455.mp4", 2.7, FileKind.Video, 3), big("Download/ubuntu-24.04.iso", 2.6, FileKind.Other, 11),
            big("WhatsApp/Media/VID-20250302-WA0011.mp4", 1.4, FileKind.Video, 8), big("Download/backup-phone.zip", 1.2, FileKind.Archive, 9), big("DCIM/Camera/20250614_121233.mp4", 1.1, FileKind.Video, 4),
        )
        return StorageReport(
            at = System.currentTimeMillis(), total = 256 * gb, free = 98 * gb, root = root,
            byKind = mapOf(FileKind.Video to 54 * gb, FileKind.Image to 33 * gb, FileKind.Audio to 7 * gb, FileKind.Document to 3 * gb, FileKind.Apk to 3 * gb, FileKind.Archive to 4 * gb, FileKind.Other to 6 * gb),
            biggest = biggest, forgotten = biggest.filter { it.modified < System.currentTimeMillis() - 365 * 86_400_000L },
            apps = listOf(AppSize("com.instagram.android", "Instagram", 330_000_000, 4_200_000_000, 1_900_000_000), AppSize("com.whatsapp", "WhatsApp", 190_000_000, 2_400_000_000, 600_000_000), AppSize("com.spotify.music", "Spotify", 260_000_000, 1_100_000_000, 2_300_000_000)),
            trend = (0 until 10).map { i -> (System.currentTimeMillis() - (9 - i) * 86_400_000L) to ((150 + i * 0.9) * gb).toLong() },
        )
    }
}
