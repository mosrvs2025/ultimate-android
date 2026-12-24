package app.ultimate.play

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One round thing on the table: an app, or the helper himself. In dp and seconds. */
class Disc(var x: Float, var y: Float, val r: Float, val mass: Float = 1f) {
    var vx = 0f; var vy = 0f; /** Out of the game: in a pocket, or knocked down and cleared away. */ var out = false; /** How far it has rolled round, in degrees. */ var turn = 0f
    /** Seconds since it went out, for the drawing. */ var gone = 0f; var hitAt = 99f; /** Seconds since it was put (back) on the table. */ var born = 1f
    val speed get() = hypot(vx, vy)
    fun put(px: Float, py: Float) { x = px; y = py; vx = 0f; vy = 0f; if (out) born = 0f; out = false; gone = 0f }
}

/** What happened in a step, for the buzz and what he says. */
enum class Hit { Knock, Wall, Down, Scratch, Basket, Swish, Rim, Miss, Strike, Spare, /** Every app lit. */ All, Gutter, Turn, Over }

enum class GameKind(val label: String) { Pool("Pool"), Hoops("Hoops"), Bowling("Bowling") }

object GameMath {
    /** Two of them bump. How hard, or 0. */
    fun bump(a: Disc, b: Disc, bounce: Float = 0.94f): Float {
        val dx = b.x - a.x; val dy = b.y - a.y; val d = hypot(dx, dy); val reach = a.r + b.r; if (d >= reach) return 0f
        val nx = if (d > 0.001f) dx / d else 0f; val ny = if (d > 0.001f) dy / d else 1f; val all = a.mass + b.mass
        val deep = reach - d; a.x -= nx * deep * b.mass / all; a.y -= ny * deep * b.mass / all; b.x += nx * deep * a.mass / all; b.y += ny * deep * a.mass / all
        val along = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny; if (along <= 0f) return 0f
        val j = (1f + bounce) * along / (1f / a.mass + 1f / b.mass); a.vx -= j / a.mass * nx; a.vy -= j / a.mass * ny; b.vx += j / b.mass * nx; b.vy += j / b.mass * ny
        if (along > 40f) { a.hitAt = 0f; b.hitAt = 0f }; return along
    }
    /** It rolls: slower by [rub] dp a second every second, and stops. */
    fun roll(d: Disc, dt: Float, rub: Float) { val s = d.speed; if (s > 0f) { val k = max(0f, s - (rub + s * 0.35f) * dt) / s; d.vx *= k; d.vy *= k }; d.x += d.vx * dt; d.y += d.vy * dt; d.turn += (d.vx + d.vy * 0.3f) * dt / d.r * 57.3f }
    /** A triangle of ten, or as many as there are, pointing at ([x], [y]) and growing away upwards. */
    fun rack(n: Int, x: Float, y: Float, gap: Float): List<Pair<Float, Float>> { val all = ArrayList<Pair<Float, Float>>(); var row = 0
        while (all.size < n) { for (k in 0..row) if (all.size < n) all += x + (k - row / 2f) * gap to y - row * gap * 0.87f; row++ }; return all }
    /** Bowling, as it is counted everywhere, for [frames] frames. */
    fun bowling(rolls: List<Int>, frames: Int = 10): Int { var i = 0; var sum = 0
        repeat(frames) { if (i >= rolls.size) return sum; fun at(k: Int) = rolls.getOrElse(k) { 0 }
            if (at(i) == 10) { sum += 10 + at(i + 1) + at(i + 2); i++ } else { val two = at(i) + at(i + 1); sum += two + if (two == 10) at(i + 2) else 0; i += 2 } }
        return sum }
}

/** A game on a field [w] by [h]. [all] are the apps in it, [ball] is the helper. */
sealed class Game(val kind: GameKind, val w: Float, val h: Float) {
    abstract val ball: Disc; abstract val all: List<Disc>; val hits = ArrayList<Hit>()
    var over = false; protected set
    /** Whether he can be thrown now. */ abstract val ready: Boolean
    /** Thrown with this speed, in dp a second. */ abstract fun shoot(vx: Float, vy: Float)
    protected abstract fun tick(dt: Float); abstract val score: Int; abstract val line: String
    /** Whether less is better. */ open val low = false
    fun step(raw: Float) { val dt = raw.coerceIn(0f, 0.05f); val n = max(1, (dt * 480).toInt()); repeat(n) { tick(dt / n) }; for (d in all + ball) { d.hitAt += dt; d.born += dt; if (d.out) d.gone += dt } }
}

/** The apps are the balls and he is the white one. Clear the table in as few shots as you can. */
class Pool(w: Float, h: Float, count: Int) : Game(GameKind.Pool, w, h) {
    private val r = min(w * 0.056f, 24f); override val ball = Disc(w / 2, h * 0.76f, r * 1.06f, 1.1f)
    override val all = GameMath.rack(count, w / 2, h * 0.36f, r * 2.04f).map { Disc(it.first, it.second, r) }
    val pocket = r * 1.55f; val pockets = listOf(5f to 5f, w - 5f to 5f, 0f to h / 2, w to h / 2, 5f to h - 5f, w - 5f to h - 5f)
    var shots = 0; private set; private var moving = false; private var sunk = 0; override val low = true
    override val ready get() = !moving && !over; override val score get() = shots
    override val line get() = "${all.count { !it.out }} to go · $shots ${if (shots == 1) "shot" else "shots"}"
    override fun shoot(vx: Float, vy: Float) { if (!ready) return; val s = hypot(vx, vy); if (s < 60f) return; val k = min(1f, MOST / s); ball.vx = vx * k; ball.vy = vy * k; shots++; moving = true; sunk = 0 }
    override fun tick(dt: Float) {
        if (!moving) return; val live = (all + ball).filter { !it.out }
        for (d in live) { GameMath.roll(d, dt, 150f); if (pockets.any { (x, y) -> hypot(d.x - x, d.y - y) < pocket }) { d.out = true; d.gone = 0f; d.vx = 0f; d.vy = 0f; if (d === ball) hits += Hit.Scratch else { sunk++; hits += Hit.Down }; continue }
            val s = d.speed; if (d.x < d.r) { d.x = d.r; d.vx = abs(d.vx) * 0.82f; if (s > 120) hits += Hit.Wall } else if (d.x > w - d.r) { d.x = w - d.r; d.vx = -abs(d.vx) * 0.82f; if (s > 120) hits += Hit.Wall }
            if (d.y < d.r) { d.y = d.r; d.vy = abs(d.vy) * 0.82f; if (s > 120) hits += Hit.Wall } else if (d.y > h - d.r) { d.y = h - d.r; d.vy = -abs(d.vy) * 0.82f; if (s > 120) hits += Hit.Wall } }
        for (i in live.indices) for (j in i + 1 until live.size) if (!live[i].out && !live[j].out && GameMath.bump(live[i], live[j]) > 60f) hits += Hit.Knock
        if (live.all { it.out || it.speed < 4f }) { live.forEach { it.vx = 0f; it.vy = 0f }; moving = false
            // In a pocket himself: he comes back, and it costs a shot.
            if (ball.out) { shots++; back() }; if (all.all { it.out }) { over = true; hits += Hit.Over } else hits += if (sunk > 0) Hit.Turn else Hit.Miss }
    }
    private fun back() { var y = h * 0.76f; var x = w / 2; var k = 0; while (all.any { !it.out && hypot(it.x - x, it.y - y) < it.r + ball.r + 2 } && k < 40) { k++; x = w / 2 + (if (k % 2 == 0) 1 else -1) * k * r * 0.5f; if (x < ball.r || x > w - ball.r) { x = w / 2; y -= r } }; ball.put(x, y) }
    /** Where he would go that way: how far until he touches something, and which app that is. */
    fun aim(dx: Float, dy: Float): Pair<Float, Disc?> { val l = hypot(dx, dy); if (l < 0.001f) return 0f to null; val ux = dx / l; val uy = dy / l; var best = Float.MAX_VALUE; var hit: Disc? = null
        if (ux > 0) best = min(best, (w - ball.r - ball.x) / ux) else if (ux < 0) best = min(best, (ball.r - ball.x) / ux); if (uy > 0) best = min(best, (h - ball.r - ball.y) / uy) else if (uy < 0) best = min(best, (ball.r - ball.y) / uy)
        for (d in all) if (!d.out) { val ox = d.x - ball.x; val oy = d.y - ball.y; val along = ox * ux + oy * uy; if (along <= 0) continue; val off = ox * ox + oy * oy - along * along; val reach = d.r + ball.r; if (off >= reach * reach) continue; val at = along - sqrt(reach * reach - off); if (at < best) { best = max(0f, at); hit = d } }
        return best to hit }
    companion object { const val MOST = 1_900f }
}

/** He is the ball, the apps are the backboard. Every basket lights one up; 45 seconds from the first throw. */
class Hoops(w: Float, h: Float, count: Int) : Game(GameKind.Hoops, w, h) {
    override val ball = Disc(w / 2, h * 0.84f, min(w * 0.085f, 34f)); val rimY = h * 0.33f; val half = ball.r * 1.62f; var hoopX = w / 2; private set
    private val n = min(count, 8); private val cell = min(w * 0.15f, 62f); private val place = List(n) { k -> val row = k / 4; val inRow = min(4, n - row * 4); (k % 4 - (inRow - 1) / 2f) * cell to rimY - cell * 0.85f - (((n - 1) / 4) - row) * cell }
    override val all = place.map { (x, y) -> Disc(w / 2 + x, y, cell * 0.43f) }; val lit = BooleanArray(n)
    var points = 0; private set; var left = TIME; private set; var run = 0; private set; private var baskets = 0; private var flying = false; private var clean = true; private var scored = false; private var t = 0f; private var started = false; private var back = 0f
    override val ready get() = !flying && !over; override val score get() = points; override val line get() = "$points · ${kotlin.math.ceil(left).toInt()} s" + if (run > 1) " · $run in a row" else ""
    val up get() = flying && ball.vy < 0f
    override fun shoot(vx: Float, vy: Float) { if (!ready || vy > -250f) return; started = true; flying = true; clean = true; scored = false
        // Up he always gets there; how hard decides how high above it, and the way you flick decides where.
        val need = sqrt(2 * G * (ball.y - rimY + ball.r * 1.6f)); ball.vy = -need * (1f + (min(-vy, 4_500f) / 4_500f) * 0.16f); val far = ball.y - rimY; val fly = -ball.vy / G + sqrt(2 * max(0f, ball.vy * ball.vy / (2 * G) - far) / G); ball.vx = (vx / -vy).coerceIn(-1.1f, 1.1f) * far / fly }
    override fun tick(dt: Float) {
        t += dt; val far = min(1f, baskets / 9f) * (w / 2 - half - 12f - cell * 0.6f).coerceAtLeast(0f); hoopX = w / 2 + far * sin(t * (0.9f + min(baskets, 20) * 0.035f)); all.forEachIndexed { i, d -> d.x = hoopX + place[i].first; d.y = place[i].second }
        if (started && !over) { left -= dt; if (left <= 0f) { left = 0f; if (!flying) end() } }
        if (!flying) { if (back > 0f) back -= dt; return }
        val was = ball.y; ball.vy += G * dt; ball.x += ball.vx * dt; ball.y += ball.vy * dt; ball.turn += ball.vx * dt / ball.r * 57.3f
        if (ball.x < ball.r) { ball.x = ball.r; ball.vx = abs(ball.vx) * 0.7f; hits += Hit.Wall } else if (ball.x > w - ball.r) { ball.x = w - ball.r; ball.vx = -abs(ball.vx) * 0.7f; hits += Hit.Wall }
        // The rim is only there for him on the way down: on the way up he is in front of it.
        if (ball.vy > 0f) { for (s in intArrayOf(-1, 1)) { val dx = ball.x - (hoopX + s * half); val dy = ball.y - rimY; val d = hypot(dx, dy); val reach = ball.r + 4f; if (d < reach && d > 0.01f && !scored) { val nx = dx / d; val ny = dy / d; ball.x += nx * (reach - d); ball.y += ny * (reach - d); val a = ball.vx * nx + ball.vy * ny; if (a < 0) { ball.vx -= 1.55f * a * nx; ball.vy -= 1.55f * a * ny; clean = false; if (a < -80f) hits += Hit.Rim } } }
            if (!scored && was <= rimY && ball.y > rimY && abs(ball.x - hoopX) < half) { scored = true; baskets++; run++; points += if (clean) 3 else 2; hits += if (clean) Hit.Swish else Hit.Basket; ball.vx *= 0.25f; ball.vy *= 0.55f
                val dark = lit.indices.filter { !lit[it] }; if (dark.isNotEmpty()) { lit[dark[0]] = true; all[dark[0]].hitAt = 0f; if (dark.size == 1) { points += 5; lit.fill(false); hits += Hit.All } } } }
        if (ball.y > h + ball.r * 1.5f) { if (!scored) { run = 0; hits += Hit.Miss }; flying = false; ball.put(w * (0.3f + 0.4f * ((baskets * 0.618f + 0.5f) % 1f)), h * 0.84f); if (left <= 0f) end() }
    }
    private fun end() { if (!over) { over = true; hits += Hit.Over } }
    companion object { const val TIME = 45f; const val G = 1_700f }
}

/** Ten apps for pins, he is the ball. Five frames. */
class Bowling(w: Float, h: Float, count: Int) : Game(GameKind.Bowling, w, h) {
    val lane = min(w * 0.86f, 360f); val leftX = (w - lane) / 2; private val gap = lane * 0.205f; private val home = GameMath.rack(10, w / 2, h * 0.30f, gap)
    override val ball = Disc(w / 2, h * 0.84f, min(lane * 0.105f, 36f), 5f); override val all = home.map { (x, y) -> Disc(x, y, gap * 0.36f) }; val apps = max(1, count)
    val rolls = ArrayList<Int>(); private var rolling = false; private var t = 0f; private var stood = 10; var frame = 0; private set; private var second = false; private var gutter = false
    override val ready get() = !rolling && !over; override val score get() = GameMath.bowling(rolls, FRAMES)
    override val line get() = "Frame ${min(frame + 1, FRAMES)} of $FRAMES · $score"
    override fun shoot(vx: Float, vy: Float) { if (!ready || vy > -250f) return; val s = hypot(vx, vy); val go = (s * 0.5f).coerceIn(750f, 1_900f) / s; ball.vx = vx * go; ball.vy = vy * go; rolling = true; t = 0f; gutter = false }
    /** Moved well off its spot: it is down. */
    fun down(i: Int) = all[i].out || hypot(all[i].x - home[i].first, all[i].y - home[i].second) > all[i].r * 0.45f
    override fun tick(dt: Float) {
        if (!rolling) return; t += dt; GameMath.roll(ball, dt, 12f)
        // Off the side of the lane he rolls along the gutter, past everything.
        if (!gutter && (ball.x < leftX || ball.x > leftX + lane) && ball.y > h * 0.1f) { gutter = true; hits += Hit.Gutter }
        if (gutter) { ball.vx = 0f; ball.x = if (ball.x < w / 2) leftX - ball.r * 0.35f else leftX + lane + ball.r * 0.35f; ball.vy = min(ball.vy, -600f) }
        val pins = all.filter { !it.out }; for (p in pins) { GameMath.roll(p, dt, 420f); if (p.x < leftX + p.r) { p.x = leftX + p.r; p.vx = abs(p.vx) * 0.5f } else if (p.x > leftX + lane - p.r) { p.x = leftX + lane - p.r; p.vx = -abs(p.vx) * 0.5f } }
        if (!gutter) for (p in pins) if (GameMath.bump(ball, p, 0.55f) > 50f) hits += Hit.Knock
        for (i in pins.indices) for (j in i + 1 until pins.size) if (GameMath.bump(pins[i], pins[j], 0.7f) > 50f) hits += Hit.Knock
        if (ball.y < -ball.r * 2 && (t > 1.2f && pins.all { it.speed < 25f } || t > 4f) || t > 7f) count()
    }
    private fun count() { rolling = false; val up = all.indices.count { !down(it) }; val fell = stood - up; rolls += fell; stood = up; for (i in all.indices) if (!all[i].out && down(i)) { all[i].out = true; all[i].gone = 0f }
        val last = frame == FRAMES - 1; val mine = rolls.size - lastStart
        if (up == 0) hits += if (!second || last && fell == 10) Hit.Strike else Hit.Spare
        ball.put(w / 2, h * 0.84f)
        // The last frame gives you the extra balls a strike or a spare has earned.
        if (last) { val f = rolls.subList(lastStart, rolls.size); if (mine == 3 || mine == 2 && f[0] != 10 && f[0] + f[1] < 10) { over = true; hits += Hit.Over } else { if (up == 0) set(); second = up != 0; hits += Hit.Turn } }
        else if (up == 0 || second) { frame++; second = false; lastStart = rolls.size; set(); hits += Hit.Turn } else { second = true; hits += Hit.Turn }
    }
    private var lastStart = 0
    private fun set() { all.forEachIndexed { i, d -> d.put(home[i].first, home[i].second); d.turn = 0f }; stood = 10 }
    companion object { const val FRAMES = 5 }
}

/** What he says about it. Never the same thing twice in a row. */
object GameTalk {
    private val lines = mapOf(
        Hit.Down to listOf("Got one!", "Down it goes!", "Bye bye, app", "That one had it coming"), Hit.Scratch to listOf("Glub. Wrong hole!", "I fell in!", "It's dark in there"),
        Hit.Basket to listOf("Two points!", "In!", "Counts!"), Hit.Swish to listOf("SWISH!", "Nothing but net!", "Didn't touch a thing!"), Hit.Miss to listOf("So close!", "Next one", "The wind did that", "We don't talk about that one"),
        Hit.All to listOf("Every app is lit! Five more points"), Hit.Strike to listOf("STRIKE!", "ALL of them!", "I am a wrecking ball!"), Hit.Spare to listOf("Spare! Nice pick-up", "Cleaned up!"), Hit.Gutter to listOf("Not the gutter!", "Wheee... wrong lane"),
        Hit.Over to listOf("Again? Again!", "Good game!", "I'm dizzy. Best day ever"))
    private var last = ""
    fun say(h: Hit, random: kotlin.random.Random = kotlin.random.Random): String? = lines[h]?.let { all -> (all - last).ifEmpty { all }.random(random).also { last = it } }
    fun all(h: Hit) = lines[h].orEmpty()
    fun hello(k: GameKind) = when (k) { GameKind.Pool -> "I'm the white one. Pull me back and let go"; GameKind.Hoops -> "Flick me up into the hoop!"; GameKind.Bowling -> "Your apps are the pins. Roll me!" }
}
