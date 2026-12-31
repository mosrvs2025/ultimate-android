package app.ultimate.shots

import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.layout.onSizeChanged
import app.ultimate.orb.WardrobeCard
import app.ultimate.orb.Mood
import app.ultimate.orb.Style
import app.ultimate.orb.BuddyMove
import app.ultimate.orb.Paint
import app.ultimate.orb.Topper
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import app.ultimate.orb.Heaven
import app.ultimate.orb.Act
import app.ultimate.home.Changelog
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import app.ultimate.alfie.Said
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.orb.HoleFace
import app.ultimate.ask.AskRow
import app.ultimate.core.UltimateTheme
import app.ultimate.drive.CarLink
import app.ultimate.drive.DashCamService
import app.ultimate.drive.DriveSignal
import app.ultimate.inbox.News
import app.ultimate.inbox.Waiting
import app.ultimate.launcher.HomeNotes
import app.ultimate.launcher.LauncherRepo
import app.ultimate.orb.Goo
import app.ultimate.orb.tail
import app.ultimate.orb.Tail
import app.ultimate.orb.SplatMove
import app.ultimate.orb.SplatFace
import app.ultimate.orb.Wall
import app.ultimate.orb.*
import app.ultimate.voice.AiShelf
import app.ultimate.voice.AiApps
import app.ultimate.voice.AiApp
import app.ultimate.voice.DashDo
import app.ultimate.voice.SavedPlace
import app.ultimate.voice.SightFrame
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceCard
import app.ultimate.voice.VoiceHelper
import app.ultimate.voice.VoiceMode
import app.ultimate.voice.VoiceReply
import app.ultimate.voice.VoiceScreen
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The voice helper: how it looks, and that saying something does it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h832dp-notnight-xxhdpi")
class VoiceShotsTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private val dir get() = System.getProperty("screenshots.dir")?.let(::File)
    private val said = ArrayList<String>(); private val ran = ArrayList<String>()

    private fun show(s: VoiceScreen, level: Float = 0.6f, cutIn: Boolean = false, sight: (@androidx.compose.runtime.Composable (Boolean) -> Unit)? = null, onSight: (() -> Unit)? = null) {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF24486B), Color(0xFF8A6B7E))))) {
            VoiceCard(s, { level }, cutIn = cutIn, sight = sight, onSight = onSight, brainy = if (onSight != null) true else null, talk = true, typing = false, carButton = false, onMic = { said += "mic" }, onClose = {}, onSay = { said += it }, onRow = { ran += it.title; it.run() }, onNeed = {}, onTalk = {}, onTyping = {}, onCarButton = {}, onAssistant = {}, stays = true, onStay = {}) } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(700)
    }
    private fun save(name: String) { dir?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5))) } }

    @Test fun listening() { show(VoiceScreen(VoiceMode.Listening)); save("voice-listening"); compose.onNodeWithText("Take me home").performClick(); assertEquals(listOf("Take me home"), said); compose.onNodeWithContentDescription("Done talking").assertIsDisplayed() }
    @Test fun hearing() { show(VoiceScreen(VoiceMode.Listening, heard = "where did I park")); save("voice-hearing") }
    /** From the moment you stop talking until he answers there is something to see where the answer will be. */
    @Test fun youSeeHimThink() { show(VoiceScreen(VoiceMode.Thinking, heard = "No I was just testing on this new feature"), cutIn = true, onSight = {}); compose.onAllNodesWithContentDescription("Thinking")[0].assertIsDisplayed(); compose.mainClock.advanceTimeBy(300); save("voice-thinking")
        compose.mainClock.advanceTimeBy(5_500); compose.onNodeWithText("Still thinking").assertIsDisplayed() }
    /** His bubble hangs in a window of its own. One that changes size on every frame flickers, so it may only do that when the words change. */
    @Test fun hisBubbleHoldsStill() {
        val t = androidx.compose.runtime.mutableStateOf(UpdateTalk.found("3.84.0", "d")); val sizes = ArrayList<Int>(); compose.mainClock.autoAdvance = false; var on by androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize()) { Box(Modifier.onSizeChanged { if (sizes.lastOrNull() != it.height) sizes += it.height }) { ThoughtBubble(t.value, on, true, {}) {} } } } }
        on = true; repeat(60) { compose.mainClock.advanceTimeByFrame() }; compose.mainClock.advanceTimeBy(1_500); assertEquals("$sizes", 1, sizes.size)
        t.value = Thought(ThoughtKind.Update, "x:ok", "On it!"); compose.waitForIdle(); repeat(120) { compose.mainClock.advanceTimeByFrame() }; assertTrue("$sizes", sizes.size <= 4); compose.onNodeWithText("On it!").assertIsDisplayed()
    }
    /** What the phone found is there while he is still looking for the words, and stays where it was once he has them. */
    @Test fun whatHeFindsShowsAtOnce() { val rows = listOf(AskRow("Screen time: 3 h 10 min yesterday, less than your usual 4 h 5 min", "From your phone", null) {}, AskRow("Yesterday: at Library from 9:00 AM to 11:30 AM (2 h 30 min)", "From places", null) {}); var s by androidx.compose.runtime.mutableStateOf(VoiceScreen(VoiceMode.Thinking, heard = "What did I do yesterday", facts = rows)); var flow by androidx.compose.runtime.mutableStateOf(true); var wrong = 0
        compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF24486B), Color(0xFF8A6B7E))))) {
            VoiceCard(s, { 0.5f }, talk = true, typing = false, carButton = false, flow = flow, onFlow = { flow = it }, onWrong = { wrong++ }, onMic = {}, onClose = {}, onSay = {}, onRow = {}, onNeed = {}, onTalk = {}, onTyping = {}, onCarButton = {}, onAssistant = {}, onStay = {}, brainy = true, onSight = {}, onChat = {}) } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(900); save("voice-found"); compose.onNodeWithText("Screen time", substring = true).assertIsDisplayed(); compose.onNodeWithText("Not what I meant").assertDoesNotExist()
        s = VoiceScreen(VoiceMode.Answer, heard = "What did I do yesterday", reply = VoiceReply("", "Quite a library day! You were there all morning, and a little less on your phone than usual.", rows)); compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("voice-found-answer")
        compose.onNodeWithContentDescription("Stop listening after each answer").performClick(); compose.mainClock.advanceTimeBy(300); assertEquals(false, flow); compose.onNodeWithContentDescription("Listen again after each answer").assertIsDisplayed()
        compose.onNodeWithText("Not what I meant").performClick(); compose.mainClock.advanceTimeBy(300); assertEquals(1, wrong); compose.onNodeWithText("Thanks. It's in your report.").assertIsDisplayed(); save("voice-found-wrong") }

    @Test fun answered() { show(VoiceScreen(VoiceMode.Answer, heard = "where did I park", reply = VoiceReply("Parked 2 hours ago", "Today at 3:10 PM · good to about 8 m", listOf(AskRow("Show it on the map") {})))); save("voice-answer"); compose.onNodeWithText("Show it on the map").performClick(); assertEquals(listOf("Show it on the map"), ran) }
    @Test fun handsOver() { show(VoiceScreen(VoiceMode.Answer, heard = "who won the game last night", reply = VoiceReply("That's not something on this phone", "I won't guess. Pass it on with one tap:", listOf("Ask Claude", "Ask ChatGPT", "Search the web").map { AskRow(it) {} }))); save("voice-elsewhere") }
    // ---- your AI apps

    private val ais = listOf("ai.x.grok" to "Grok Bot", "com.anthropic.claude" to "Claude", "com.openai.chatgpt" to "ChatGPT", "com.google.android.apps.bard" to "Gemini", "ai.perplexity" to "Perplexity").map { (p, l) -> AiApp(p, l) }
    private var picked by androidx.compose.runtime.mutableStateOf(ais.take(4).map { it.pkg }); private val opened = ArrayList<String>()
    private var chats = 0
    private fun showWithAis(s: VoiceScreen, before: List<Said> = emptyList()) { compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF24486B), Color(0xFF8A6B7E))))) {
            VoiceCard(s, { 0.5f }, talk = true, typing = false, carButton = false, onMic = {}, onClose = {}, onSay = {}, onRow = {}, onNeed = {}, onTalk = {}, onTyping = {}, onCarButton = {}, onAssistant = {}, onStay = {},
                ais = AiShelf(ais, AiApps.row(ais, picked, emptyList()), { null }, { opened += it.label }, { picked = it }), before = before, brainy = true, onChat = { chats++ }) } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(700) }

    @Test fun hisWardrobeIsOneTapAway() { var dressed = 0; compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { Box(Modifier.fillMaxSize().background(Color(0xFF24486B))) { VoiceCard(VoiceScreen(VoiceMode.Answer, heard = "what's new", reply = VoiceReply("New in 3.75.0", "Two of your phones can now see you in 3D.", listOf(AskRow("Try Room tracking") {}, AskRow("Everything that's new") {}))), { 0.5f }, talk = true, typing = false, carButton = false, onMic = {}, onClose = {}, onSay = {}, onRow = {}, onNeed = {}, onTalk = {}, onTyping = {}, onCarButton = {}, onAssistant = {}, brainy = true, onSight = {}, onDress = { dressed++ }) } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(700); save("voice-news"); compose.onNodeWithContentDescription("Dress ", substring = true).performClick(); assertEquals(1, dressed)
        kotlinx.coroutines.runBlocking { val r = VoiceHelper(app, LauncherRepo.shared(app)).run(Say.News); val e = Changelog.entries.first(); assertEquals("New in ${e.version}", r.title); assertEquals(true, r.detail.startsWith(e.notes.first())); assertEquals(true, r.rows.any { it.title == "Everything that's new" }) } }

    @Test fun theChatIsInTheCard() {
        val before = listOf(Said(true, "I had a long day"), Said(false, "Want to talk about it, or shall I put some music on?"))
        showWithAis(VoiceScreen(VoiceMode.Listening), before); save("voice-chat"); compose.onNodeWithText("I had a long day").assertIsDisplayed(); compose.onNodeWithText("Take me home").assertDoesNotExist()
        compose.onNodeWithText("Message ", substring = true).performClick(); assertEquals(1, chats)
    }
    @Test @Config(qualifiers = "w352dp-h780dp-night-xxhdpi") fun anAnswerInTheChat() {
        val before = listOf(Said(true, "I had a long day"), Said(false, "Want to talk about it, or shall I put some music on?"))
        showWithAis(VoiceScreen(VoiceMode.Answer, heard = "How did I sleep?", reply = VoiceReply("", "About six hours, an hour less than you usually get. An early night might feel good.", emptyList())), before); compose.mainClock.advanceTimeBy(600); save("voice-chat-answer")
        compose.onNodeWithText("About six hours", substring = true).assertIsDisplayed() }
    @Test fun yourAisAreOneTapAway() {
        showWithAis(VoiceScreen(VoiceMode.Listening)); save("voice-ais"); compose.onNodeWithContentDescription("Open Claude").performClick(); assertEquals(listOf("Claude"), opened)
        compose.onNodeWithContentDescription("Open Perplexity").assertDoesNotExist()
        compose.onNodeWithContentDescription("Voice settings").performClick(); compose.mainClock.advanceTimeBy(300)
        compose.onNodeWithText("Gemini").performClick(); compose.mainClock.advanceTimeBy(100); compose.onNodeWithText("Perplexity").performClick(); compose.mainClock.advanceTimeBy(300)
        assertEquals(listOf("ai.x.grok", "com.anthropic.claude", "com.openai.chatgpt", "ai.perplexity"), picked); save("voice-ais-settings")
    }
    @Test fun noAnswerPutsThemUpFront() {
        showWithAis(VoiceScreen(VoiceMode.Answer, heard = "who won the game last night", reply = VoiceReply("That's not something on this phone", "I won't guess. Pass it on with one tap:", ais.take(4).map { AskRow("Ask " + it.label, "", it.pkg) {} } + AskRow("Search the web") {}, pass = true)))
        save("voice-ais-pass"); compose.onNodeWithText("Ask Claude").assertDoesNotExist(); compose.onNodeWithText("Search the web").assertIsDisplayed(); compose.onNodeWithContentDescription("Ask Grok Bot").performClick(); assertEquals(listOf("Grok Bot"), opened)
    }
    @Test @Config(qualifiers = "w832dp-h384dp-land-notnight-xxhdpi") fun sidewaysTheyStillFit() { showWithAis(VoiceScreen(VoiceMode.Listening)); save("voice-ais-flat"); compose.onNodeWithContentDescription("Open Gemini").assertIsDisplayed(); compose.onNodeWithContentDescription("Done talking").assertIsDisplayed() }

    @Test fun options() { show(VoiceScreen(VoiceMode.Idle)); compose.onNodeWithContentDescription("Voice settings").performClick(); compose.mainClock.advanceTimeBy(300); save("voice-settings"); compose.onNodeWithText("Answer out loud").assertIsDisplayed() }
    @Config(qualifiers = "w832dp-h384dp-land-notnight-xhdpi") @Test fun sideways() { show(VoiceScreen(VoiceMode.Listening)); save("voice-car-sideways"); compose.onNodeWithContentDescription("Done talking").assertIsDisplayed() }

    @Config(qualifiers = "w832dp-h384dp-land-notnight-xhdpi") @Test fun aLongAnswerSidewaysKeepsTheMicrophone() {
        show(VoiceScreen(VoiceMode.Answer, heard = "who won the game last night", reply = VoiceReply("That's not something on this phone", "I won't guess. Pass it on with one tap:", listOf("Ask Claude", "Ask ChatGPT", "Ask Gemini", "Search the web").map { AskRow(it) {} })))
        save("voice-car-sideways-answer"); val b = compose.onNodeWithContentDescription("Talk").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("$b", b.height > 200 && b.bottom <= 768)
        compose.onNodeWithText("Ask ChatGPT").assertIsDisplayed()
    }

    /** Flat against each wall, and what it leaves behind when it goes slower and faster. */
    @Test fun splatsAndTails() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF2B4560))) {
            listOf(BuddyLook.Dots, BuddyLook.Drop).forEachIndexed { k, l -> androidx.compose.foundation.layout.Row { Wall.entries.forEachIndexed { i, w -> androidx.compose.foundation.layout.Box(Modifier.padding(3.dp).background(Color(0xFF37597A))) {
                SplatFace(l, SplatMove().apply { wall = w; seed = i * 3 + k; t = if (k == 0) 0.9f else 4f }, Modifier.size(88.dp)) } } } }
            androidx.compose.foundation.layout.Box(Modifier.size(170.dp).background(Color(0xFF37597A))) { SplatFace(BuddyLook.Bot, SplatMove().apply { t = 2f; seed = 4 }, Modifier.fillMaxSize()) }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { val u = 1.dp.toPx(); listOf(500f, 1_400f, 3_500f).forEachIndexed { i, v ->
                val t = Tail(u); for (n in 0..80) { val back = (80 - n) / 120f * v; t.add((330 - back) * u, (40 + i * 85 + 0.0012f * back * back) * u, v, 1 / 120f) }
                tail(t.beads(), 60 * u); drawCircle(Color(0xFF11151F), 26 * u, androidx.compose.ui.geometry.Offset(330 * u, (40 + i * 85) * u)) } }
        } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("helper-splat")
    }

    /** The power meter while winding up and with the points, and the edge of the screen broken through. */
    @Test fun throwingGame() {
        compose.mainClock.autoAdvance = false
        compose.setContent { val words = androidx.compose.ui.text.rememberTextMeasurer(); androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF2B4560))) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().weight(1f)) { val u = 1.dp.toPx(); Meter().apply { start(Wallness.Brick, 250); repeat(30) { pull(3_100f, 1f); step(1 / 60f) }; draw(this@Canvas, words, androidx.compose.ui.geometry.Offset(size.width * 0.7f, size.height / 2), 26 * u) }
                Meter().apply { start(Wallness.Brick, 250); repeat(30) { pull(2_100f, 0.6f); step(1 / 60f) }; draw(this@Canvas, words, androidx.compose.ui.geometry.Offset(size.width * 0.3f, size.height / 2), 26 * u) }
                for (f in listOf(0.3f, 0.7f)) drawCircle(Color(0xFF11151F), 26 * u, androidx.compose.ui.geometry.Offset(size.width * f, size.height / 2)) }
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().weight(2.4f)) { val u = 1.dp.toPx(); Meter().apply { start(Wallness.Brick, 250); repeat(30) { pull(6_200f); step(1 / 60f) }; release(6_200f); score(384, true); repeat(30) { step(1 / 60f) }; draw(this@Canvas, words, androidx.compose.ui.geometry.Offset(size.width - 26 * u, size.height / 2), 26 * u) }
                drawCircle(Color(0xFF11151F), 26 * u, androidx.compose.ui.geometry.Offset(size.width - 26 * u, size.height / 2)) }
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().weight(4.6f)) { val u = 1.dp.toPx(); clipRect { Smash(u).apply { burst(Wall.Right, androidx.compose.ui.geometry.Offset(size.width, 130 * u), 4); repeat(12) { step(1 / 60f) }; burst(Wall.Floor, androidx.compose.ui.geometry.Offset(size.width * 0.4f, size.height), 9); repeat(7) { step(1 / 60f) }; draw(this@Canvas) } } }
        } }
        compose.waitForIdle(); save("helper-game")
    }

    /** Out through the right side, behind the glass, in on the left, and the glass mending: six moments. */
    @Test fun roundTheBackOfTheGlass() {
        compose.mainClock.autoAdvance = false
        compose.setContent { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF0D1420))) { for (row in 0..1) androidx.compose.foundation.layout.Row(Modifier.weight(1f)) { for (col in 0..2) {
            androidx.compose.foundation.Canvas(Modifier.weight(1f).fillMaxHeight().padding(2.dp).background(Color(0xFF2B4560))) { val u = 1.dp.toPx() * 0.42f; val w = size.width; val h = size.height
                val out = androidx.compose.ui.geometry.Offset(w, h * 0.42f); val way = Smash.behind(Wall.Right, out, -0.3f, w, h)
                clipRect { Smash(u).apply { floor = h; fun go(n: Int) = repeat(n) { step(1 / 60f) }
                    when (row * 3 + col) {
                        0 -> { burst(Wall.Right, out, 4); go(5) }
                        1 -> { burst(Wall.Right, out, 4); go(20) }
                        2 -> { burst(Wall.Right, out, 4); go(30); close(); go(12); behind = way; along = 0.34f }
                        3 -> { behind = way; along = 0.5f; bumped(way.at(0.5f), 60); go(5); along = 0.74f }
                        4 -> { burst(Wall.Left, way.to, 9); go(13) }
                        else -> { burst(Wall.Left, way.to, 9); go(55); close(); go(26) }
                    }; draw(this@Canvas) } } } } } } }
        compose.waitForIdle(); save("helper-through")
    }

    /** Pulled off: strings, what stays on the wall, and drops on their way down. */
    @Test fun gooPulledOff() {
        compose.mainClock.autoAdvance = false
        compose.setContent { androidx.compose.foundation.Canvas(Modifier.fillMaxSize().background(Color(0xFF2B4560))) { val u = 1.dp.toPx(); val o = 60 * u
            listOf(0.05f to 0.8f, 0.12f to 1.6f, 0.9f to 4f).forEachIndexed { i, (off, far) ->
                val g = Goo(o, u); val y = (110 + i * 200) * u; g.stick(Wall.Left, androidx.compose.ui.geometry.Offset(0f, y), 4); g.slide(y + 30 * u); g.pull(); g.step(off, 9_999f) {}
                g.fall(androidx.compose.ui.geometry.Offset(20 * u, y + (60 + 20 * i) * u), 6 * u); g.drops.last().v = 700 * u * i
                val h = androidx.compose.ui.geometry.Offset(far * o, y + 10 * u); g.draw(this, h); drawCircle(Color(0xFF11151F), 27 * u, h) } } }
        compose.waitForIdle(); save("helper-goo")
    }

    @Test fun thoughts() {
        val tapped = mutableListOf<String>(); compose.mainClock.autoAdvance = false
        val list = listOf(Thought(ThoughtKind.Event, "a", "Dentist in 20 minutes", listOf(Choice("Directions", ThoughtDo.Directions), Choice("Got it", ThoughtDo.Close))) to true,
            Thought(ThoughtKind.HowAreYou, "b", "How's your day going?", Feeling.entries.map { Choice(it.label, ThoughtDo.Feel, it.name) }, Mood.Happy) to false,
            Thought(ThoughtKind.Reminder, "c", "Did you get to this? Take the trash out", listOf(Choice("Done", ThoughtDo.Done), Choice("In an hour", ThoughtDo.Later))) to true)
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(8.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) { list.forEach { (t, left) ->
            val on = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }; androidx.compose.runtime.LaunchedEffect(Unit) { on.value = true }
            androidx.compose.foundation.layout.Row { if (left) BuddyFace(BuddyLook.Dots, t.mood, Modifier.size(60.dp)); androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { ThoughtBubble(t, on.value, left, { tapped += it.label }) { tapped += "close" } }; if (!left) BuddyFace(BuddyLook.Bot, t.mood, Modifier.size(60.dp)) } } } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(600); save("buddy-thinking")
        compose.mainClock.advanceTimeBy(2_500); save("buddy-thoughts")
        compose.onNodeWithText("Rough").performClick(); assertEquals(listOf("Rough"), tapped)
    }

    @Test fun updates() {
        val tapped = mutableListOf<String>(); compose.mainClock.autoAdvance = false; val new = Changelog.entries.first()
        val list = listOf(UpdateTalk.ask() to true, UpdateTalk.found("3.47.0", "d") to false, UpdateTalk.installed(new.version, new.notes) to true, UpdateTalk.fresh(Fresh.all.first { it.id == "scan" }, "3.44.0", "d") to false)
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(8.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) { list.forEach { (t, left) ->
            androidx.compose.foundation.layout.Row { if (left) BuddyFace(BuddyLook.Dots, t.mood, Modifier.size(60.dp)); androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { ThoughtBubble(t, true, left, { tapped += it.label }) { tapped += "close" } }; if (!left) BuddyFace(BuddyLook.Dots, t.mood, Modifier.size(60.dp)) } } } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(2_500); save("buddy-updates")
        listOf("Yes please", "Update", "What's new", "Did it").forEach { compose.onNodeWithText(it).performClick() }; assertEquals(listOf("Yes please", "Update", "What's new", "Did it"), tapped)
    }

    @Test fun walks() {
        val tapped = mutableListOf<String>(); compose.mainClock.autoAdvance = false
        val list = listOf(WalkAsk.ask("walking", 1), WalkAsk.started(), WalkAsk.failed("Location permission must be granted before recording"), WalkAsk.saved())
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(8.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) { list.forEach { t ->
            androidx.compose.foundation.layout.Row { BuddyFace(BuddyLook.Dots, t.mood, Modifier.size(60.dp)); androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { ThoughtBubble(t, true, true, { tapped += it.arg }) { tapped += "close" } } } } } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(2_500); save("buddy-walk")
        listOf("Record it", "Not now", "Stop", "Open Movement").forEach { compose.onNodeWithText(it).performClick() }; assertEquals(listOf("go", "no", "stop", "open"), tapped)
    }

    @Test fun whatTheNumberMeans() {
        val now = 10_000_000L; fun w(k: String, p: String, a: String, t: String, x: String, m: Int) = Waiting(k, p, a, t, x, now - m * 60_000L)
        val all = listOf(w("1", "a.chat", "Messages", "Sam", "Are we still on for tonight?", 2), w("2", "a.chat", "Messages", "Ana", "Sent you the photos", 9), w("3", "a.mail", "Mail", "Your order has shipped", "It arrives on Friday", 31), w("4", "a.cal", "Calendar", "Team lunch", "Tomorrow at noon", 300))
        val opened = mutableListOf<String>(); compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color(0xFF33506B))) { NewsCard(true, News.groups(all, now - 60 * 60_000L), BuddyLook.Dots, now, { opened += it.key }, {}) {} } } }
        compose.mainClock.advanceTimeBy(1_500); compose.onNodeWithText("3 new from 2 apps").assertExists(); save("helper-news")
        // Several unfold first; a single one opens.
        compose.onNodeWithText("Messages · 2").performClick(); compose.mainClock.advanceTimeBy(1_000); assertTrue(opened.isEmpty()); save("helper-news-open")
        compose.onNodeWithText("Sent you the photos").performClick(); compose.mainClock.advanceTimeBy(300); compose.onNodeWithText("Mail").performClick(); compose.mainClock.advanceTimeBy(300); assertEquals(listOf("2", "3"), opened)
    }

    @Test fun onTheMove() {
        compose.mainClock.autoAdvance = false
        fun m(x: Float, y: Float, hit: Float = 0f, side: Float = 0f) = BuddyMove().also { it.vx = x; it.vy = y; it.hit = hit; it.side = side }
        val all = listOf(m(0f, 0f), m(0.35f, 0f), m(1f, 0f), m(0.7f, -0.7f), m(0f, 1f), m(-0.5f, 0.2f, 1f, 1f), m(0f, -0.4f, 1f))
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(8.dp)) { BuddyLook.entries.filter { it != BuddyLook.Plain }.forEach { l ->
            all.chunked(4).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { v -> androidx.compose.foundation.layout.Box(Modifier.padding(2.dp).background(Color(0xFF2B4560))) { BuddyFace(l, Mood.Calm, Modifier.size(88.dp).padding(6.dp), move = v) } } } } } } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("helper-moving")
    }

    /** Its head turned to every side, in each look. */
    @Test fun looksAtYou() {
        compose.mainClock.autoAdvance = false
        fun to(x: Float, y: Float) = Turned().apply { eyeX = x; eyeY = y; headX = x; headY = y }
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(8.dp)) { BuddyLook.entries.filter { it != BuddyLook.Plain }.forEach { l ->
            for (y in listOf(-0.7f, 0f, 0.7f)) androidx.compose.foundation.layout.Row { for (x in listOf(-1f, -0.45f, 0f, 0.45f, 1f)) BuddyFace(l, if (x == 0f && y > 0f) Mood.Happy else Mood.Calm, Modifier.size(68.dp).padding(3.dp), turned = to(x * if (y == 0f) 1f else 0.7f, y)) } } } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("helper-gaze")
    }

    /** The hole he leaves, at both edges, and as it is up close. */
    @Test fun theHoleHeLeaves() {
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Color(0xFF33506B))) {
            HoleFace(Modifier.size(60.dp).align(androidx.compose.ui.Alignment.CenterStart).offset(x = (-30).dp)); HoleFace(Modifier.size(60.dp).align(androidx.compose.ui.Alignment.CenterEnd).offset(x = 30.dp)); HoleFace(Modifier.size(180.dp).align(androidx.compose.ui.Alignment.Center)) } } }
        save("helper-hole")
    }

    @Test fun everyFace() {
        compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(8.dp)) { BuddyLook.entries.filter { it != BuddyLook.Plain }.forEach { l ->
            Mood.entries.chunked(6).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { m -> BuddyFace(l, m, Modifier.size(60.dp).padding(4.dp), level = { 0.6f }) } } } } } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("buddy-faces")
    }

    /** What he wears: in the dark, in the sun, hiding, and on the days people dress up. And the hearts, stars and light round him. */
    @Test fun whatHeWears() {
        compose.mainClock.autoAdvance = false; val hats = Hat.entries.drop(1)
        val on = listOf(Outfit(lamp = true) to Mood.Calm, Outfit(shades = true) to Mood.Happy, Outfit() to Mood.Hiding) + hats.map { Outfit(hat = it) to Mood.Happy }
        val hearts = Bits(2f); val stars = Bits(2f); val light = Bits(2f)
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF101A2C)).padding(8.dp)) {
            BuddyLook.entries.filter { it != BuddyLook.Plain }.forEach { l -> on.chunked(3).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { (o, m) -> BuddyFace(l, m, Modifier.size(104.dp).padding(8.dp), outfit = o) } } } }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { val y = size.height / 2; fun at(k: Int) = androidx.compose.ui.geometry.Offset(size.width * (k * 2 + 1) / 6f, y)
                val r = kotlin.random.Random(5); hearts.hearts(at(0), r); hearts.step(0.15f); hearts.hearts(at(0), r); hearts.step(0.2f); stars.stars(at(1), r); stars.step(0.25f); light.shine(); light.step(0.5f); hearts.draw(this, at(0)); stars.draw(this, at(1)); light.draw(this, at(2)) }
        } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(2_500); save("helper-outfits")
    }

    /** Every outfit and every thing he can put on, on all three bodies; and the card you pick them from. */
    @Test fun hisWardrobe() {
        compose.mainClock.autoAdvance = false; val all = Style.SETS.map { it.second } + Topper.entries.drop(1).map { Style(top = it) } + Specs.entries.drop(1).map { Style(specs = it) } + Neck.entries.drop(1).map { Style(neck = it) } + Paint.entries.drop(1).map { Style(it) }
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(6.dp)) {
            all.chunked(7).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { s -> BuddyFace(BuddyLook.Dots, Mood.Calm, Modifier.size(56.dp).padding(3.dp), style = s) } } }
            for (l in listOf(BuddyLook.Bot, BuddyLook.Drop)) Style.SETS.drop(1).chunked(7).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { (_, s) -> BuddyFace(l, Mood.Happy, Modifier.size(56.dp).padding(3.dp), style = s) } } }
        } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("alfie-wardrobe")
    }
    /** Every body, pattern, eye, mouth and aura, and a few of them small. */
    @Test fun whatYouCanMakeOfHim() {
        compose.mainClock.autoAdvance = false; val art = Art(listOf(Line(2, 1, floatArrayOf(-0.7f, 0.5f, -0.2f, 0.8f, 0.4f, 0.75f, 0.7f, 0.45f)), Line(4, 2, floatArrayOf(-0.6f, -0.5f, -0.5f, -0.45f))))
        val all = Shape.entries.map { Style(made = Making(it)) } + Skin.entries.drop(1).map { Style(Paint.Sunset, made = Making(skin = it)) } + Eyes.entries.drop(1).map { Style(Paint.Ocean, made = Making(eyes = it)) } + Mouth.entries.drop(1).map { Style(Paint.Mint, made = Making(mouth = it)) } + Aura.entries.drop(1).map { Style(Paint.Bubblegum, made = Making(aura = it)) } + Style(made = Making(high = 0xFF00AA, low = 0x00FFCC, eye = 0xFFEE00, art = art))
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(6.dp)) {
            all.chunked(8).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { s -> BuddyFace(BuddyLook.Dots, Mood.Calm, Modifier.size(49.dp).padding(6.dp), style = s) } } }
        } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("alfie-making")
    }
    @Test fun charactersOfHim() {
        compose.mainClock.autoAdvance = false; val sets = Style.SETS.map { it.second }.filter { !it.made.plain }
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF33506B)).padding(6.dp)) {
            for (l in listOf(BuddyLook.Dots, BuddyLook.Drop)) sets.chunked(3).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { s -> BuddyFace(l, Mood.Calm, Modifier.size(100.dp).padding(14.dp), style = s) } } }
        } } }
        compose.waitForIdle(); compose.mainClock.advanceTimeBy(1_500); save("alfie-characters")
    }
    @Test fun whereYouDrawOnHim() {
        Buddy.setStyle(app, Style(made = Making(Shape.Cat))); compose.mainClock.autoAdvance = false; fun go(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(12.dp)) { WardrobeCard(BuddyLook.Dots, Rack.Draw) {} } } }
        go(); val stage = compose.onNode(androidx.compose.ui.test.hasContentDescription("Tap a part of him", substring = true))
        stage.performTouchInput { down(androidx.compose.ui.geometry.Offset(width / 2f - 50.dp.toPx(), height * 0.72f)); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(8.dp.toPx(), if (it % 2 == 0) 6.dp.toPx() else -6.dp.toPx())) }; up() }; go()
        assertEquals(1, Buddy.style(app).made.art.lines.size); save("alfie-draw"); compose.onNodeWithText("Undo").performClick(); go(); assertEquals(0, Buddy.style(app).made.art.lines.size); Buddy.setStyle(app, Style())
    }
    @Test fun whereYouColourHim() {
        Buddy.setStyle(app, Style(made = Making(Shape.Ghost))); compose.mainClock.autoAdvance = false; fun go(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(12.dp)) { WardrobeCard(BuddyLook.Dots, Rack.Color) {} } } }
        go(); compose.onNode(androidx.compose.ui.test.hasContentDescription("Color") and androidx.compose.ui.test.hasProgressBarRangeInfo(androidx.compose.ui.semantics.ProgressBarRangeInfo(Buddy.style(app).high.let { val h = FloatArray(3); android.graphics.Color.colorToHSV(android.graphics.Color.rgb((it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()), h); h[0] / 360f }, 0f..1f))).performTouchInput { click(androidx.compose.ui.geometry.Offset(width * 0.35f, height / 2f)) }; go()
        assertTrue(Buddy.style(app).made.high >= 0); save("alfie-colour"); Buddy.setStyle(app, Style())
    }
    /** Touch the part of him you want, push him for the next thing, and keep what you put together. */
    @Test fun whereYouDressHim() {
        Buddy.setStyle(app, Style()); Buddy.setMine(app, emptyList()); compose.mainClock.autoAdvance = false; fun go(ms: Long = 1_600) { compose.waitForIdle(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background).padding(12.dp)) { WardrobeCard(BuddyLook.Dots) {} } } }
        go(); save("alfie-stage"); val stage = compose.onNode(androidx.compose.ui.test.hasContentDescription("Tap a part of him", substring = true))
        stage.performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height * 0.56f - 164.dp.toPx() * 0.36f)) }; go(); compose.onNode(androidx.compose.ui.test.hasContentDescription("Cap")).assertExists()
        stage.performTouchInput { down(center); repeat(10) { moveBy(androidx.compose.ui.geometry.Offset(-12.dp.toPx(), 0f)) } }; go(120); save("alfie-stage-push"); stage.performTouchInput { up() }; go(); assertEquals(Topper.Cap, Buddy.style(app).top)
        compose.onNodeWithText("Characters").performClick(); go(); compose.onNodeWithText("Keep this").performClick(); go(); assertEquals(1, Buddy.mine(app).size); compose.onNode(androidx.compose.ui.test.hasContentDescription("Mine 1") and androidx.compose.ui.test.hasClickAction()).assertExists(); save("alfie-stage-mine")
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Do your trick")).performClick(); go(500); save("alfie-stage-trick"); go(2_000)
    }
    /** The sun, going down, and the moon as it really is through a month; then his tricks, and clothes in the wind. */
    @Test fun sunMoonAndTricks() {
        compose.mainClock.autoAdvance = false; val acts = List(8) { Act() }
        val wind = BuddyMove().apply { vx = 0.7f; vy = -0.1f }; val sets = listOf("Pilot", "Gentleman", "Wizard", "Hero", "Rock star", "Bunny", "Royal", "Astronaut").map { n -> Style.SETS.first { it.first == n }.second }
        compose.setContent { UltimateTheme { androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Color(0xFF16213F)).padding(12.dp), androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
            val skies = listOf(Heaven(1f, 0f, 0f), Heaven(1f, 1f, 0f), Heaven(0.5f, 1f, 0.5f)) + listOf(0.04f, 0.15f, 0.25f, 0.4f, 0.5f, 0.6f, 0.75f, 0.9f, 0.97f).map { Heaven(0f, 0f, it) }
            skies.chunked(4).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { s -> BuddyFace(BuddyLook.Dots, Mood.Calm, Modifier.size(88.dp).padding(8.dp), style = Style(Paint.Heaven), sky = s) } } }
            sets.zip(acts).chunked(4).forEach { r -> androidx.compose.foundation.layout.Row { r.forEach { (s, a) -> androidx.compose.runtime.LaunchedEffect(a) { a.play(s) }; BuddyFace(BuddyLook.Dots, Mood.Happy, Modifier.size(88.dp).padding(10.dp), style = s, act = a) } } }
            androidx.compose.foundation.layout.Row { for (n in listOf("Hero", "Unicorn", "Astronaut", "Kitty")) BuddyFace(BuddyLook.Dots, Mood.Calm, Modifier.size(88.dp).padding(10.dp), move = wind, style = Style.SETS.first { it.first == n }.second) }
            androidx.compose.foundation.layout.Row { BuddyFace(BuddyLook.Dots, Mood.Sleepy, Modifier.size(88.dp).padding(10.dp), style = Style(top = Topper.Cowboy)); BuddyFace(BuddyLook.Bot, Mood.Sleepy, Modifier.size(88.dp).padding(10.dp)) }
        } } }
        compose.waitForIdle(); repeat(28) { if (it > 0) wind.vx = if (it % 2 == 0) 0.7f else 0.72f; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeByFrame() }; save("alfie-sky-tricks")
    }

    private val helper by lazy { VoiceHelper(app, LauncherRepo.shared(app)) }
    private fun run(s: Say) = runBlocking { helper.run(s) }
    private fun next(): Intent? = shadowOf(app).nextStartedActivity

    @Test fun aNoteIsKept() { assertTrue(run(Say.Note("Buy milk")).done); assertTrue(HomeNotes.get(app).search("milk").isNotEmpty()) }

    @Test fun homeGoesWhereDriveSaysHomeIs() {
        app.getSharedPreferences("drive", Context.MODE_PRIVATE).edit().putString("home", "1 Test Street").commit()
        val r = run(Say.Go("home", SavedPlace.Home)); assertEquals("Taking you home", r.title); assertEquals(null, next()); r.act!!.invoke()
        assertTrue(next()!!.dataString!!.contains("1+Test+Street"))
    }

    @Test fun startOpensDriveRecording() { DriveSignal.dashLive = false; run(Say.Dash(DashDo.Start)).act!!.invoke(); assertEquals(CarLink.SOURCE_CAM, next()!!.getStringExtra(MainActivity.EXTRA_SOURCE)) }

    @Test fun keepIsHonestWhenTheDashCamIsOff() { DriveSignal.dashLive = false; val r = run(Say.Dash(DashDo.Keep)); assertTrue(r.title, r.title.contains("isn't on") && !r.done) }

    @Test fun keepReachesTheDashCam() {
        DriveSignal.dashLive = true
        try { assertTrue(run(Say.Dash(DashDo.Keep)).done); val i = shadowOf(app).nextStartedService; assertEquals("app.ultimate.drive.DASH_KEEP", i.action); assertEquals(DashCamService::class.java.name, i.component!!.className); assertEquals(DashCamService.ACTION_KEEP, i.action) } finally { DriveSignal.dashLive = false }
    }

    @Test fun aQuestionAboutTheWorldIsNotGuessed() { val r = run(Say.Question("who won the game last night")); assertEquals("That's not something on this phone", r.title); assertEquals("Search the web", r.rows.last().title); assertEquals(null, next()) }

    @Test fun aQuestionAboutThePhoneIsAnswered() { val r = run(Say.Question("where did I park")); assertTrue(r.title, r.title.contains("arking spot") || r.title.startsWith("Parked")) }

    @Test fun theSecondGuessCounts() {
        val h = helper; assertTrue(h.understand(listOf("who is that", "next song")) is Say.Media)
    }

    @Test fun youCanCutIn() { show(VoiceScreen(VoiceMode.Answer, "how did I sleep", VoiceReply("You slept 7 h 10 min", "That's a bit more than usual.")), cutIn = true); compose.onNodeWithText("Just cut in").assertIsDisplayed(); save("voice-cut-in") }
    @Test fun theAnswerStaysWhileHeListensAgain() { show(VoiceScreen(VoiceMode.Listening, "how did I sleep", VoiceReply("You slept 7 h 10 min", "That's a bit more than usual."))); compose.onNodeWithText("Listening").assertIsDisplayed(); compose.onNodeWithText("You slept 7 h 10 min").assertIsDisplayed(); save("voice-goes-on") }
    @Test fun heSeesWhileYouTalk() {
        show(VoiceScreen(VoiceMode.Answer, "what is this", VoiceReply("", "That's a houseplant in a clay pot. The leaves droop a bit, so it may want water.")), cutIn = true, onSight = { said += "sight" }, sight = { tall -> SightFrame(tall, false, {}, {}) { Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFB9C7B0), Color(0xFF5E7A55))))) } })
        save("voice-sight"); compose.onNodeWithContentDescription("Stop looking").assertIsDisplayed().performClick(); assertEquals(listOf("sight"), said); compose.onNodeWithContentDescription("Other camera").assertIsDisplayed()
    }
}
