package app.ultimate.alfie

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import app.ultimate.core.UltimateTheme
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Talking with him: what each step looks like and what its buttons do. The model itself needs a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ChatShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { val dir = System.getProperty("screenshots.dir") ?: return; compose.onRoot().captureRoboImage(File(dir, "$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun show(what: @androidx.compose.runtime.Composable () -> Unit) { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { Surface(Modifier.fillMaxSize()) { what() } } }; compose.mainClock.advanceTimeBy(1_000) }

    @Test fun givingHimABrain() {
        var asked: Boolean? = null
        show { BrainSetup(Step.Missing, 0f, null, true, true, { asked = it }, {}, {}, {}) }
        compose.onNodeWithText("Download on Wi-Fi · 2.6 GB").performClick(); assertEquals("Wi-Fi only", false, asked)
        compose.onNodeWithText("Use mobile data too").performClick(); assertEquals(true, asked); save("chat-brain")
    }
    @Test fun aPhoneThatCant() { show { BrainSetup(Step.Missing, 0f, "This phone has too little memory for it.", false, true, {}, {}, {}, {}) }; compose.onNodeWithText("Download on Wi-Fi · 2.6 GB").assertIsNotEnabled() }
    @Test fun onItsWay() { show { BrainSetup(Step.Getting, 0.42f, null, true, true, {}, {}, {}, {}) }; compose.onNodeWithText("42%").assertExists(); save("chat-brain-coming") }
    @Test fun talking() {
        val did = mutableListOf<String>(); val lines = listOf(Line(true, "I had a long day"), Line(false, "Oh, I hear you. Long days can really drain you. What kind of day was it?"), Line(true, "ugh, it's way too loud in here"), Line(false, "Want me to do that?", "volume down"))
        show { ChatPage(lines, null, "", {}, { did += it.offer!! }, {}, {}, {}) }
        assertEquals("nothing happens by itself", emptyList<String>(), did); save("chat"); compose.onNodeWithText("Volume down").performClick(); assertEquals(listOf("volume down"), did)
    }
    @Test fun talkingInTheChat() {
        org.robolectric.Shadows.shadowOf(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        fun next(what: () -> Unit) { compose.runOnIdle(what); compose.mainClock.advanceTimeBy(300) }
        val said = ArrayList<String>(); var got: ((String, Boolean) -> Unit)? = null; var sent = false
        show { ChatPage(emptyList(), null, "", { said += it }, {}, {}, {}, {}, { g -> got = g; { send -> sent = send } }) }
        compose.onNodeWithContentDescription("Talk").performClick(); next {}; next { got!!("how did I", false) }; compose.onNodeWithText("how did I").assertIsDisplayed()
        compose.onNodeWithContentDescription("Done talking").performClick(); assertEquals(true, sent); next { got!!("How did I sleep?", true) }; assertEquals(listOf("How did I sleep?"), said)
        compose.onNodeWithContentDescription("Talk").assertIsDisplayed()
    }
    @Test fun stoppingHim() { var stopped = false; show { ChatPage(listOf(Line(true, "Tell me a story")), "There was a little robot named Bolt who", "", {}, {}, { stopped = true }, {}, {}) }; compose.onNodeWithContentDescription("Stop").performClick(); assertEquals(true, stopped) }
    @Test fun hisLab() { show { OrbitLab("Tools", {}, {}) }; save("lab-tools"); compose.onNodeWithText("Memory").assertDoesNotExist(); compose.onNodeWithText("Alfie\u2019s Lab").assertExists() }
    @Test fun hisLabRoutines() { show { OrbitLab("Routines", {}, {}) }; save("lab-routines"); compose.onNodeWithText("Drive home", substring = true).assertExists() }
    @Test fun hisLabAndYourComputer() { show { OrbitLab("PC", {}, {}) }; save("lab-pc"); compose.onNodeWithText("Send to my PC").assertIsNotEnabled() }
    // The page is longer than the screen, so these are pressed and not touched.
    private fun press(n: androidx.compose.ui.test.SemanticsNodeInteraction) { n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick); compose.mainClock.advanceTimeBy(500) }
    @Test fun whatHeKnows() {
        val gone = mutableListOf<String>(); var removed = 0; show { BrainManage(listOf("my dog is called Rex"), { gone += it }, { removed++ }) {} }; save("chat-knows")
        press(compose.onNodeWithContentDescription("Forget this")); assertEquals("asks first", 0, gone.size); press(compose.onNodeWithText("Forget it")); assertEquals(listOf("my dog is called Rex"), gone)
        press(compose.onNodeWithText("Remove his brain")); assertEquals("asks first", 0, removed); press(compose.onNodeWithText("Tap again to remove his brain (2.6 GB)")); assertEquals(1, removed)
    }
    @Test fun findingWhatYouToldHim() {
        show { BrainManage(listOf("my dog is called Rex", "I like green", "the spare key is with Kim", "I take the 8 bus", "no coffee after four", "Sam's birthday is in May"), {}, {}) {} }
        compose.onNodeWithText("Find something you told him").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("key spare")) }; compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("the spare key is with Kim").assertExists(); compose.onNodeWithText("I like green").assertDoesNotExist()
    }
    private val hour = 3_600_000L
    private fun chats(now: Long) = listOf(Chat(1, now - hour, listOf(Said(true, "Do I sleep better on days I walk more?"), Said(false, "You sleep more on days with more steps: about 7 h 40 min against 6 h 50 min, over 14 and 13 days.", listOf(NoteKind.Body)))),
        Chat(2, now - 26 * hour, listOf(Said(true, "What should I cook tonight?"), Said(false, "How about tacos?"))), Chat(3, now - 400 * hour, listOf(Said(true, "Tell me about owls"), Said(false, "They can turn their heads very far.")), star = true), Chat(4, now - 90 * hour, listOf(Said(true, "I had a long day"), Said(false, "Want to talk about it?"))))
    @Test fun lookingBack() {
        val now = System.currentTimeMillis(); val gone = mutableListOf<Long>(); val open = mutableListOf<Long>(); var cleared = 0
        show { ChatHistory(chats(now), true, { open += it.id }, {}, {}, { gone += it.id }, { cleared++ }, {}, {}) }; save("chat-history")
        compose.onNodeWithText("Starred").assertExists(); compose.onNodeWithText("Tell me about owls").performClick(); assertEquals(listOf(3L), open)
        compose.onNodeWithText("Find something you talked about").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("tacos")) }; compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Tell me about owls").assertDoesNotExist(); press(compose.onNodeWithContentDescription("Delete this chat")); assertEquals("asks first", 0, gone.size); press(compose.onNodeWithText("Delete")); assertEquals(listOf(2L), gone)
        press(compose.onNodeWithText("Delete them all")); assertEquals(0, cleared)
    }
    @Test fun theyAreKeptAndGoAgain() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(); ChatStore.clear(c); val a = chats(System.currentTimeMillis()); assertEquals(a, ChatStore.read(ChatStore.text(a)))
        ChatStore.add(c, 9, "hello there", "Hi!", emptyList()); ChatStore.add(c, 9, "how are you", "Great.", listOf(NoteKind.Body)); assertEquals(4, ChatStore.load(c).single().lines.size)
        ChatStore.all.value = null; assertEquals("still there after a restart", "hello there", ChatStore.load(c).single().title)
        ChatStore.setSaves(c, false); ChatStore.add(c, 10, "secret", "ok", emptyList()); assertEquals(1, ChatStore.load(c).size); ChatStore.setSaves(c, true)
        ChatStore.delete(c, 9); ChatStore.all.value = null; assertEquals(0, ChatStore.load(c).size)
    }
    @Test fun aSavedChatGoesOn() { val m = Conversation(stays = true); val x = chats(1_000_000_000L)[1]; m.resume(x, 5_000); assertEquals(2L, m.id); assertEquals(listOf("What should I cook tonight?", "How about tacos?"), m.before(6_000)); m.before(900_000); assertEquals("however long you think", 2L, m.id) }
    @Test fun whatHePickedUp() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(); val d = java.time.LocalDate.now(); PickStore.set(c, true)
        PickStore.all.value = listOf(Pick(d.minusDays(1), "Your sister is called Ana.", "my sister Ana is coming over on Saturday", 1), Pick(d.minusDays(1), "You said: \u201CI can't stand fish\u201D", "no fish please, I can't stand fish", 1), Pick(d.minusDays(3), "You are training for a half marathon.", "I'm training for a half marathon in April", 2))
        try { show { BrainManage(listOf("my dog is called Rex"), {}, {}) {} }; compose.onNodeWithText("Learn from our chats").assertExists(); compose.onNodeWithText("Your sister is called Ana.").assertExists(); compose.onAllNodes(androidx.compose.ui.test.hasScrollAction()).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 0f) }; compose.mainClock.advanceTimeBy(800); save("chat-picks") } finally { PickStore.all.value = null; PickStore.set(c, false) }
    }
    @Test fun whatYouOftenAskIsThere() {
        val now = System.currentTimeMillis(); val said = ArrayList<String>(); ChatStore.all.value = (1L..3L).map { d -> Chat(d, now - d * 86_400_000L, listOf(Said(true, "do I need to leave early tomorrow?"), Said(false, "Nothing before nine."))) }
        try { show { ChatPage(emptyList(), null, "", { said += it }, {}, {}, {}, {}) }; compose.onNodeWithText("You often ask this around now").assertIsDisplayed(); save("chat-often")
            compose.onNodeWithText("Do I need to leave early tomorrow?").performClick(); assertEquals(listOf("Do I need to leave early tomorrow?"), said) } finally { ChatStore.all.value = null }
    }
}
