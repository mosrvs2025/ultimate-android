package app.ultimate

import android.content.Context
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import app.ultimate.keys.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.Random
import java.util.concurrent.TimeUnit

/** The keyboard: what it understands, what it does to the text, and what it never keeps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h900dp-xhdpi")
class KeysTest {
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private val m = LetterMap.Qwerty
    private fun root() = listOf(File("."), File("app")).first { File(it, "src/keys/assets").exists() }

    companion object { private var one: WordBook? = null }
    private val book get() = one ?: WordBook.read(File(root(), "src/keys/assets/keys/words_en.txt").bufferedReader()).also { one = it }
    private fun taps(w: String) = w.lowercase().filter { it in 'a'..'z' }.map { Tap(it, m.x[it - 'a'], m.y[it - 'a']) }

    // ---- words

    @Test fun ordinarySlipsArePutRight() {
        mapOf("teh" to "the", "dont" to "don't", "im" to "I'm", "recieve" to "receive", "tommorow" to "tomorrow", "becuase" to "because", "whats" to "what's", "definately" to "definitely", "woudl" to "would", "wierd" to "weird").forEach { (t, w) -> assertEquals(t, w, Fixing.instead(t, book.guesses(taps(t), m), book) { false }) }
    }
    @Test fun realWordsNamesAndCodesAreLeftAlone() {
        listOf("its", "well", "were", "hello", "form", "from", "NASA", "iPhone", "abc123", "gonna").forEach { t -> assertNull(t, Fixing.instead(t, book.guesses(taps(t), m), book) { false }) }
        assertNull("one of yours", Fixing.instead("teh", book.guesses(taps("teh"), m), book) { it == "teh" })
    }
    @Test fun rudeWordsAreKnownButNeverOffered() {
        val hidden = File(root(), "src/keys/assets/keys/words_en.txt").readLines().filter { it.endsWith(" 0") }.map { it.dropLast(2) }.filter { it.length in 4..7 && it.all { c -> c in 'a'..'z' } }.take(40); assertTrue(hidden.size > 20)
        hidden.forEach { w -> assertTrue(book.knows(w)); assertFalse(book.guesses(taps(w), m).any { it.word == w }) }
    }
    /** Fingers that miss by about a third of a key, on the commonest words. */
    @Test fun sloppyTypingMostlyComesOutRight() {
        val r = Random(7); val words = common(400); var plain = 0; var ok = 0
        words.forEach { w -> val t = WordBook.letters(w).map { ch -> val x = (m.x[ch - 'a'] + r.nextGaussian() * 0.35).toFloat(); val y = (m.y[ch - 'a'] + r.nextGaussian() * 0.35).toFloat(); Tap(('a'..'z').minByOrNull { m.away(x, y, it) }!!, x, y) }
            val s = t.map { it.letter }.joinToString(""); val f = Fixing.instead(s, book.guesses(t, m), book) { false } ?: s; if (s == WordBook.letters(w)) plain++; if (WordBook.letters(f) == WordBook.letters(w)) ok++ }
        println("typing: ${plain * 100 / words.size}% as typed, ${ok * 100 / words.size}% after fixing"); assertTrue("$ok of ${words.size}", ok > words.size * 0.9)
    }
    @Test fun swipesAreRead() {
        val r = Random(3); val words = common(400).filter { w -> WordBook.letters(w).toSet().size > 1 }; var first = 0; var four = 0
        words.forEach { w -> val g = book.swiped(swipe(w, r, 0.25), m); if (g.firstOrNull()?.word == w) first++; if (g.take(4).any { it.word == w }) four++ }
        println("swipes: ${first * 100 / words.size}% first, ${four * 100 / words.size}% in four"); assertTrue("$first of ${words.size}", first > words.size * 0.85); assertTrue(four > words.size * 0.95)
    }
    private fun common(n: Int) = File(root(), "src/keys/assets/keys/words_en.txt").useLines { l -> l.map { it.substringBeforeLast(' ') }.filter { it.length >= 3 && it[0].isLowerCase() }.take(n).toList() }
    private fun swipe(w: String, r: Random, miss: Double): List<FloatArray> {
        val p = WordBook.letters(w).fold("") { s, ch -> if (s.lastOrNull() == ch) s else s + ch }.map { floatArrayOf((m.x[it - 'a'] + r.nextGaussian() * miss).toFloat(), (m.y[it - 'a'] + r.nextGaussian() * miss).toFloat()) }
        val n = (WordBook.length(p) / 0.12f).toInt() + 2; val e = WordBook.even(p, n); return List(n) { floatArrayOf(e[it * 2], e[it * 2 + 1]) }
    }
    @Test fun sumsAreAnswered() {
        assertEquals("48", Sums.answer("12*4=")); assertEquals("2.5", Sums.answer("that is 10/4=")); assertEquals("14", Sums.answer("2 + 3 x 4 =")); assertEquals("20", Sums.answer("(2+3)*4="))
        listOf("a=", "12=", "1/0=", "2+=", "x=3").forEach { assertNull(it, Sums.answer(it)) }
    }

    // ---- typing into a real text box

    private lateinit var box: EditText; private lateinit var ic: InputConnection; private lateinit var typist: Typist; private var set = KeySettings(); private lateinit var learned: Learned; private var now = 1_000L
    private fun field(type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, options: Int = 0, text: String = "") {
        box = EditText(c); box.inputType = type; box.imeOptions = options; box.setText(text); box.setSelection(text.length); val e = EditorInfo(); ic = box.onCreateInputConnection(e)!!; e.inputType = type; e.imeOptions = options
        learned = Learned(File(c.cacheDir, "words-${System.nanoTime()}.json")); typist = Typist({ ic }, { book }, { learned }, { set }, { m }, { now }); typist.start(e)
    }
    private fun type(s: String) = s.forEach { ch -> now += 300; when { ch == ' ' -> typist.space(); ch.lowercaseChar() in 'a'..'z' -> typist.letter(ch, taps(ch.toString())[0]); else -> typist.sign(ch.toString()) } }
    private val text get() = box.text.toString()

    @Before fun clean() { set = KeySettings() }

    @Test fun wordsAreFixedOnSpaceAndAnUndoIsRemembered() {
        field(); type("teh "); assertEquals("the ", text)
        typist.delete(); assertEquals("teh ", text)
        type("teh "); assertEquals("yours stays from now on", "teh teh ", text)
    }
    @Test fun fixingAlsoHappensBeforeASignAndCapitalsStay() { field(); type("Teh, dont!"); assertEquals("The, don't!", text) }
    @Test fun twoSpacesMakeAFullStopAndASignClosesUp() {
        field(); type("hello  "); assertEquals("hello. ", text); type("wel"); typist.pick(Offer("well", OfferKind.Word)); assertEquals("hello. well ", text); type("."); assertEquals("hello. well. ", text)
    }
    @Test fun theStripShowsWhatSpaceWillWrite() {
        field(); type("teh"); val o = typist.offers(); assertEquals("the", o.first { it.main }.text); assertTrue(o.any { it.kind == OfferKind.Typed && it.text == "teh" })
        typist.pick(o.first { it.kind == OfferKind.Typed }); assertEquals("teh ", text); assertTrue(learned.mine("teh"))
    }
    @Test fun aSwipeWritesAWordAndTheNextSpacesItself() {
        field(); assertTrue(typist.swipe(swipe("hello", Random(1), 0.05), true, false)); assertEquals("Hello", text)
        assertTrue(typist.swipe(swipe("world", Random(1), 0.05), false, false)); assertEquals("Hello world", text)
        typist.delete(); assertEquals("Hello ", text)
    }
    @Test fun deletingTakesWholeEmojiAndWholeWords() {
        field(text = "hi 👨‍👩‍👧"); typist.delete(); assertEquals("hi ", text); field(text = "one two three"); typist.deleteWord(); assertEquals("one two ", text); typist.deleteWord(); assertEquals("one ", text)
        field(text = "ok 👍🏽"); typist.delete(); assertEquals("ok ", text)
    }
    @Test fun passwordsAreLeftAloneAndNeverLearned() {
        field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD); repeat(4) { type("teh ") }; assertEquals("teh teh teh teh ", text); assertTrue(typist.offers().isEmpty()); assertTrue(typist.secret); assertEquals(0, learned.count); assertFalse(learned.dirty)
    }
    @Test fun privateBrowsingIsNeverLearned() { field(options = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING); repeat(5) { type("zorblax ") }; assertFalse(learned.dirty); assertEquals("zorblax zorblax zorblax zorblax zorblax ", text) }
    @Test fun webAddressesAreNotFixed() { field(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI); type("teh"); typist.space(); assertEquals("teh ", text) }
    @Test fun whatUsuallyFollowsIsOffered() { field(); repeat(3) { type("good night "); }; type("good "); assertTrue(typist.offers().toString(), typist.offers().any { it.kind == OfferKind.Next && it.text == "night" }) }
    @Test fun theCursorMovedAwayLeavesTheWordAsItIs() { field(); type("teh"); now += 1_000; typist.moved(0, 0, 3); assertFalse(typist.writing); assertEquals("teh", text) }
    @Test fun theFirstLetterIsACapital() { field(); assertTrue(typist.caps()); type("hi. "); assertTrue(typist.caps()); type("yes "); assertFalse(typist.caps()) }

    @Test fun learnedWordsSurviveARestartAndCanBeForgotten() {
        val f = File(c.cacheDir, "w.json"); f.delete(); Learned(f).apply { repeat(3) { used("Zorblax", "the") }; used("12ab", null); save() }
        val b = Learned(f); assertTrue(b.mine("Zorblax")); assertEquals(listOf("Zorblax"), b.next("the")); assertFalse(f.readText().contains("12ab")); b.forgetAll(); assertFalse(f.exists()); assertEquals(0, Learned(f).count)
    }

    // ---- the board

    private class Heard : KeysView.Told { val out = ArrayList<String>(); override fun key(k: Key, tap: Tap?) { out += k.out.ifEmpty { k.act.name } }; override fun held(k: Key, text: String) { out += "hold:$text" }; override fun swiped(line: List<FloatArray>): Boolean { out += "swipe"; return true }; override fun cursor(by: Int) { out += if (by > 0) ">" else "<" }; override fun wordGone() { out += "word" }; override fun offer(o: Offer) { out += "offer:${o.text}" }; override fun tool(t: KeyTool) { out += t.name } }
    private val heard = Heard()
    private fun board(s: KeySettings = KeySettings(home = false), wide: Int = 768): KeysView = KeysView(c).apply { on = heard; wear(s); measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), 0); layout(0, 0, measuredWidth, measuredHeight) }
    private fun KeysView.go(vararg p: Pair<Float, Float>, wait: Long = 0) { var t = SystemClock.uptimeMillis(); val d = t; fun ev(a: Int, q: Pair<Float, Float>) { val e = MotionEvent.obtain(d, t, a, q.first, q.second, 0); onTouchEvent(e); e.recycle() }
        ev(MotionEvent.ACTION_DOWN, p[0]); if (wait > 0) ShadowLooper.idleMainLooper(wait, TimeUnit.MILLISECONDS); p.drop(1).forEach { t += 10; ev(MotionEvent.ACTION_MOVE, it) }; ev(MotionEvent.ACTION_UP, p.last()) }
    private fun KeysView.key(id: String) = keys.first { it.key.id == id }.let { it.cx to it.cy }

    @Test fun everyTouchBelongsToAKey() { val v = board(); v.go(v.key("q")); v.go(v.key("del")); val a = v.keys.first { it.key.id == "a" }; v.go(2f to a.cy); assertEquals(listOf("q", "Delete", "a"), heard.out) }
    @Test fun holdingSwipingAndSliding() {
        val v = board(); v.go(v.key("a"), wait = 500); assertEquals("hold:@", heard.out.last())
        v.go(v.key("h"), v.key("e"), v.key("l"), v.key("o")); assertEquals("swipe", heard.out.last())
        heard.out.clear(); val s = v.key("space"); v.go(s, s.first + 60 to s.second); assertTrue(heard.out.toString(), heard.out.size >= 2 && heard.out.all { it == ">" })
        heard.out.clear(); val x = v.key("del"); v.go(x, x.first - 70 to x.second, x.first - 130 to x.second); assertEquals(listOf("word", "word"), heard.out)
    }
    @Test fun fastFingersKeepTheirOrder() {
        val v = board(); val a = v.key("a"); val b = v.key("l"); val t = SystemClock.uptimeMillis()
        fun two(action: Int, n: Int) { val pp = Array(2) { MotionEvent.PointerProperties().apply { id = it } }; val pc = arrayOf(a, b).map { MotionEvent.PointerCoords().apply { x = it.first; y = it.second } }.toTypedArray(); val e = MotionEvent.obtain(t, t, action, n, pp, pc, 0, 0, 1f, 1f, 0, 0, 0, 0); v.onTouchEvent(e); e.recycle() }
        two(MotionEvent.ACTION_DOWN, 1); two(MotionEvent.ACTION_POINTER_DOWN or (1 shl 8), 2); assertEquals(listOf("a"), heard.out); two(MotionEvent.ACTION_POINTER_UP or (1 shl 8), 2); two(MotionEvent.ACTION_UP, 1); assertEquals(listOf("a", "l"), heard.out)
    }
    @Test fun yourOwnKeys() {
        val s = KeySettings(home = false).tweak("q") { it.copy(width = 2f, hold = "On my way!") }.swap("a", "l"); val v = board(s)
        assertTrue(v.keys.first { it.key.id == "q" }.w > v.keys.first { it.key.id == "w" }.w * 1.9f); v.go(v.key("a")); assertEquals("l", heard.out.last()); v.go(v.key("q"), wait = 500); assertEquals("hold:On my way!", heard.out.last())
        assertEquals(s, KeySettings.of(s.json())); assertEquals(emptyMap<String, Tweak>(), KeySettings().swap("a", "l").swap("a", "l").tweaks); assertEquals(KeySettings(), KeySettings.of("broken"))
        // Every page still has a way back, a delete and an enter.
        Page.entries.forEach { p -> val acts = KeyPlan.rows(p, KeySettings(), Place.Text).flatten().map { it.act }; assertTrue("$p", Act.Delete in acts && Act.Enter in acts && (p == Page.Letters || Act.Letters in acts)) }
    }
    @Test fun aSplitBoardHasAGapAndTwoSpaceBars() {
        val v = board(KeySettings(home = false, side = KeySide.Split), 1500); assertEquals(2, v.keys.count { it.key.act == Act.Space }); val t = v.keys.first { it.key.id == "t" }; val y = v.keys.first { it.key.id == "y" }; assertTrue(y.x - (t.x + t.w) > 150); assertTrue(v.keys.all { it.x >= 0 && it.x + it.w <= 1501 })
    }
    @Test fun someoneWhoCantSeeItCanUseIt() {
        val v = board(); val names = v.parts().map { it.first }; assertTrue(names.containsAll(listOf("q", "Delete", "Shift", "Space", "Tell your helper something"))); v.parts().first { it.first == "q" }.third(); assertEquals("q", heard.out.last())
        v.secret = true; assertFalse("a password's letters aren't read out", v.parts().any { it.first == "q" })
    }

    // ---- the promise

    @Test fun nothingInTheKeyboardCanSendAnything() {
        val bad = listOf("java.net", "okhttp", "HttpURLConnection", "Socket", "FirebaseA", "Log.", "println", "WebView", "MessageClient", "sendToWatch", "DownloadManager")
        File(root(), "src/main/java/app/ultimate/keys").listFiles()!!.forEach { f -> val s = f.readText(); bad.forEach { assertFalse("${f.name}: $it", s.contains(it)) } }
    }
}
