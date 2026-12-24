package app.ultimate.keys

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

enum class KeyTool(val say: String) { Buddy("Tell your helper something"), Emoji("Emoji"), Clips("Clipboard"), Voice("Speak"), Look("Keyboard settings"), Other("Another keyboard") }
/** How the helper on the board is doing. */
enum class Buddy { Calm, Happy, Listening, Hiding, Proud }

/**
 * The board itself: draws the keys, makes them feel alive, and turns fingers into letters, swipes and holds. One plain view, drawn by hand,
 * because a keyboard has to answer in the same moment. It holds no text: everything goes to [on].
 */
class KeysView(context: Context) : View(context) {
    interface Told {
        fun key(k: Key, tap: Tap?) = Unit
        /** One of the signs that come up when a key is held, or your own words for that key. */
        fun held(k: Key, text: String) = Unit
        fun swiped(line: List<FloatArray>) = false
        fun offer(o: Offer) = Unit
        fun tool(t: KeyTool) = Unit
        fun cursor(by: Int) = Unit
        fun wordGone() = Unit
        /** The finger went down on something: the sound and the buzz. */
        fun down(k: Key?) = Unit
        /** In the editor: this key was touched. */
        fun chosen(k: Key) = Unit
    }

    var on: Told = object : Told {}
    var settings = KeySettings(); private set
    var paint = KeyPaint.of(KeySettings(), KeyLook.Glass, app.ultimate.launcher.Accent.Aurora); private set
    var page = Page.Letters; set(v) { if (field != v) { field = v; lay() } }
    var place = Place.Text; set(v) { if (field != v) { field = v; lay() } }
    /** 0 small, 1 the next letter big, 2 all big. */
    var shift = 0; set(v) { if (field != v) { field = v; invalidate() } }
    var offers: List<Offer> = emptyList(); set(v) { if (field != v) { field = v; if (v.isNotEmpty()) tools = false; invalidate() } }
    /** A line instead of the words: what the helper is hearing, or was told. */
    var line: String? = null; set(v) { if (field != v) { field = v; invalidate() } }
    var level = 0f; set(v) { field = v; if (buddy == Buddy.Listening) wake() }
    var buddy = Buddy.Calm; set(v) { if (field != v) { field = v; mood = 0f; wake() } }
    var enterLabel: String? = null; set(v) { if (field != v) { field = v; invalidate() } }
    /** Editing the board: a touch chooses a key. */
    var editing = false; set(v) { field = v; chosen = null; invalidate() }
    var chosen: String? = null; set(v) { field = v; invalidate() }
    /** No letter is ever drawn large, nor said aloud, while a password is typed. */
    var secret = false; set(v) { field = v; invalidate() }
    private var tools = true
    /** Off in pictures, so that they are always the same. */
    var still: Boolean = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    var keys: List<Placed> = emptyList(); private set
    var map: LetterMap = LetterMap.Qwerty; private set
    private var unit = 1f; private var below = 0
    /** Only the first keys, large, for a picture of a look. */
    var crop = false

    private val d = resources.displayMetrics.density
    private val top get() = STRIP * d
    private val rowH get() = ROW * d * settings.height * (if (resources.configuration.orientation == 2 && resources.configuration.smallestScreenWidthDp < 600) 0.78f else 1f)
    private var photo: Bitmap? = null; private var photoAt = 0L

    // How each key is doing: how far down it is, how fast, and how far a wave has pushed it.
    private class Life { var down = 0f; var speed = 0f; var held = false; var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var glow = 0f }
    private val lives = HashMap<String, Life>()
    private class Wave(val x: Float, val y: Float, var age: Float)
    private class Bit(var x: Float, var y: Float, var vx: Float, var vy: Float, var left: Float, val size: Float, val warm: Boolean)
    private val waves = ArrayList<Wave>(); private val bits = ArrayList<Bit>()
    private var frame = 0L; private var mood = 0f; private var blink = 0f; private var lookX = 0f; private var lookY = 0f; private var goalX = 0f; private var goalY = 0f

    private class Finger(val id: Int, val key: Placed?, val x: Float, val y: Float, val at: Long) { var nowX = x; var nowY = y; var swiping = false; var used = false; var steps = 0; val line = ArrayList<FloatArray>(); var strip = -1 }
    private val fingers = ArrayList<Finger>()
    private class Holding(val finger: Finger, val key: Placed, val what: List<String>, val box: RectF) { var at = 0 }
    private var holding: Holding? = null
    private val timer = android.os.Handler(android.os.Looper.getMainLooper())
    private val hold = Runnable { held() }
    private var repeats = 0
    private val again = object : Runnable { override fun run() { val f = fingers.firstOrNull { it.key?.key?.act == Act.Delete && !it.swiping } ?: return; f.used = true; repeats++; on.down(f.key!!.key); if (repeats > 14) on.wordGone() else on.key(f.key.key, null); timer.postDelayed(this, if (repeats > 14) 170L else 55L) } }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isSubpixelText = true }
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val r = RectF(); private val path = Path()
    private var fills = HashMap<Int, Shader>()
    private val thin = Typeface.create("sans-serif", Typeface.NORMAL); private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val hand = Typeface.create("casual", Typeface.NORMAL); private val mono = Typeface.create("monospace", Typeface.NORMAL)

    init { isClickable = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES; contentDescription = "Keyboard" }

    fun wear(s: KeySettings, p: KeyPaint = KeyPaint.of(context, s)) {
        settings = s; paint = p; fills.clear()
        if (p.photo) { val f = KeyStore.photo(context); if (photo == null || photoAt != f.lastModified()) { photoAt = f.lastModified(); photo = runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() } } else photo = null
        requestLayout(); lay()
    }

    private val rows get() = KeyPlan.rows(page, settings, place)
    override fun onMeasure(w: Int, h: Int) {
        // The height never changes with the page, so the text above never jumps: the letters' rows decide.
        val n = 4 + if (settings.numbers) 1 else 0
        setMeasuredDimension(MeasureSpec.getSize(w), if (crop) (rowH * 2 + 6 * d).toInt() else (top + rowH * n + 6 * d).toInt() + below)
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = lay()
    /** Room left free at the bottom for the phone's own buttons. */
    fun lift(px: Int) { if (below != px) { below = px; requestLayout() } }

    private fun lay() {
        if (width == 0) return
        val edge = 3 * d; val full = width - edge * 2; val one = min(full, 400 * d) * 0.82f
        val wide = width / d >= 560
        val (l, w) = when (settings.side) { KeySide.Left -> edge to one; KeySide.Right -> width - edge - one to one; else -> edge to full }
        if (crop) { keys = KeyPlan.place(rows, settings, 4 * d, 4 * d, 380 * d, rowH, false); fills.clear(); invalidate(); return }
        val r = rows; val h = rowH * (4 + if (settings.numbers) 1 else 0) / r.size
        keys = KeyPlan.place(r, settings, l, top, w, h, settings.side == KeySide.Split && wide)
        if (page == Page.Letters) KeyPlan.map(keys).let { (m, u) -> map = m; unit = u }
        fills.clear(); invalidate()
    }

    fun tapAt(x: Float, y: Float, c: Char) = Tap(c, x / unit, y / unit)

    // ---- fingers

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { parent?.requestDisallowInterceptTouchEvent(true); fingers.clear(); drop() }
                // The next finger lands before the last one lifts: the earlier key counts now, so fast typing keeps its order.
                fingers.toList().forEach { if (!it.used && !it.swiping && it.key != null && it.key.key.act != Act.Shift) { finish(it); it.used = true } }
                drop(); begin(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) fingers.firstOrNull { it.id == e.getPointerId(k) }?.let { f -> for (h in 0 until e.historySize) if (f.swiping) trace(f, e.getHistoricalX(k, h), e.getHistoricalY(k, h)); move(f, e.getX(k), e.getY(k)) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingers.firstOrNull { it.id == e.getPointerId(i) }?.let { f -> move(f, e.getX(i), e.getY(i)); if (!f.used) finish(f); fingers.remove(f); f.key?.let { life(it.key.id).held = false }; drop(); wake() }
            MotionEvent.ACTION_CANCEL -> { fingers.forEach { f -> f.key?.let { life(it.key.id).held = false } }; fingers.clear(); drop(); wake() }
        }
        return true
    }
    private fun drop() { timer.removeCallbacks(hold); timer.removeCallbacks(again); repeats = 0; if (holding != null) { holding = null; invalidate() } }

    private fun begin(id: Int, x: Float, y: Float) {
        if (y < top) { fingers += Finger(id, null, x, y, SystemClock.uptimeMillis()).apply { strip = slotAt(x) }; if (!editing) on.down(null); return }
        val k = KeyPlan.at(keys, x, y) ?: return; val f = Finger(id, k, x, y, SystemClock.uptimeMillis()); fingers += f
        life(k.key.id).let { it.held = true; it.glow = 1f; if (settings.fx == KeyFx.None) it.speed = 0f }
        goalX = ((k.cx - width * 0.06f) / width).coerceIn(-1f, 1f); goalY = ((k.cy - top / 2) / max(1f, height - top)).coerceIn(0f, 1f)
        if (editing) { chosen = k.key.id; on.chosen(k.key); f.used = true; wake(); return }
        on.down(k.key); if (!still) splash(k, x, y); wake()
        when (k.key.act) { Act.Delete -> timer.postDelayed(again, 380); Act.Type, Act.Space, Act.Enter -> timer.postDelayed(hold, if (k.key.act == Act.Type) 320 else 420); Act.Emoji -> timer.postDelayed(hold, 420); else -> Unit }
    }

    private fun held() {
        val f = fingers.lastOrNull { !it.used && !it.swiping } ?: return; val k = f.key ?: return
        val own = settings.tweaks[k.key.id]?.hold?.takeIf { it.isNotBlank() }
        val what = (listOfNotNull(own) + k.key.hold.map { if (shift > 0) it.uppercase().let { u -> if (u.length == it.length) u else it } else it }).take(9)
        if (k.key.act == Act.Emoji) { f.used = true; on.tool(KeyTool.Other); return }
        if (what.isEmpty() || (k.key.act != Act.Type && own == null)) return
        on.down(k.key); t.textSize = 22 * d; val w = what.sumOf { slot(it).toDouble() }.toFloat() + 12 * d; val h = 52 * d
        val x = (k.cx - w / 2).coerceIn(4 * d, max(4 * d, width - w - 4 * d)); val y = max(2 * d, k.y - h - 4 * d)
        holding = Holding(f, k, what, RectF(x, y, x + w, y + h)); aim(f); invalidate()
    }
    private fun slot(s: String) = max(40 * d, min(t.measureText(s.take(24)) + 20 * d, width * 0.8f))
    private fun aim(f: Finger) { val h = holding ?: return; if (h.finger !== f) return; t.textSize = 22 * d; val from = f.x; var x = h.box.left + 6 * d
        // The sign over the key is the first choice; sliding along the row picks another.
        val spot = f.nowX; var best = 0; if (abs(f.nowX - from) > 10 * d) { h.what.forEachIndexed { i, s -> val w = slot(s); if (spot >= x) best = i; x += w } }; if (best != h.at) { h.at = best; on.down(null) }; invalidate() }

    private fun move(f: Finger, x: Float, y: Float) {
        f.nowX = x; f.nowY = y; if (f.used) return; val k = f.key ?: return
        if (holding?.finger === f) return aim(f)
        val dx = x - f.x
        when {
            f.swiping -> trace(f, x, y)
            k.key.act == Act.Space && (f.steps != 0 || abs(dx) > 16 * d) -> { timer.removeCallbacks(hold); val n = (dx / (9 * d)).toInt(); if (n != f.steps) { val by = n - f.steps; repeat(abs(by).coerceAtMost(12)) { on.cursor(if (by > 0) 1 else -1) }; f.steps = n } }
            k.key.act == Act.Delete && (f.steps != 0 || dx < -22 * d) -> { timer.removeCallbacks(again); val n = (-dx / (30 * d)).toInt(); if (n > f.steps) { on.down(null); on.wordGone(); f.steps = n } }
            k.key.isLetter && settings.swipe && !secret && page == Page.Letters && fingers.size == 1 && hypot(dx, y - f.y) > unit * 0.62f && KeyPlan.at(keys, x, y) !== k -> {
                timer.removeCallbacks(hold); f.swiping = true; f.line.clear(); f.line += floatArrayOf(f.x, f.y); trace(f, x, y); life(k.key.id).held = false; wake()
            }
            // Slid off a sign or a word key without meaning a swipe: the hold is over.
            hypot(dx, y - f.y) > unit * 0.9f -> timer.removeCallbacks(hold)
        }
    }
    private fun trace(f: Finger, x: Float, y: Float) { val l = f.line.lastOrNull(); if (l == null || hypot(l[0] - x, l[1] - y) > 3 * d) { f.line += floatArrayOf(x, y); KeyPlan.at(keys, x, y)?.let { life(it.key.id).glow = 1f }; goalX = (x / width) * 1.6f - 0.6f; goalY = ((y - top) / max(1f, height - top)).coerceIn(0f, 1f); wake() } }

    private fun finish(f: Finger) {
        f.used = true
        val h = holding; if (h != null && h.finger === f) { on.held(h.key.key, h.what[h.at]); return }
        val k = f.key; if (k == null) { if (f.nowY < top * 1.4f && slotAt(f.nowX) == f.strip) stripTap(f.nowX); return }
        if (f.swiping) { if (f.line.size > 2 && on.swiped(f.line.map { floatArrayOf(it[0] / unit, it[1] / unit) })) { buddy = Buddy.Happy }; return }
        if (f.steps != 0 && (k.key.act == Act.Space || k.key.act == Act.Delete)) return
        on.key(k.key, if (k.key.isLetter) tapAt(f.x, f.y, k.key.out[0]) else null)
    }

    // ---- the strip

    private val showTools get() = tools || (offers.isEmpty() && line == null)
    private fun buddyWidth() = if (settings.buddy) 50 * d else 0f
    private fun toolList() = buildList { if (!settings.buddy) add(KeyTool.Buddy); add(KeyTool.Emoji); add(KeyTool.Clips); if (!secret) add(KeyTool.Voice); add(KeyTool.Look); add(KeyTool.Other) }
    private fun slotAt(x: Float): Int = when { x < buddyWidth() -> 0; line != null -> 1; showTools -> 1 + ((x - buddyWidth()) / ((width - buddyWidth()) / toolList().size)).toInt(); x > width - 44 * d -> 9; else -> 1 + ((x - buddyWidth()) / ((width - buddyWidth() - 44 * d) / max(1, offers.size))).toInt() }
    private fun stripTap(x: Float) { val i = slotAt(x); when { i == 0 || line != null -> on.tool(KeyTool.Buddy); showTools -> toolList().getOrNull(i - 1)?.let(on::tool); i == 9 -> { tools = true; invalidate() }; else -> offers.getOrNull(i - 1)?.let(on::offer) } }

    // ---- life

    private fun life(id: String) = lives.getOrPut(id) { Life() }
    private fun splash(k: Placed, x: Float, y: Float) {
        when (settings.fx) {
            KeyFx.Water -> { if (waves.size > 5) waves.removeAt(0); waves += Wave(k.cx, k.cy, 0f) }
            KeyFx.Sparks -> repeat(9) { val a = Random.nextFloat() * 2 * PI.toFloat(); val v = (60 + Random.nextFloat() * 170) * d; bits += Bit(x, y, cos(a) * v, sin(a) * v - 60 * d, 0.55f, (1.2f + Random.nextFloat() * 1.8f) * d, it % 2 == 0) }
            KeyFx.Bubbles -> repeat(4) { bits += Bit(x + (Random.nextFloat() - 0.5f) * k.w, k.cy, (Random.nextFloat() - 0.5f) * 26 * d, -(50 + Random.nextFloat() * 70) * d, 1f, (3 + Random.nextFloat() * 5) * d, it % 2 == 0) }
            else -> Unit
        }
        while (bits.size > 90) bits.removeAt(0)
    }
    private fun wake() { if (frame == 0L) frame = SystemClock.uptimeMillis(); postInvalidateOnAnimation() }

    /** Moves everything on by one frame. True while something is still moving. */
    private fun step(): Boolean {
        val now = SystemClock.uptimeMillis(); val dt = if (frame == 0L) 0.016f else ((now - frame) / 1000f).coerceIn(0.001f, 0.033f); frame = now
        if (still) { lives.values.forEach { it.down = if (it.held) 1f else 0f; it.glow = if (it.held) 1f else 0f; it.x = 0f; it.y = 0f }; waves.clear(); bits.clear(); lookX = goalX; lookY = goalY; mood = 1f; return false }
        var busy = fingers.any { it.swiping }
        val soft = paint.look == KeyLook.Jelly
        waves.removeAll { it.age += dt; it.age > 0.75f }; if (waves.isNotEmpty()) busy = true
        for (q in keys) { val l = lives[q.key.id] ?: if (waves.isEmpty()) continue else life(q.key.id)
            val want = if (l.held) 1f else 0f
            l.speed += ((want - l.down) * (if (soft) 420f else 900f) - l.speed * (if (soft) 13f else 38f)) * dt; l.down += l.speed * dt
            var px = 0f; var py = 0f
            for (w in waves) { val dx = q.cx - w.x; val dy = q.cy - w.y; val r = hypot(dx, dy); if (r < 1f) continue; val front = w.age * 760 * d; val gap = (r - front) / (46 * d); val push = exp(-gap * gap) * (1 - w.age / 0.75f) * 5.5f * d * (1 - (r / (300 * d))).coerceAtLeast(0f); px += dx / r * push; py += dy / r * push }
            l.x += (px - l.x) * min(1f, dt * 30); l.y += (py - l.y) * min(1f, dt * 30)
            l.glow = if (l.held) 1f else l.glow * exp(-dt * 6f)
            if (abs(l.speed) > 0.02f || abs(want - l.down) > 0.004f || abs(l.x) + abs(l.y) > 0.2f || l.glow in 0.02f..0.999f) busy = true else { l.down = want; l.speed = 0f; l.x = 0f; l.y = 0f; if (!l.held) l.glow = 0f }
        }
        val fall = if (settings.fx == KeyFx.Sparks) 620 * d else -30 * d
        bits.removeAll { b -> b.x += b.vx * dt; b.y += b.vy * dt; b.vy += fall * dt; b.left -= dt; b.left <= 0 }; if (bits.isNotEmpty()) busy = true
        lookX += (goalX - lookX) * min(1f, dt * 12); lookY += (goalY - lookY) * min(1f, dt * 12); if (abs(goalX - lookX) + abs(goalY - lookY) > 0.01f) busy = true
        if (mood < 1f) { mood = min(1f, mood + dt * 5); busy = true }
        if (buddy == Buddy.Happy || buddy == Buddy.Proud) { blink += dt; if (blink > 1.3f) { blink = 0f; buddy = if (secret) Buddy.Hiding else Buddy.Calm }; busy = true } else blink = 0f
        if (buddy == Buddy.Listening) busy = true
        return busy
    }

    override fun onDraw(c: Canvas) {
        val busy = step()
        back(c)
        val up = keys.filter { (lives[it.key.id]?.down ?: 0f) < 0.02f }
        for (k in up) key(c, k); for (k in keys) if ((lives[k.key.id]?.down ?: 0f) >= 0.02f) key(c, k)
        for (b in bits) { p.shader = null; p.color = KeyPaint.fade(if (b.warm) paint.a else paint.b, min(1f, b.left * 2.4f)); if (settings.fx == KeyFx.Bubbles) { s.color = p.color; s.strokeWidth = 1.4f * d; c.drawCircle(b.x, b.y, b.size, s) } else c.drawCircle(b.x, b.y, b.size, p) }
        if (!crop) strip(c)
        fingers.firstOrNull { it.swiping }?.let { trail(c, it) }
        if (settings.balloon && !secret && !editing) fingers.lastOrNull { !it.swiping && !it.used && holding == null && it.key?.key?.isLetter == true }?.let { balloon(c, it.key!!) }
        holding?.let { choices(c, it) }
        if (busy) postInvalidateOnAnimation() else frame = 0L
    }

    private fun back(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val img = photo
        if (paint.photo && img != null) {
            val k = max(w / img.width, h / img.height); val iw = img.width * k; val ih = img.height * k; r.set((w - iw) / 2, (h - ih) / 2, (w + iw) / 2, (h + ih) / 2); p.shader = null; p.alpha = 255; c.drawBitmap(img, null, r, p); c.drawColor(0x73000000)
        } else { p.color = -1; p.shader = fills.getOrPut(1) { LinearGradient(0f, 0f, w * 0.35f, h, paint.back1, paint.back2, Shader.TileMode.CLAMP) }; c.drawRect(0f, 0f, w, h, p); p.shader = null }
        if (paint.look == KeyLook.Paper) { s.color = 0x14796243; s.strokeWidth = 1f; var y = top; while (y < h) { c.drawLine(0f, y, w, y, s); y += 26 * d } }
    }

    private fun hex(x: Float, y: Float, w: Float, h: Float) { path.rewind(); val q = h * 0.25f; path.moveTo(x + w / 2, y); path.lineTo(x + w, y + q); path.lineTo(x + w, y + h - q); path.lineTo(x + w / 2, y + h); path.lineTo(x, y + h - q); path.lineTo(x, y + q); path.close() }

    private fun key(c: Canvas, k: Placed) {
        val l = lives[k.key.id]; val down = l?.down ?: 0f; val glow = l?.glow ?: 0f; val q = paint; val tweak = settings.tweaks[k.key.id]
        val gx = 2.6f * d * settings.gap; val gy = 3.6f * d * settings.gap; val strong = k.key.act == Act.Enter; val aside = k.key.act != Act.Type && k.key.act != Act.Space
        c.save(); c.translate(l?.x ?: 0f, l?.y ?: 0f)
        val scale = when (q.look) { KeyLook.Caps -> 1f; KeyLook.Jelly -> 1f + down * 0.07f; else -> 1f - down * 0.06f }
        if (scale != 1f) c.scale(scale, if (q.look == KeyLook.Jelly) 1f - down * 0.10f else scale, k.cx, k.cy + if (q.look == KeyLook.Jelly) k.h * 0.3f else 0f)
        val x = k.x + gx; val y = k.y + gy; val w = max(1f, k.w - gx * 2); val h = max(1f, k.h - gy * 2)
        val own = tweak?.color; val fill = own ?: if (strong) q.a else if (aside && q.look != KeyLook.Glass && q.look != KeyLook.Neon) KeyPaint.mix(q.key, q.back1, 0.35f) else q.key
        val ink = when { own != null -> if (KeyPaint.bright(own) > 0.55f) 0xFF14181F.toInt() else -1; strong && q.look != KeyLook.Neon && q.look != KeyLook.Bare -> q.onAccent; q.look == KeyLook.Neon -> if (strong) q.b else KeyPaint.mix(q.a, if (q.light) 0xFF14181F.toInt() else -1, 0.45f); q.look == KeyLook.Bare && strong -> q.a; else -> q.ink }
        val round = when (q.look) { KeyLook.Jelly -> min(w, h) * 0.44f; KeyLook.Caps -> 7 * d; KeyLook.Paper -> 4 * d; KeyLook.Neon -> 9 * d; else -> 11 * d }
        val honey = q.look == KeyLook.Honey && k.w < k.h * 1.25f; var ty = 0f
        val lit = if (q.fx == KeyFx.Light || q.look == KeyLook.Honey || q.look == KeyLook.Neon) glow else glow * 0.55f
        if (q.look == KeyLook.Caps) {
            val deep = 4.5f * d; ty = down * deep * 0.8f; r.set(x, y + deep, x + w, y + h); p.color = KeyPaint.mix(fill, 0xFF000000.toInt(), 0.45f); c.drawRoundRect(r, round, round, p)
            r.set(x, y + ty, x + w, y + h - deep + ty); p.color = KeyPaint.mix(fill, q.a, lit * 0.45f); c.drawRoundRect(r, round, round, p)
            r.set(x + 3 * d, y + ty + 1.5f * d, x + w - 3 * d, y + h - deep + ty - 3.5f * d); p.color = KeyPaint.fade(-1, if (q.light) 0.55f else 0.055f); c.drawRoundRect(r, round, round, p)
        } else if (honey) {
            val grow = k.h * 0.10f; hex(x, y - grow, w, h + grow * 2); p.color = -1
            p.shader = LinearGradient(x, y - grow, x, y + h + grow, KeyPaint.mix(fill, q.a, lit), KeyPaint.mix(if (own != null || strong) fill else q.key2, q.b, lit), Shader.TileMode.CLAMP); c.drawPath(path, p); p.shader = null
            s.color = KeyPaint.fade(q.a, 0.45f + lit * 0.5f); s.strokeWidth = 1.3f * d; c.drawPath(path, s)
        } else if (q.look != KeyLook.Bare) {
            r.set(x, y, x + w, y + h)
            if (q.look == KeyLook.Paper) { p.color = 0x22000000; c.drawRoundRect(r.left + d, r.top + 2 * d, r.right + d, r.bottom + 2 * d, round, round, p) }
            if (own != null || strong && q.look != KeyLook.Neon) { p.color = if (q.look == KeyLook.Glass) KeyPaint.fade(fill, 0.88f) else fill; c.drawRoundRect(r, round, round, p) }
            else { p.color = -1; p.shader = fills.getOrPut(1000 + k.y.toInt()) { LinearGradient(0f, y, 0f, y + h, q.key, q.key2, Shader.TileMode.CLAMP) }; c.drawRoundRect(r, round, round, p); p.shader = null }
            if (lit > 0.01f) { p.color = KeyPaint.fade(if (strong) q.b else q.a, lit * 0.75f); c.drawRoundRect(r, round, round, p) }
            if (q.look == KeyLook.Glass || q.look == KeyLook.Neon || q.look == KeyLook.Paper) { s.strokeWidth = (if (q.look == KeyLook.Neon) 1.5f + lit else 0.9f) * d; if (q.look == KeyLook.Neon) { s.color = KeyPaint.fade(q.a, 0.18f + lit * 0.3f); s.strokeWidth = 5 * d; c.drawRoundRect(r, round, round, s); s.strokeWidth = 1.5f * d }; s.color = if (q.look == KeyLook.Neon) KeyPaint.mix(if (aside) q.b else q.a, -1, lit * 0.6f) else q.edge; c.drawRoundRect(r, round, round, s) }
            if (q.look == KeyLook.Jelly) { p.color = KeyPaint.fade(-1, if (q.light) 0.45f else 0.16f); r.set(x + w * 0.2f, y + 3.5f * d, x + w * 0.8f, y + 3.5f * d + h * 0.12f); c.drawRoundRect(r, h, h, p) }
        } else if (lit > 0.01f) { p.color = KeyPaint.fade(q.a, lit * 0.35f); c.drawCircle(k.cx, k.cy, min(w, h) * 0.52f, p) }
        if (paint.look == KeyLook.Bare && k.key.act == Act.Space) { p.color = KeyPaint.fade(q.ink, 0.25f); r.set(x + 12 * d, k.cy + 6 * d, x + w - 12 * d, k.cy + 8.5f * d); c.drawRoundRect(r, 4 * d, 4 * d, p) }
        face(c, k, ink, y + ty + (h - if (q.look == KeyLook.Caps) 4.5f * d else 0f) / 2)
        if (editing) { val sel = chosen == k.key.id; if (sel || tweak != null) { r.set(x - d, y - d, x + w + d, y + h + d); s.color = if (sel) q.a else KeyPaint.fade(q.b, 0.7f); s.strokeWidth = (if (sel) 3f else 1.4f) * d; c.drawRoundRect(r, round, round, s) } }
        c.restore()
    }

    private fun font() = when (paint.look) { KeyLook.Neon -> mono; KeyLook.Paper -> hand; KeyLook.Caps -> medium; else -> thin }
    /** What is written on the key. */
    private fun face(c: Canvas, k: Placed, ink: Int, cy: Float) {
        val size = min(k.h * 0.42f, 24 * d) * settings.text; t.typeface = font(); t.color = ink; t.textAlign = Paint.Align.CENTER; t.isFakeBoldText = false
        fun word(w: String, z: Float) { t.textSize = z; val room = k.w - 8 * d; val m = t.measureText(w); if (m > room) t.textSize = z * room / m; c.drawText(w, k.cx, cy - (t.ascent() + t.descent()) / 2, t) }
        s.color = ink; s.strokeWidth = 2 * d
        when (k.key.act) {
            Act.Type -> {
                val w = if (shift > 0 && k.key.isLetter) k.key.out.uppercase() else k.key.out; word(w, size)
                val more = settings.tweaks[k.key.id]?.hold?.takeIf { it.isNotBlank() }?.let { "…" } ?: k.key.hold.firstOrNull()
                if (settings.hints && page == Page.Letters && more != null && (k.key.isLetter || k.key.id[0] == 'n') && paint.look != KeyLook.Bare) { t.color = KeyPaint.fade(ink, 0.5f); t.textSize = size * 0.42f; val honey = paint.look == KeyLook.Honey; c.drawText(more, if (honey) k.cx else k.x + k.w - 9 * d - 2 * d * settings.gap, if (honey) k.y + k.h * 0.17f else k.y + 13.5f * d + 2 * d * settings.gap, t) }
            }
            Act.Symbols, Act.More, Act.Letters, Act.Digits -> word(k.key.out, size * 0.68f)
            Act.Space -> if (paint.look != KeyLook.Bare) { t.color = KeyPaint.fade(ink, 0.4f); val z = size * 0.55f; t.textSize = z; c.drawText(if (k.w > 90 * d) "‹  space  ›" else "", k.cx, cy - (t.ascent() + t.descent()) / 2, t) }
            Act.Shift -> { val a = 9 * d; path.rewind(); path.moveTo(k.cx, cy - a); path.lineTo(k.cx + a, cy + 1 * d); path.lineTo(k.cx + a * 0.45f, cy + 1 * d); path.lineTo(k.cx + a * 0.45f, cy + a * 0.7f); path.lineTo(k.cx - a * 0.45f, cy + a * 0.7f); path.lineTo(k.cx - a * 0.45f, cy + 1 * d); path.lineTo(k.cx - a, cy + 1 * d); path.close(); if (shift > 0) { p.color = if (paint.look == KeyLook.Neon) paint.b else paint.a; if (KeyPaint.bright(p.color) < 0.3f) p.color = ink; c.drawPath(path, p); s.color = p.color } ; c.drawPath(path, s); if (shift == 2) c.drawLine(k.cx - a * 0.5f, cy + a * 1.15f, k.cx + a * 0.5f, cy + a * 1.15f, s) }
            Act.Delete -> { val a = 8 * d; path.rewind(); path.moveTo(k.cx - a * 1.5f, cy); path.lineTo(k.cx - a * 0.6f, cy - a); path.lineTo(k.cx + a * 1.2f, cy - a); path.lineTo(k.cx + a * 1.2f, cy + a); path.lineTo(k.cx - a * 0.6f, cy + a); path.close(); c.drawPath(path, s); val o = a * 0.4f; val m = k.cx + a * 0.3f; c.drawLine(m - o, cy - o, m + o, cy + o, s); c.drawLine(m - o, cy + o, m + o, cy - o, s) }
            Act.Enter -> { val w = enterLabel; if (w != null) word(w, size * 0.68f) else { val a = 8 * d; path.rewind(); path.moveTo(k.cx + a, cy - a * 0.8f); path.lineTo(k.cx + a, cy + a * 0.3f); path.lineTo(k.cx - a, cy + a * 0.3f); path.moveTo(k.cx - a * 0.4f, cy - a * 0.3f); path.lineTo(k.cx - a, cy + a * 0.3f); path.lineTo(k.cx - a * 0.4f, cy + a * 0.9f); c.drawPath(path, s) } }
            Act.Emoji -> smile(c, k.cx, cy, 9.5f * d, ink)
        }
    }
    private fun smile(c: Canvas, x: Float, y: Float, a: Float, ink: Int) { s.color = ink; s.strokeWidth = 1.8f * d; c.drawCircle(x, y, a, s); p.color = ink; c.drawCircle(x - a * 0.35f, y - a * 0.25f, 1.4f * d, p); c.drawCircle(x + a * 0.35f, y - a * 0.25f, 1.4f * d, p); r.set(x - a * 0.5f, y - a * 0.4f, x + a * 0.5f, y + a * 0.55f); c.drawArc(r, 25f, 130f, false, s) }

    private fun balloon(c: Canvas, k: Placed) {
        val w = max(k.w * 1.25f, 44 * d); val h = 54 * d; val x = (k.cx - w / 2).coerceIn(2 * d, width - w - 2 * d); val y = max(0f, k.y - h * 0.86f); r.set(x, y, x + w, y + h)
        p.color = 0x40000000; c.drawRoundRect(r.left, r.top + 2 * d, r.right, r.bottom + 2 * d, 16 * d, 16 * d, p); p.color = paint.a; c.drawRoundRect(r, 16 * d, 16 * d, p)
        t.typeface = font(); t.color = paint.onAccent; t.textSize = 30 * d * settings.text; c.drawText(if (shift > 0) k.key.out.uppercase() else k.key.out, r.centerX(), r.centerY() - (t.ascent() + t.descent()) / 2, t)
    }
    private fun choices(c: Canvas, h: Holding) {
        p.color = 0x50000000; c.drawRoundRect(h.box.left, h.box.top + 3 * d, h.box.right, h.box.bottom + 3 * d, 18 * d, 18 * d, p); p.color = if (paint.light) -1 else KeyPaint.mix(paint.back2 or (255 shl 24), -1, 0.14f); c.drawRoundRect(h.box, 18 * d, 18 * d, p)
        t.typeface = thin; t.textSize = 22 * d; var x = h.box.left + 6 * d
        h.what.forEachIndexed { i, w0 -> val w = slot(w0); r.set(x, h.box.top + 5 * d, x + w, h.box.bottom - 5 * d); if (i == h.at) { p.color = paint.a; c.drawRoundRect(r, 14 * d, 14 * d, p) }; t.color = if (i == h.at) paint.onAccent else if (paint.light) 0xFF14181F.toInt() else -1; c.drawText(fit(w0, w - 14 * d), r.centerX(), r.centerY() - (t.ascent() + t.descent()) / 2, t); x += w }
    }
    private fun fit(w: String, room: Float): String { if (t.measureText(w) <= room) return w; var n = w.length; while (n > 1 && t.measureText(w.take(n) + "…") > room) n--; return w.take(n) + "…" }

    /** A ribbon of liquid behind the finger, thick at the finger and thin where it began. */
    private fun trail(c: Canvas, f: Finger) { val l = f.line; val n = l.size; val from = max(1, n - 46); c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), 205); for (i in from until n) { val u = (i - from + 1f) / (n - from); s.color = KeyPaint.mix(paint.b, paint.a, u) or (255 shl 24); s.strokeWidth = (1 + 11 * u) * d; c.drawLine(l[i - 1][0], l[i - 1][1], l[i][0], l[i][1], s) }; c.restore(); l.lastOrNull()?.let { p.color = KeyPaint.mix(paint.a, -1, 0.5f); c.drawCircle(it[0], it[1], 6 * d, p) } }

    private fun strip(c: Canvas) {
        val h = top; val cy = h / 2; if (settings.buddy) alfie(c, buddyWidth() / 2 + 2 * d, cy, 15.5f * d)
        val x0 = buddyWidth(); val line = line
        t.typeface = thin; t.isFakeBoldText = false
        if (line != null) { t.textAlign = Paint.Align.LEFT; t.textSize = 16 * d; t.color = paint.ink; c.drawText(fitEnd(line, width - x0 - 16 * d), x0 + 6 * d, cy - (t.ascent() + t.descent()) / 2, t); t.textAlign = Paint.Align.CENTER; return }
        if (showTools) { val l = toolList(); val w = (width - x0) / l.size; l.forEachIndexed { i, k -> icon(c, k, x0 + w * (i + 0.5f), cy, paint.dim) }; return }
        val w = (width - x0 - 44 * d) / max(1, offers.size)
        offers.forEachIndexed { i, o -> val x = x0 + w * i
            t.textSize = (if (o.kind == OfferKind.Emoji) 22f else 16.5f) * d; t.typeface = if (o.main) medium else thin
            val word = fit(if (o.kind == OfferKind.Typed && !o.main) "“${o.text}”" else o.text, w - 12 * d)
            if (o.main) { val m = min(w - 8 * d, t.measureText(word) + 26 * d); r.set(x + (w - m) / 2, cy - 15 * d, x + (w + m) / 2, cy + 15 * d); p.color = KeyPaint.fade(paint.a, if (paint.light) 0.22f else 0.24f); c.drawRoundRect(r, 15 * d, 15 * d, p) }
            t.color = if (o.main) paint.ink else paint.dim; c.drawText(word, x + w / 2, cy - (t.ascent() + t.descent()) / 2, t)
        }
        p.color = paint.dim; for (i in -1..1) c.drawCircle(width - 22 * d + i * 6 * d, cy, 1.8f * d, p)
    }
    private fun fitEnd(w: String, room: Float): String { if (t.measureText(w) <= room) return w; var n = 0; while (n < w.length - 1 && t.measureText("…" + w.substring(n)) > room) n++; return "…" + w.substring(n) }

    private fun icon(c: Canvas, k: KeyTool, x: Float, y: Float, ink: Int) {
        val a = 8.5f * d; s.color = ink; s.strokeWidth = 1.9f * d
        when (k) {
            KeyTool.Emoji -> smile(c, x, y, a, ink)
            KeyTool.Clips -> { r.set(x - a * 0.8f, y - a * 0.85f, x + a * 0.8f, y + a); c.drawRoundRect(r, 3 * d, 3 * d, s); p.color = ink; r.set(x - a * 0.42f, y - a * 1.15f, x + a * 0.42f, y - a * 0.6f); c.drawRoundRect(r, 2 * d, 2 * d, p); c.drawLine(x - a * 0.4f, y, x + a * 0.4f, y, s); c.drawLine(x - a * 0.4f, y + a * 0.45f, x + a * 0.15f, y + a * 0.45f, s) }
            KeyTool.Voice -> { p.color = ink; r.set(x - a * 0.36f, y - a * 1.1f, x + a * 0.36f, y + a * 0.25f); c.drawRoundRect(r, a, a, p); r.set(x - a * 0.75f, y - a * 0.7f, x + a * 0.75f, y + a * 0.65f); c.drawArc(r, 10f, 160f, false, s); c.drawLine(x, y + a * 0.68f, x, y + a * 1.1f, s) }
            KeyTool.Look -> { for (i in -1..1) { val yy = y + i * a * 0.72f; c.drawLine(x - a, yy, x + a, yy, s); p.color = paint.back1 or (255 shl 24); val kx = x + (if (i == 0) -0.35f else 0.4f) * a; c.drawCircle(kx, yy, 3.4f * d, p); c.drawCircle(kx, yy, 2.6f * d, s) } }
            KeyTool.Other -> { c.drawCircle(x, y, a, s); r.set(x - a * 0.42f, y - a, x + a * 0.42f, y + a); c.drawOval(r, s); c.drawLine(x - a, y, x + a, y, s) }
            KeyTool.Buddy -> { r.set(x - a, y - a * 0.8f, x + a, y + a * 0.55f); c.drawRoundRect(r, 5 * d, 5 * d, s); c.drawLine(x - a * 0.4f, y + a * 0.55f, x - a * 0.6f, y + a * 1.1f, s) }
        }
    }

    /** The helper, peeking over the board: his eyes follow your fingers, and he covers them for a password. */
    private fun alfie(c: Canvas, x: Float, y: Float, a: Float) {
        val hop = when (buddy) { Buddy.Happy, Buddy.Proud -> -abs(sin(blink * 9f)) * 4 * d * (1 - blink / 1.3f); Buddy.Listening -> -level * 2.5f * d; else -> 0f }; val cy = y + hop
        p.color = -1; p.shader = LinearGradient(x - a, cy - a, x + a, cy + a, paint.a, paint.b, Shader.TileMode.CLAMP); c.drawCircle(x, cy, a + if (buddy == Buddy.Listening) level * 2.5f * d else 0f, p); p.shader = null
        p.color = 0xFF10141E.toInt(); c.drawCircle(x, cy, a * 0.87f, p); p.color = 0x22FFFFFF; c.drawCircle(x - a * 0.35f, cy - a * 0.42f, a * 0.3f, p)
        p.color = -1; s.color = -1; s.strokeWidth = 2 * d; val ex = a * 0.36f; val gx = lookX * a * 0.17f; val gy = (lookY * 0.9f - 0.15f) * a * 0.22f
        when (buddy) {
            Buddy.Hiding -> { val m = mood; p.color = KeyPaint.mix(paint.a, -1, 0.55f); for (i in intArrayOf(-1, 1)) { r.set(x + i * ex - a * 0.33f, cy - a * 0.05f - a * 0.36f * m, x + i * ex + a * 0.33f, cy + a * 0.36f + (1 - m) * a * 0.3f); c.drawRoundRect(r, a * 0.25f, a * 0.25f, p) } }
            Buddy.Happy, Buddy.Proud -> for (i in intArrayOf(-1, 1)) { r.set(x + i * ex - a * 0.2f, cy - a * 0.22f, x + i * ex + a * 0.2f, cy + a * 0.22f); c.drawArc(r, 200f, 140f, false, s) }
            else -> for (i in intArrayOf(-1, 1)) { val big = if (buddy == Buddy.Listening) 1.2f else 1f; r.set(x + i * ex + gx - a * 0.16f * big, cy + gy - a * 0.22f * big, x + i * ex + gx + a * 0.16f * big, cy + gy + a * 0.22f * big); c.drawOval(r, p) }
        }
        if (buddy != Buddy.Hiding) { s.strokeWidth = 1.6f * d; r.set(x - a * 0.2f + gx * 0.5f, cy + a * 0.18f, x + a * 0.2f + gx * 0.5f, cy + a * 0.5f); c.drawArc(r, 25f, 130f, false, s) }
    }

    // ---- for TalkBack: every key and every word on the strip can be found, and pressed

    private fun said(k: Key) = when (k.act) { Act.Type -> if (secret) "Key" else if (shift > 0 && k.isLetter) "Capital ${k.out.uppercase()}" else SAY[k.out] ?: k.out; Act.Shift -> listOf("Shift", "Shift, on", "Caps lock, on")[shift]; Act.Delete -> "Delete"; Act.Symbols -> "Signs and numbers"; Act.More -> "More signs"; Act.Letters -> "Letters"; Act.Digits -> "Numbers"; Act.Emoji -> "Emoji"; Act.Enter -> enterLabel ?: "Enter"; Act.Space -> "Space" }
    /** What is on the board for someone who can't see it: what it's called, where it is, and what a press does. */
    internal fun parts(): List<Triple<String, RectF, () -> Unit>> = buildList {
        if (settings.buddy) add(Triple(KeyTool.Buddy.say, RectF(0f, 0f, buddyWidth(), top)) { on.tool(KeyTool.Buddy) })
        val x0 = buddyWidth(); val said = line
        if (said != null) add(Triple(said, RectF(x0, 0f, width.toFloat(), top)) { on.tool(KeyTool.Buddy) })
        else if (showTools) { val l = toolList(); val w = (width - x0) / l.size; l.forEachIndexed { i, q -> add(Triple(q.say, RectF(x0 + w * i, 0f, x0 + w * (i + 1), top)) { on.tool(q) }) } }
        else { val w = (width - x0 - 44 * d) / max(1, offers.size); offers.forEachIndexed { i, o -> add(Triple(o.text, RectF(x0 + w * i, 0f, x0 + w * (i + 1), top)) { on.offer(o) }) }; add(Triple("More tools", RectF(width - 44 * d, 0f, width.toFloat(), top)) { tools = true; invalidate() }) }
        keys.forEach { k -> add(Triple(said(k.key), RectF(k.x, k.y, k.x + k.w, k.y + k.h)) { if (editing) { chosen = k.key.id; on.chosen(k.key) } else { on.down(k.key); on.key(k.key, if (k.key.isLetter) tapAt(k.cx, k.cy, k.key.out[0]) else null) } }) }
    }
    private var focused = -1
    private val nodes = object : AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
            val at = IntArray(2); getLocationOnScreen(at)
            if (id == HOST_VIEW_ID) { val n = AccessibilityNodeInfo.obtain(this@KeysView); onInitializeAccessibilityNodeInfo(n); n.isClickable = false; parts().indices.forEach { n.addChild(this@KeysView, it) }; return n }
            val q = parts().getOrNull(id) ?: return null; val n = AccessibilityNodeInfo.obtain(this@KeysView, id)
            n.setParent(this@KeysView); n.className = "android.widget.Button"; n.packageName = context.packageName; n.contentDescription = q.first; n.isEnabled = true; n.isVisibleToUser = isShown; n.isClickable = true; n.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
            n.isAccessibilityFocused = focused == id; n.addAction(if (focused == id) AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS else AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
            val b = android.graphics.Rect(); q.second.round(b); @Suppress("DEPRECATION") n.setBoundsInParent(b); b.offset(at[0], at[1]); n.setBoundsInScreen(b); return n
        }
        override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
            if (id == HOST_VIEW_ID) return performAccessibilityAction(action, args)
            when (action) {
                AccessibilityNodeInfo.ACTION_CLICK -> { parts().getOrNull(id)?.third?.invoke() ?: return false; return true }
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> { focused = id; tell(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED); invalidate(); return true }
                AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> { if (focused == id) focused = -1; tell(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED); invalidate(); return true }
            }
            return false
        }
    }
    private fun tell(id: Int, type: Int) { val e = @Suppress("DEPRECATION") AccessibilityEvent.obtain(type); e.packageName = context.packageName; e.className = "android.widget.Button"; e.contentDescription = parts().getOrNull(id)?.first; e.setSource(this, id); parent?.requestSendAccessibilityEvent(this, e) }
    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes
    override fun dispatchHoverEvent(e: MotionEvent): Boolean {
        val i = parts().indexOfFirst { it.second.contains(e.x, e.y) }
        when (e.actionMasked) { MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> if (i >= 0 && i != hovered) { hovered = i; tell(i, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER) }; MotionEvent.ACTION_HOVER_EXIT -> hovered = -1 }
        return i >= 0 || super.dispatchHoverEvent(e)
    }
    private var hovered = -1

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); drop(); fingers.clear(); lives.values.forEach { it.held = false } }

    companion object {
        const val STRIP = 46f; const val ROW = 54f
        private val SAY = mapOf("." to "Full stop", "," to "Comma", "?" to "Question mark", "!" to "Exclamation mark", "@" to "At", "/" to "Slash", "'" to "Apostrophe", "-" to "Dash", "\"" to "Quote", ":" to "Colon", ";" to "Semicolon", "(" to "Open bracket", ")" to "Close bracket", "_" to "Underscore")
    }
}
