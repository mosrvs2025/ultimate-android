package app.ultimate.shots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.clips.Clip
import app.ultimate.core.UltimateTheme
import app.ultimate.keys.*
import app.ultimate.launcher.Accent
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The keyboard in every look. Renderings, not photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = UltimateApp::class, qualifiers = "w384dp-h900dp-notnight-xhdpi")
class KeysShotsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val c: Context get() = ApplicationProvider.getApplicationContext()
    private fun file(n: String) = File(System.getProperty("shots.dir") ?: "../docs/screenshots", "$n.png")
    private fun save(n: String) = compose.onRoot().captureRoboImage(file(n), RoborazziOptions(taskType = RoborazziTaskType.Record))

    private fun board(s: KeySettings, w: Int = 768, f: KeysView.() -> Unit = {}): KeysView = KeysView(c).apply { still = true; wear(s); fit(this, w); f() }
    private fun fit(v: View, w: Int) { v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), 0); v.layout(0, 0, v.measuredWidth, v.measuredHeight) }
    private fun draw(v: View): Bitmap = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
    private fun sheet(name: String, across: Int, all: List<Bitmap>) { val g = 16; val w = all[0].width; val rows = all.chunked(across); val b = Bitmap.createBitmap((w + g) * across + g, rows.sumOf { r -> r.maxOf { it.height } + g } + g, Bitmap.Config.ARGB_8888); val k = Canvas(b); k.drawColor(0xFF6A7380.toInt()); var y = g; rows.forEach { r -> r.forEachIndexed { i, x -> k.drawBitmap(x, (g + i * (w + g)).toFloat(), y.toFloat(), null) }; y += r.maxOf { it.height } + g }; file(name).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun KeysView.press(id: String) { val k = keys.first { it.key.id == id }; val t = android.os.SystemClock.uptimeMillis(); onTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, k.cx, k.cy, 0)) }
    private val words = listOf(Offer("teh", OfferKind.Typed), Offer("the", OfferKind.Word, true), Offer("there", OfferKind.Word))

    @Test fun everyLook() { sheet("keys-looks", 2, KeyLook.entries.map { l -> draw(board(KeySettings(home = false, look = l, accent = if (l == KeyLook.Caps) Accent.Sunset else if (l == KeyLook.Jelly) Accent.Rose else Accent.Aurora)) { offers = words; press("h") }) } + draw(board(KeySettings(home = false, look = KeyLook.Glass, back = KeyBack.Light)) { offers = words; shift = 1 })) }
    @Test fun moods() {
        val s = KeySettings(home = false); sheet("keys-moods", 2, listOf(
            draw(board(s)), draw(board(s) { buddy = Buddy.Hiding; secret = true; place = Place.Secret }), draw(board(s) { buddy = Buddy.Listening; level = 0.7f; line = "timer 10▏" }),
            draw(board(s) { buddy = Buddy.Proud; offers = listOf(Offer("Timer set: 10 minutes", OfferKind.Answer, true)) }), draw(board(s) { page = Page.Symbols }), draw(board(s) { page = Page.Digits; place = Place.Digits }),
            draw(board(s.copy(numbers = true, side = KeySide.Right))), draw(board(s.tweak("q") { it.copy(width = 1.8f, color = 0xFFFF9F43.toInt(), hold = "On my way!") }.tweak("m") { it.copy(color = 0xFF9B5DE5.toInt()) }) { editing = true; chosen = "q" })))
    }
    @Test fun swipeAndSplit() {
        val v = board(KeySettings(home = false, look = KeyLook.Honey)); val t = android.os.SystemClock.uptimeMillis(); val p = "helo".map { ch -> v.keys.first { it.key.id == ch.toString() } }; v.press("h")
        p.zipWithNext().forEach { (a, b) -> for (i in 1..12) v.onTouchEvent(MotionEvent.obtain(t, t + i, MotionEvent.ACTION_MOVE, a.cx + (b.cx - a.cx) * i / 12, a.cy + (b.cy - a.cy) * i / 12, 0)) }
        sheet("keys-swipe", 1, listOf(draw(v))); sheet("keys-split", 1, listOf(draw(board(KeySettings(home = false, side = KeySide.Split, look = KeyLook.Caps), 1700) { offers = words })))
        val h = board(KeySettings(home = false)); h.press("e"); org.robolectric.shadows.ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS); sheet("keys-hold", 1, listOf(draw(h)))
    }
    @Test fun panels() {
        val s = KeySettings(home = false); fun panel(f: KeysPanel.() -> Unit): Bitmap { val v = board(s); val b = FrameLayout(c); b.addView(v, FrameLayout.LayoutParams(-1, -2)); val p = KeysPanel(c, v.paint, 0, {}, {}, {}); p.f(); b.addView(p, FrameLayout.LayoutParams(-1, v.height - 92).apply { topMargin = 92 }); fit(b, 768); return draw(b) }
        sheet("keys-panels", 2, listOf(panel { emoji(1) }, panel { clips(listOf(Clip(1, "Pick up the parcel before six", 1, true, "x"), Clip(2, "https://example.com/a-page-worth-keeping", 2, false, "x"), Clip(3, "On my way", 3, false, "x"))) {} }))
    }

    @Test fun itsPage() {
        compose.mainClock.autoAdvance = false; KeyStore.set(c, KeySettings(home = false)); compose.setContent { UltimateTheme { KeysPage({}, KeysReady.InUse) } }
        compose.mainClock.advanceTimeBy(800); save("keys-page"); compose.onNodeWithText("Keys").performClick(); compose.mainClock.advanceTimeBy(800); fun find(x: android.view.View): KeysView? = (x as? KeysView) ?: (x as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val b = find(compose.activity.window.decorView)!!; val q = b.keys.first { it.key.id == "q" }; println("DIAG editing=${b.editing} size=${b.width}x${b.height} attached=${b.isAttachedToWindow} q=${q.cx},${q.cy}")
        compose.onNodeWithContentDescription("Your keyboard").performTouchInput { println("DIAG node ${width}x$height"); click(androidx.compose.ui.geometry.Offset(q.cx, q.cy)) }; println("DIAG chosen=${b.chosen}"); compose.mainClock.advanceTimeBy(600); println("DIAG after=${b.chosen}")
        if (b.chosen == null) { val t = android.os.SystemClock.uptimeMillis(); val m = android.view.MotionEvent.obtain(t, t, 0, q.cx, q.cy, 0); compose.runOnUiThread { println("DIAG direct=${b.dispatchTouchEvent(m)} ${b.chosen}") }; compose.mainClock.advanceTimeBy(600) }
        compose.onNodeWithText("Holding it types").assertExists(); save("keys-page-keys"); compose.onNodeWithText("Shape").performClick(); compose.mainClock.advanceTimeBy(800); save("keys-page-shape")
    }
    @Test fun setup() { compose.mainClock.autoAdvance = false; compose.setContent { UltimateTheme { KeysPage({}, KeysReady.Off) } }; compose.mainClock.advanceTimeBy(600); compose.onNodeWithText("Switch it on").assertExists(); save("keys-setup") }

    /** The whole service: made, shown on a text field, typed on, and asked for something. */
    @Test fun theServiceStartsTypesAndLetsGo() {
        KeyBooks.load(c); val ctl = org.robolectric.Robolectric.buildService(KeysService::class.java).create(); val k = ctl.get()
        val v = k.onCreateInputView(); fit(v, 768); val e = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT; imeOptions = EditorInfo.IME_ACTION_SEARCH }
        k.onStartInput(e, false); k.onStartInputView(e, false); val b = (v as FrameLayout).getChildAt(0) as KeysView; fit(v, 768); assertEquals("Search", b.enterLabel); assertTrue(KeyBooks.book!!.size > 60_000)
        fun tap(id: String) { val q = b.keys.first { it.key.id == id }; b.on.down(q.key); b.on.key(q.key, null) }
        // Nothing to type into yet: no key may bring it down.
        listOf("a", "space", "del", "dot", "shift", "sym").forEach(::tap); b.page = Page.Letters
        b.on.tool(KeyTool.Buddy); assertEquals(Buddy.Listening, b.buddy); "help".forEach { tap(it.toString()) }; assertEquals("help▏", b.line); b.on.key(Key("enter", "", Act.Enter), null)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(300, java.util.concurrent.TimeUnit.MILLISECONDS); assertEquals(null, b.line); assertEquals("Try asking", b.offers.first().text)
        k.onStartInputView(EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }, false); assertEquals(Buddy.Hiding, b.buddy); b.on.tool(KeyTool.Buddy); assertEquals("not in a password", Buddy.Hiding, b.buddy)
        k.onFinishInputView(true); ctl.destroy()
    }
}
