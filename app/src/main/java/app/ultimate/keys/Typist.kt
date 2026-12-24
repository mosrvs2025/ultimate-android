package app.ultimate.keys

import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import java.text.BreakIterator

enum class OfferKind { Typed, Word, Next, Sum, Emoji, /** What the helper answered: a touch writes it. */ Answer, /** One of the choices the helper gave. */ Choice }
data class Offer(val text: String, val kind: OfferKind, /** This is what the space bar will write. */ val main: Boolean = false)

/**
 * Everything the keyboard does to the text: spelling a word, putting it right, taking that back, and offering words. It talks to the app
 * being typed in through its InputConnection and knows nothing about drawing.
 */
class Typist(private val ic: () -> InputConnection?, private val book: () -> WordBook?, private val learned: () -> Learned, private val set: () -> KeySettings, private val map: () -> LetterMap, private val clock: () -> Long = { SystemClock.uptimeMillis() }) {
    private val typed = StringBuilder(); private val taps = ArrayList<Tap>()
    /** The word on screen came from a swipe: the strip replaces it, and deleting takes all of it. */
    private var drawn: List<String> = emptyList()
    private var before: String? = null; private var guesses: List<Guess> = emptyList()
    /** The last thing put right, to be undone by a delete straight after. */
    private var fixed: Triple<String, String, String>? = null
    private var glued = false; private var spaced = false; private var editedAt = 0L; private var type = 0
    var place = Place.Text; private set
    private var quiet = false
    val writing get() = typed.isNotEmpty()
    /** Never offers, corrects or learns: a password, or a terminal. */
    val secret get() = place == Place.Secret
    private val plain get() = place == Place.Secret || place == Place.Raw || place == Place.Digits
    private val helps get() = !plain && place == Place.Text && set().suggest
    private val learns get() = !plain && !quiet && set().learn

    fun start(e: EditorInfo) {
        forgetWord(); fixed = null; glued = false; spaced = false; type = e.inputType; place = placeOf(e.inputType)
        quiet = e.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }
    private fun forgetWord() { typed.setLength(0); taps.clear(); drawn = emptyList(); guesses = emptyList() }

    fun caps(): Boolean = set().caps && place == Place.Text && !writing && (ic()?.getCursorCapsMode(if (type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT) type or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES else type) ?: 0) != 0

    private fun lastWord(): String? { val t = ic()?.getTextBeforeCursor(48, 0)?.toString() ?: return null; if (t.isEmpty() || !t.last().isWhitespace() || t.last() == '\n') return null; val s = t.trimEnd(); if (s.isEmpty() || s.last() in ".!?;:") return null; return s.takeLastWhile { it.isLetter() || it == '\'' }.takeIf { it.isNotEmpty() } }

    /** One letter, and where the finger was. */
    fun letter(c: Char, tap: Tap?) {
        val i = ic() ?: return; editedAt = clock(); fixed = null; spaced = false
        if (plain || !helps) { i.commitText(c.toString(), 1); glued = false; return }
        if (drawn.isNotEmpty()) { commit(typed.toString(), " "); }
        if (typed.isEmpty()) before = lastWord()
        glued = false
        typed.append(c); if (tap != null && c.lowercaseChar() in 'a'..'z') taps.add(tap)
        i.setComposingText(typed, 1); look()
    }
    private fun look() { guesses = if (taps.isEmpty()) emptyList() else book()?.guesses(taps, map()) { learned().bonus(it, before) }.orEmpty() }

    /** Signs, digits, emoji, pasted text. An ending sign closes up to the word before it. */
    fun sign(s: String) {
        val i = ic() ?: return; editedAt = clock()
        if (plain || !helps) { i.commitText(s, 1); return }
        if (s == "'" && writing && drawn.isEmpty()) { typed.append('\''); i.setComposingText(typed, 1); return }
        i.beginBatchEdit()
        val word = s.length == 1 && s[0].isDigit() || s == "@" || s == "/" || s == "_"
        if (writing) { if (word || !set().fix) commit(typed.toString(), "") else finish("") }
        val close = s.length == 1 && s[0] in ".,!?;:)" && glued
        if (close) { i.deleteSurroundingText(1, 0); i.commitText("$s ", 1) } else i.commitText(s, 1)
        glued = close; spaced = close; if (!close) spaced = false
        i.endBatchEdit()
    }

    fun space() {
        val i = ic() ?: return; val now = clock(); editedAt = now
        if (plain || !helps) { i.commitText(" ", 1); return }
        if (writing) { finish(" "); glued = false; spaced = true; return }
        fixed = null
        val t = i.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        if (spaced && t.length == 2 && t[1] == ' ' && t[0].isLetterOrDigit()) { i.beginBatchEdit(); i.deleteSurroundingText(1, 0); i.commitText(". ", 1); i.endBatchEdit(); spaced = false } else { i.commitText(" ", 1); spaced = true }
        glued = false
    }

    /** Ends the word being typed, put right if that is wanted. */
    private fun finish(end: String) {
        val t = typed.toString(); val b = book()
        val fix = if (set().fix && b != null && drawn.isEmpty()) Fixing.instead(t, guesses, b) { learned().mine(it) }?.let { Fixing.like(t, it) }?.takeIf { it != t } else null
        commit(fix ?: t, end); if (fix != null) fixed = Triple(t, fix, end)
    }
    private fun commit(w: String, end: String) {
        val i = ic() ?: return; i.commitText(w + end, 1)
        if (learns) learned().used(w.let { if (before == null && it.length > 1 && it.drop(1).none { c -> c.isUpperCase() } && book()?.knows(it.lowercase()) == true) it.lowercase() else it }, before)
        forgetWord(); before = w.takeIf { end == " " }
    }

    fun delete() {
        val i = ic() ?: return; editedAt = clock(); spaced = false
        if (place == Place.Raw) { val t = SystemClock.uptimeMillis(); i.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL, 0)); i.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL, 0)); return }
        val f = fixed; fixed = null
        if (f != null && i.getTextBeforeCursor(f.second.length + f.third.length, 0)?.toString() == f.second + f.third) {
            i.beginBatchEdit(); i.deleteSurroundingText(f.second.length + f.third.length, 0); i.commitText(f.first + f.third, 1); i.endBatchEdit()
            // You wanted it as you typed it: it is one of your words from now on.
            if (learns) learned().used(f.first, null, sure = true); return
        }
        glued = false
        if (writing) {
            if (drawn.isNotEmpty() || typed.length == 1) { forgetWord(); i.setComposingText("", 1); i.finishComposingText(); return }
            val c = typed.last(); typed.setLength(typed.length - 1); if (c.isLetter() && taps.isNotEmpty()) taps.removeAt(taps.size - 1); i.setComposingText(typed, 1); look(); return
        }
        if (!i.getSelectedText(0).isNullOrEmpty()) { i.commitText("", 1); return }
        val t = i.getTextBeforeCursor(24, 0)?.toString().orEmpty(); if (t.isEmpty()) { i.deleteSurroundingText(1, 0); return }
        i.deleteSurroundingText(lastSign(t), 0)
    }

    /** Takes the whole word before the cursor away. */
    fun deleteWord() {
        val i = ic() ?: return; editedAt = clock(); fixed = null; glued = false
        if (place == Place.Raw) return delete()
        if (writing) { forgetWord(); i.setComposingText("", 1); i.finishComposingText(); return }
        val t = i.getTextBeforeCursor(64, 0)?.toString().orEmpty(); if (t.isEmpty()) return
        val s = t.trimEnd(); val keep = s.trimEnd { it.isLetterOrDigit() || it == '\'' }.length.let { if (it == s.length && it > 0) it - lastSign(s) else it }
        i.deleteSurroundingText(t.length - keep, 0)
    }

    /** A swipe over the letters, in key widths. True when it made a word. */
    fun swipe(line: List<FloatArray>, capital: Boolean, loud: Boolean): Boolean {
        val i = ic() ?: return false; if (!helps || !set().swipe) return false; editedAt = clock()
        if (writing) { if (drawn.isNotEmpty()) commit(typed.toString(), " ") else finish(" ") }
        else { val c = i.getTextBeforeCursor(1, 0)?.toString().orEmpty(); if (c.isNotEmpty() && (c[0].isLetterOrDigit() || c[0] in ".,!?;:)")) i.commitText(" ", 1) }
        before = lastWord(); fixed = null; glued = false; spaced = false
        val g = book()?.swiped(line, map()) { learned().bonus(it, before) }.orEmpty(); if (g.isEmpty()) return false
        val w = g.map { val x = it.word; if (loud) x.uppercase() else if (capital) x.replaceFirstChar { c -> c.uppercaseChar() } else x }.distinct()
        typed.setLength(0); typed.append(w[0]); drawn = w; i.setComposingText(typed, 1); return true
    }

    /** Words being spoken: shown as they come, and written at the end. */
    fun saying(s: String, done: Boolean) { val i = ic() ?: return; editedAt = clock(); if (writing) commit(typed.toString(), " "); if (done) { val c = i.getTextBeforeCursor(1, 0)?.toString().orEmpty(); i.setComposingText("", 1); i.commitText((if (c.isNotEmpty() && !c[0].isWhitespace()) " " else "") + s + " ", 1); glued = true } else i.setComposingText(s, 1) }

    fun offers(): List<Offer> {
        if (!helps) return emptyList()
        val s = set(); val b = book()
        if (drawn.isNotEmpty()) return drawn.take(4).mapIndexed { i, w -> Offer(w, OfferKind.Word, i == 0) }.let { l -> (l.drop(1).take(1) + l.take(1) + l.drop(2)).take(3) }
        if (writing) {
            val t = typed.toString(); val fix = if (s.fix && b != null) Fixing.instead(t, guesses, b) { learned().mine(it) }?.let { Fixing.like(t, it) }?.takeIf { it != t } else null
            val main = Offer(fix ?: t, if (fix != null) OfferKind.Word else OfferKind.Typed, true)
            val rest = guesses.map { Fixing.like(t, it.word) }.filter { it != main.text && it != t }.distinct()
            val face = Emojis.of(t)
            val side = buildList { if (fix != null) add(Offer(t, OfferKind.Typed)); if (face != null) add(Offer(face, OfferKind.Emoji)); rest.forEach { add(Offer(it, OfferKind.Word)) } }
            return (side.take(1) + main + side.drop(1)).take(3)
        }
        val t = ic()?.getTextBeforeCursor(40, 0)?.toString().orEmpty()
        Sums.answer(t)?.let { return listOf(Offer(it, OfferKind.Sum, true)) }
        val w = lastWord() ?: return emptyList(); return learned().next(w).map { Offer(it, OfferKind.Next) }
    }

    fun pick(o: Offer) {
        val i = ic() ?: return; editedAt = clock(); fixed = null
        when (o.kind) {
            OfferKind.Sum -> { i.commitText(o.text, 1); glued = false }
            OfferKind.Answer, OfferKind.Choice -> Unit
            OfferKind.Emoji -> { val t = typed.toString(); commit(t, " "); i.commitText(o.text + " ", 1) }
            else -> {
                if (!writing) before = lastWord()
                val own = o.kind == OfferKind.Typed; val w = o.text; val prev = before
                commit(w, " "); if (own && learns) learned().used(w, prev, sure = true); glued = true; spaced = true
            }
        }
    }

    /** The cursor moved. If that wasn't our doing, the word is left as it is. */
    fun moved(start: Int, end: Int, composingEnd: Int) {
        if (!writing) return
        if (composingEnd == -1 && clock() - editedAt < 250) return
        if (start == end && end == composingEnd) return
        if (composingEnd != -1 && clock() - editedAt < 60) return
        leave()
    }
    /** Leaves the word being typed just as it stands. */
    fun leave() { if (writing) { ic()?.finishComposingText(); forgetWord() }; fixed = null; glued = false }

    fun cursor(by: Int) {
        leave(); val i = ic() ?: return; val code = if (by < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        // Never past either end: an arrow key there would jump to another field.
        val near = if (by < 0) i.getTextBeforeCursor(1, 0) else i.getTextAfterCursor(1, 0)
        if (place != Place.Raw && near.isNullOrEmpty()) return
        val t = SystemClock.uptimeMillis(); i.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); i.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0)); editedAt = clock()
    }

    fun enter(e: EditorInfo?) {
        val i = ic() ?: return; if (writing) finish(""); editedAt = clock(); fixed = null; glued = false
        val o = e?.imeOptions ?: 0; val action = o and EditorInfo.IME_MASK_ACTION
        when {
            place == Place.Raw -> { val t = SystemClock.uptimeMillis(); i.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0)); i.sendKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0)) }
            e?.actionLabel != null && !TextUtils.isEmpty(e.actionLabel) -> i.performEditorAction(e.actionId)
            o and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED -> i.performEditorAction(action)
            else -> i.commitText("\n", 1)
        }
    }

    companion object {
        fun placeOf(t: Int): Place {
            if (t == InputType.TYPE_NULL) return Place.Raw
            val v = t and InputType.TYPE_MASK_VARIATION
            return when (t and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_NUMBER -> if (v == InputType.TYPE_NUMBER_VARIATION_PASSWORD) Place.Secret else Place.Digits
                InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> Place.Digits
                InputType.TYPE_CLASS_TEXT -> when (v) {
                    InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> Place.Secret
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> Place.Email
                    InputType.TYPE_TEXT_VARIATION_URI -> Place.Web
                    else -> Place.Text
                }
                else -> Place.Text
            }
        }
        /** How long the last thing you'd call one character is: an emoji can be many. */
        fun lastSign(t: String): Int {
            if (t.isEmpty()) return 0
            val it = BreakIterator.getCharacterInstance(); it.setText(t); val e = it.last(); var s = it.previous().coerceAtLeast(0)
            // Families, skin tones and flags hang together even where this Android's rules are older than the emoji.
            while (s > 0 && (t[s - 1] == '\u200D' || t[s] == '\u200D' || t[s] == '\uFE0F' || (s + 1 < t.length && t.codePointAt(s) in 0x1F3FB..0x1F3FF))) { it.following(s - 1); s = it.previous().let { p -> if (p < 0 || p >= s) s - 1 else p } }
            return e - s
        }
    }
}
