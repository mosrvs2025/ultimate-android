package app.ultimate

import android.content.Intent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.ultimate.core.UltimateTheme
import app.ultimate.home.AboutScreen
import app.ultimate.home.Changelog
import app.ultimate.home.NewsSeen
import app.ultimate.home.NewsState
import app.ultimate.home.TryIt
import app.ultimate.launcher.HomeActivity
import app.ultimate.launcher.SettingsPage
import app.ultimate.launcher.SettingsTags
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** What's new, behind the version number: this version, a way to try each thing, and every version before. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h824dp-night-xxhdpi")
class NewsTest {
    @get:Rule val compose = createComposeRule()
    private val me get() = ApplicationProvider.getApplicationContext<UltimateApp>()
    private val plus get() = BuildConfig.FLAVOR == "ultimateplus"
    private fun save(name: String) { if (plus) System.getProperty("screenshots.dir")?.let(::File)?.let { compose.onRoot().captureRoboImage(it.apply { mkdirs() }.resolve("$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record, recordOptions = RoborazziOptions.RecordOptions(0.5))) } }
    private fun settle() { repeat(12) { compose.mainClock.advanceTimeByFrame() }; compose.mainClock.advanceTimeBy(700); compose.waitForIdle() }
    private fun page(last: String?) {
        me.getSharedPreferences("whats_new", 0).edit().putString("seen", last).commit(); compose.mainClock.autoAdvance = false
        compose.setContent { UltimateTheme { AboutScreen(me) {} } }; compose.mainClock.advanceTimeBy(1_500); settle()
    }
    private val list get() = compose.onNode(hasScrollAction() and hasTestTag(SettingsTags.PAGE))
    /** The clock is stopped here, and performScrollToNode waits for a scroll that would then never end. So this scrolls and moves the clock itself, from the top down. */
    private fun to(m: SemanticsMatcher) {
        fun at() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        fun by(px: Float) { list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, px) }; settle() }
        fun seen() = compose.onAllNodes(m).fetchSemanticsNodes().any { val b = it.boundsInRoot; b.height > 0f && b.top >= 0f && b.bottom <= compose.onRoot().fetchSemanticsNode().boundsInRoot.bottom }
        if (seen()) return
        var n = 0; while (at() > 0f && n++ < 40) by(-6_000f)
        n = 0; while (!seen()) { val was = at(); assertTrue("not on the page: ${m.description}", n++ < 80); by(700f); assertTrue("reached the end without: ${m.description}", seen() || at() != was) }
    }

    @Test fun everyNoteOfTheNewVersionsSaysWhereToTryIt() {
        val newest = Changelog.entries.first(); assertNotNull("a new version needs its links", TryIt.links[newest.version])
        for ((v, l) in TryIt.links) assertEquals(v, Changelog.entries.single { it.version == v }.notes.size, l.size)
        if (!plus) return
        val tools = me.tools.mapTo(HashSet()) { it.id }; val pages = SettingsPage.entries.toList(); val fresh = app.ultimate.orb.Fresh.all.mapTo(HashSet()) { it.id }
        for ((v, l) in TryIt.links) l.mapNotNull(TryIt::parse).forEach { assertTrue("$v ${it.to}", TryIt.can(it, tools, pages, true)); if (it.fresh != null) assertTrue(it.fresh!!, it.fresh in fresh) }
    }

    @Test fun aButtonThatGoesNowhereIsNotShown() {
        val none = emptySet<String>(); val g = { s: String -> TryIt.parse(s)!! }
        assertFalse(TryIt.can(g("studio"), none, emptyList(), true)); assertFalse(TryIt.can(g("home|x"), none, emptyList(), false)); assertFalse(TryIt.can(g("alfie|x"), none, emptyList(), true)); assertFalse(TryIt.can(g("set:Updates"), none, emptyList(), true))
        assertEquals(TryIt.Go("home", "Slide it", "dig"), TryIt.parse("home#dig|Slide it")); assertEquals(null, TryIt.parse(""))
    }

    @Test fun everythingSinceYouLastLookedIsNewAndTheRestIsHistory() {
        val e = Changelog.entries; val s = NewsState(e[3].version); assertEquals(e.take(3), s.news); assertEquals(e.drop(3), s.older); assertEquals(NewsState.FEW, s.shown().size)
        assertEquals(e.take(1), NewsState(BuildConfig.VERSION_NAME).news); assertEquals(e.take(1), NewsState(null).news)
        s.all = true; assertEquals(e.size - 3, s.shown().size); s.words = "fireflies"; assertTrue(s.shown().all { v -> v.notes.any { it.contains("fireflies", true) } }); s.words = "1.27"; assertEquals(setOf("1.27.0", "1.27.1"), s.shown().map { it.version }.toSet())
    }

    @Test fun theVersionPageHasTheNewsAndTakesYouThere() {
        // The newest note that is tried on home, whichever version that is: past the newest five, its version is folded in the history.
        fun home(v: Changelog.Entry) = v.notes.zip(TryIt.of(v)).any { (_, g) -> g?.to == "home" && g.hint != null }
        val at = Changelog.entries.indexOfFirst { home(it) }
        val (note, hint) = Changelog.entries.firstNotNullOf { v -> v.notes.zip(TryIt.of(v)).firstOrNull { (_, g) -> g?.to == "home" && g.hint != null }?.let { (n, g) -> n to g!!.hint } }
        page(Changelog.entries[5].version); compose.onNodeWithText("Version ${BuildConfig.VERSION_NAME}").assertIsDisplayed(); compose.onNodeWithText("New in ${BuildConfig.VERSION_NAME}").assertIsDisplayed(); save("news")
        assertFalse("looked at now", NewsSeen.waiting(me))
        if (!plus) return
        compose.onNodeWithText("Try it with me").assertIsDisplayed()
        // Further back than the few listed first: ask for all of them, as you would.
        if (at >= 5 + NewsState.FEW) { to(hasText("earlier versions", substring = true)); compose.onNodeWithText("earlier versions", substring = true).performClick(); settle() }
        if (at >= 5) { val row = hasText(Changelog.entries[at].version) and hasClickAction(); to(row); compose.onNode(row).performClick(); settle() }
        to(hasContentDescription("Try it: ${note.substringBefore(". ").trimEnd('.')}", substring = true)); save("news-try")
        compose.onNodeWithContentDescription("Try it: ${note.substringBefore(". ").trimEnd('.')}", substring = true).performClick(); settle()
        var i: Intent? = shadowOf(me).nextStartedActivity; while (i != null && i.component?.className != HomeActivity::class.java.name) i = shadowOf(me).nextStartedActivity
        assertNotNull("it goes home", i); assertEquals(hint, org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    @Test fun theHistoryOpensAndIsSearched() {
        page(BuildConfig.VERSION_NAME); val old = Changelog.entries[2]
        to(hasText(old.version)); compose.onNodeWithText(old.version).performClick(); settle(); to(hasText(old.notes[1])); compose.onNodeWithText(old.notes[1]).assertExists(); save("news-history")
        to(hasText("earlier versions", substring = true)); compose.onNodeWithText("earlier versions", substring = true).performClick(); settle()
        to(hasText("Before this")); compose.onNode(hasSetTextAction()).performTextReplacement("rules undo"); settle(); to(hasText("1.29.0")); save("news-search")
        compose.onNodeWithText("Rules: when something happens, do something, and undo it afterwards.").assertExists()
    }
}
