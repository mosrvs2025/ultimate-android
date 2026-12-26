package app.ultimate.keys

import app.ultimate.core.orSay
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.ask.AskRow
import app.ultimate.launcher.LauncherRepo
import app.ultimate.voice.VoiceEar
import app.ultimate.voice.VoiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The words, read once and kept while the app lives. */
object KeyBooks {
    @Volatile var book: WordBook? = null; private set
    @Synchronized fun load(c: Context): WordBook? {
        book?.let { return it }
        return runCatching { WordBook.read(c.assets.open("keys/words_en.txt").bufferedReader()).also { b -> c.assets.open("keys/words_more.txt").bufferedReader().useLines { l -> l.forEach { val s = it.lastIndexOf(' '); if (s > 0) b.put(it.substring(0, s), it.substring(s + 1).toInt()) } }; KeyStore.learned(c).sureWords().forEach { w -> b.put(w, 95) }; book = b } }.getOrNull()
    }
}

/**
 * The keyboard, in every app. What you type goes to that app and nowhere else: nothing here is stored but the words you use (see [Learned]),
 * and nothing is sent. The helper lives on it: touch him, say or type what you want, and it is done without leaving the app.
 */
class KeysService : InputMethodService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); private val main = Handler(Looper.getMainLooper())
    private val sounds by lazy { KeySounds(this) }; private val learned by lazy { KeyStore.learned(this) }
    private var view: KeysView? = null; private var box: FrameLayout? = null; private var panel: KeysPanel? = null
    internal val typist by lazy { Typist({ currentInputConnection }, { KeyBooks.book }, { learned }, { KeyStore.flow(this).value }, { view?.map ?: LetterMap.Qwerty }) }
    private var shiftAt = 0L; private var below = 0
    /** What is being asked of the helper, while it isn't meant for the app. */
    private var asking: StringBuilder? = null; private var work: Job? = null; private var rows: List<AskRow> = emptyList(); private var answered: List<Offer> = emptyList()
    private var ear: VoiceEar? = null; private var again = 0
    private val helper by lazy { VoiceHelper(application as UltimateApp, LauncherRepo.shared(this)) }

    override fun onCreate() {
        super.onCreate(); scope.launch { withContext(Dispatchers.IO) { KeyBooks.load(this@KeysService); learned }; refresh() }
        scope.launch { KeyStore.flow(this@KeysService).collect { wear() } }
    }
    override fun onDestroy() { hush(); scope.cancel(); learned.save(); sounds.close(); super.onDestroy() }
    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        val v = KeysView(this); v.on = told; view = v; panel = null
        val b = FrameLayout(this).apply { addView(v, FrameLayout.LayoutParams(-1, -2)) }; box = b
        b.setOnApplyWindowInsetsListener { _, i -> below = if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars()).bottom else @Suppress("DEPRECATION") i.systemWindowInsetBottom; v.lift(below); i }
        wear(); return b
    }
    private fun wear() {
        val s = KeyStore.flow(this).value; val v = view ?: return; v.wear(s); sounds.wear(s.sound); shut()
        window?.window?.let { w -> runCatching { @Suppress("DEPRECATION") w.navigationBarColor = v.paint.back2 or (255 shl 24); if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false; if (Build.VERSION.SDK_INT >= 30) w.insetsController?.setSystemBarsAppearance(if (v.paint.light) WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0, WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS) } }
    }

    override fun onStartInput(e: EditorInfo, restarting: Boolean) { super.onStartInput(e, restarting); typist.start(e) }
    override fun onStartInputView(e: EditorInfo, restarting: Boolean) {
        super.onStartInputView(e, restarting); typist.start(e)
        // Some apps start over after every message: whatever is open on the board stays open then.
        if (restarting && typist.place == view?.place) { view?.enterLabel = label(e); refresh(); return }
        stopAsking(); shut(); wear()
        view?.apply { place = typist.place; secret = typist.secret; page = if (typist.place == Place.Digits) Page.Digits else Page.Letters; shift = 0; buddy = if (typist.secret) Buddy.Hiding else Buddy.Calm; enterLabel = label(e) }
        refresh()
    }
    override fun onFinishInputView(finishing: Boolean) { hush(); stopAsking(); typist.leave(); shut(); super.onFinishInputView(finishing); scope.launch(Dispatchers.IO) { learned.save() } }
    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, from: Int, to: Int) { super.onUpdateSelection(oldStart, oldEnd, start, end, from, to); if (ear == null) typist.moved(start, end, to); refresh() }

    private fun label(e: EditorInfo): String? {
        e.actionLabel?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        if (e.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        return when (e.imeOptions and EditorInfo.IME_MASK_ACTION) { EditorInfo.IME_ACTION_SEARCH -> "Search"; EditorInfo.IME_ACTION_SEND -> "Send"; EditorInfo.IME_ACTION_GO -> "Go"; EditorInfo.IME_ACTION_NEXT -> "Next"; EditorInfo.IME_ACTION_DONE -> "Done"; else -> null }
    }
    private fun refresh() {
        val v = view ?: return
        if (v.shift != 2 && System.currentTimeMillis() - shiftAt > 400) { val up = asking == null && typist.caps(); if (up) v.shift = 1 else if (v.shift == 1 && autoShift) v.shift = 0; autoShift = up }
        v.offers = if (asking != null) emptyList() else answered.ifEmpty { typist.offers() }
    }
    private var autoShift = false
    private fun shut() { panel?.let { box?.removeView(it) }; panel = null }

    private val told = object : KeysView.Told {
        override fun down(k: Key?) { val s = KeyStore.flow(this@KeysService).value; sounds.buzz(s.buzz); val v = view; if (k != null) sounds.play(k, v?.keys?.firstOrNull { it.key.id == k.id }?.let { it.cx / v.width } ?: 0.5f) }
        override fun key(k: Key, tap: Tap?) { answered = emptyList(); press(k, tap) }
        override fun held(k: Key, text: String) { answered = emptyList(); asking?.let { it.append(text); hearing(); return }; if (text.length == 1 && text[0].isLetter()) typist.letter(text[0], Tap(k.out.firstOrNull() ?: 'a', 0f, 0f).let { null }) else typist.sign(text); used() }
        override fun swiped(line: List<FloatArray>): Boolean {
            val v = view ?: return false; answered = emptyList()
            asking?.let { a -> val w = KeyBooks.book?.swiped(line, v.map)?.firstOrNull()?.word ?: return false; if (a.isNotEmpty() && !a.endsWith(" ")) a.append(' '); a.append(w); hearing(); return true }
            val ok = typist.swipe(line, v.shift == 1, v.shift == 2); used(); return ok
        }
        override fun offer(o: Offer) = when (o.kind) {
            OfferKind.Answer -> { answered = emptyList(); typist.leave(); currentInputConnection?.commitText(o.text, 1); refresh() }
            OfferKind.Choice -> { val r = rows.firstOrNull { it.title == o.text }; answered = emptyList(); refresh(); r?.run?.invoke() ?: Unit }
            else -> { typist.pick(o); used() }
        }
        override fun tool(t: KeyTool) = use(t)
        override fun cursor(by: Int) { if (asking == null) { sounds.buzz(1); typist.cursor(by) } }
        override fun wordGone() { asking?.let { a -> val s = a.trimEnd().toString(); a.setLength(0); a.append(s.dropLastWhile { it != ' ' }); hearing(); return }; typist.deleteWord(); refresh() }
    }
    private fun used() { view?.let { if (it.shift == 1) it.shift = 0 }; shiftAt = 0; refresh() }

    private fun press(k: Key, tap: Tap?) {
        val v = view ?: return
        when (k.act) {
            Act.Shift -> { val now = System.currentTimeMillis(); v.shift = when { v.shift == 1 && now - shiftAt < 400 -> 2; v.shift == 0 -> 1; else -> 0 }; shiftAt = now; autoShift = false; return }
            Act.Symbols -> { v.page = Page.Symbols; return }; Act.More -> { v.page = Page.More; return }; Act.Letters, Act.Digits -> { v.page = Page.Letters; return }
            Act.Emoji -> return use(KeyTool.Emoji)
            else -> Unit
        }
        val a = asking
        if (a != null) { when (k.act) { Act.Delete -> if (a.isNotEmpty()) a.setLength(a.length - 1) else return stopAsking(); Act.Enter -> return doIt(listOf(a.toString())); Act.Space -> a.append(' '); else -> a.append(if (v.shift > 0) k.out.uppercase() else k.out) }; if (v.shift == 1) v.shift = 0; return hearing() }
        when (k.act) {
            Act.Delete -> { typist.delete(); refresh() }
            Act.Enter -> { typist.enter(currentInputEditorInfo); used() }
            // A space after a sign means words again.
            Act.Space -> { typist.space(); if (v.page == Page.Symbols || v.page == Page.More) v.page = Page.Letters; used() }
            else -> { if (k.isLetter) typist.letter(if (v.shift > 0) k.out[0].uppercaseChar() else k.out[0], tap) else typist.sign(k.out); used() }
        }
    }

    private fun use(t: KeyTool) {
        // A guest types; what you copied and what the helper knows stay yours.
        if (t in setOf(KeyTool.Clips, KeyTool.Buddy, KeyTool.Voice, KeyTool.Look) && app.ultimate.launcher.People.guest(this)) return
        when (t) {
            KeyTool.Emoji -> { typist.leave(); open { it.emoji() } }
            KeyTool.Clips -> { typist.leave(); val c = (application as UltimateApp).clips; runCatching { c.captureNow("Keyboard") }; open { p -> fun show() { p.clips(c.clips.value) { x -> c.pin(x.id, !x.pinned); show() } }; show() } }
            KeyTool.Voice -> listen()
            KeyTool.Look -> page()
            KeyTool.Other -> { typist.leave(); runCatching { getSystemService(InputMethodManager::class.java).showInputMethodPicker() } }
            KeyTool.Buddy -> if (asking != null || ear != null) { hush(); stopAsking() } else if (!typist.secret) { typist.leave(); shut(); answered = emptyList(); asking = StringBuilder(); view?.apply { buddy = Buddy.Listening; level = 0.2f; shift = 0; if (page == Page.Digits) page = Page.Letters }; hearing(); refresh() }
        }
    }
    private fun open(fill: (KeysPanel) -> Unit) {
        val v = view ?: return; val b = box ?: return; shut()
        val p = KeysPanel(this, v.paint, below, { s -> told.down(null); asking?.let { it.append(s); hearing() } ?: run { typist.sign(s); refresh() } }, { told.down(null); if (asking == null) { typist.delete(); refresh() } }, { shut(); refresh() }); fill(p)
        val top = (KeysView.STRIP * resources.displayMetrics.density).toInt(); b.addView(p, FrameLayout.LayoutParams(-1, v.height - top).apply { topMargin = top }); panel = p
    }
    private fun page() { requestHideSelf(0); runCatching { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_TOOL, "keys")) }.orSay(this) }

    // ---- asking the helper

    private fun hearing() { val a = asking ?: return; view?.line = if (a.isEmpty()) "Tell me: timer 10, torch on, play Suno…" else a.toString() + "▏" }
    private fun stopAsking() { work?.cancel(); asking = null; answered = emptyList(); view?.apply { line = null; enterLabel = currentInputEditorInfo?.let(::label); if (buddy == Buddy.Listening) buddy = if (secret) Buddy.Hiding else Buddy.Calm }; refresh() }
    private fun doIt(all: List<String>) {
        if (all.all { it.isBlank() }) return stopAsking()
        view?.line = "…"; work?.cancel()
        work = scope.launch {
            helper.look(); val r = runCatching { helper.run(helper.understand(all)) }.getOrNull(); asking = null; val v = view ?: return@launch; v.line = null; v.buddy = if (r?.done == true) Buddy.Proud else Buddy.Calm; rows = r?.rows.orEmpty()
            // One line of what came of it. Touching it writes it into what you were typing.
            val say = when { r == null -> "I couldn't do that"; r.need != null -> r.title + ". Open me to allow it"; else -> listOf(r.title, r.detail.substringBefore('\n')).filter { it.isNotBlank() }.joinToString(": ") }
            answered = if (say.isBlank()) emptyList() else listOf(Offer(say, OfferKind.Answer, true)) + rows.take(if (say.length > 26) 1 else 2).map { Offer(it.title, OfferKind.Choice) }
            refresh(); if (r?.done == true) main.postDelayed({ if (answered.firstOrNull()?.text == say) { answered = emptyList(); refresh() } }, 3_500)
            r?.act?.let { act -> main.postDelayed({ act() }, 350) }
        }
    }

    // ---- talking instead of typing

    private fun listen() {
        if (ear != null) return hush()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return page()
        val forHelper = asking != null; if (!forHelper) typist.leave(); shut(); val v = view ?: return; val cap = typist.caps()
        v.buddy = Buddy.Listening; v.line = "Listening…"
        ear = VoiceEar(this, { v.level = it }, { s -> if (forHelper) v.line = s else { v.line = "Listening…"; typist.saying(dress(s, cap), false) } }) { r ->
            ear = null; v.level = 0f; if (v.buddy == Buddy.Listening) v.buddy = Buddy.Calm; v.line = null
            when (r) {
                is VoiceEar.Result.Heard -> { again = 0; if (forHelper) doIt(r.all) else { typist.saying(dress(r.text, cap), true); refresh() } }
                VoiceEar.Result.Again -> if (again++ == 0) listen() else say("This phone couldn't make out the words")
                VoiceEar.Result.Nothing -> say("I didn't hear anything")
                is VoiceEar.Result.Failed -> say(r.why)
            }
        }.also { it.start(getSharedPreferences("voice", MODE_PRIVATE).getBoolean("typing", false)) }
    }
    private fun dress(s: String, cap: Boolean) = if (cap) s.replaceFirstChar { it.uppercaseChar() } else s
    private fun say(s: String) { view?.line = s; main.postDelayed({ if (view?.line == s) { view?.line = null; if (asking != null) hearing(); refresh() } }, 2_600) }
    private fun hush() { ear?.let { it.cancel(); currentInputConnection?.finishComposingText() }; ear = null; view?.apply { level = 0f; if (asking == null) line = null; if (buddy == Buddy.Listening && asking == null) buddy = Buddy.Calm } }
}
