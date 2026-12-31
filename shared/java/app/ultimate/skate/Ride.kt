package app.ultimate.skate

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class Kind { Rail, Box, Ramp, Star }

/** Something in the way. [x] is its middle, [z] where it begins; metres. A star hangs at [h]. */
class Thing(val id: Int, val kind: Kind, val x: Float, val z: Float, val w: Float, val len: Float, val h: Float)

enum class Beat { Push, Pop, Land, Grind, Star, Bail, Bank, Over }

/**
 * One run on the board: a wide open place that is made up as you go, so there is always something ahead. Pure, and the same on the phone, the
 * watch and the big screen, which only gets to see it.
 */
class Ride(seed: Long = System.nanoTime(), private val limit: Float = 90f) {
    enum class Phase { Ready, Go, Down, Over }
    var phase = Phase.Ready; private set
    var x = 0f; private set
    var y = 0f; private set
    var z = 0f; private set
    /** Which way it rolls: 0 is straight ahead, to the right is more. */ var head = 0f; private set
    var speed = 0f; private set
    /** How the board is turned right now, tricks and hand together, in radians. */ var roll = 0f; private set
    var pitch = 0f; private set
    var yaw = 0f; private set
    /** How far he is above the board. */ var hop = 0f; private set
    /** How far he has tumbled, from 0 to 1, once he fell off. */ val fall get() = if (phase == Phase.Down) (down / DOWN).coerceIn(0f, 1f) else 0f
    var left = limit; private set
    var score = 0; private set
    var grinding = false; private set
    var manual = false; private set
    var air = false; private set
    /** The tricks since you last rolled along calmly. They only count once you do. */ val combo = ArrayList<String>()
    val worth get() = points.toInt() * combo.size.coerceAtLeast(1)
    /** What just happened, in words, and for how much longer it stays. */ var said = ""; private set
    var saidFor = 0f; private set
    var best = ""; private set
    var bestWorth = 0; private set
    val things = ArrayList<Thing>()
    /** What to hear and feel, oldest first. Whoever plays it takes it out. */ val beats = ArrayDeque<Beat>()

    private val luck = Random(seed); private var ids = 0; private var made = 14f; private var stretch = 0
    private var vy = 0f; private var down = 0f; private var points = 0f; private var quiet = 0f; private var rail: Thing? = null; private var slip = 0f; private var tail = 0f
    private val owed = FloatArray(3); private val asked = FloatArray(3); private val turned = FloatArray(3); private var hand = 0f; private var up = 0f

    init { ahead() }

    fun start() { if (phase != Phase.Ready) return; phase = Phase.Go; speed = 4f }

    /** A foot on the ground. */
    fun push() { if (phase != Phase.Go || air || grinding) return; speed = minOf(speed + 2f, FASTEST); beats += Beat.Push }

    fun jump() = trick(Flick(Trick.Ollie, 1, 0))

    /** From the ground it begins with a jump; up there, one more can follow. */
    fun trick(f: Flick) {
        if (phase != Phase.Go) return
        if (!air) { vy = JUMP + (if (f.trick == Trick.Ollie && f.turns > 1) 1.3f else 0f); air = true; if (grinding) y += 0.02f; grinding = false; rail = null; manual = false; beats += Beat.Pop; if (f.trick == Trick.Ollie) { got(if (f.turns > 1) "High ollie" else "Ollie", Trick.Ollie.points * f.turns); return } }
        else if (f.trick == Trick.Ollie) return
        // Only if it can still be done before the ground is there.
        val axis = when (f.trick) { Trick.FrontFlip -> 0; Trick.Shuvit -> 2; else -> 1 }
        val far = when (f.trick) { Trick.Shuvit -> PI.toFloat() * f.turns * f.side; Trick.FrontFlip -> -TURN; else -> TURN * f.turns * f.side }
        owed[axis] += far; asked[axis] += abs(far); beats += Beat.Pop
        got(when { f.trick == Trick.Shuvit && f.turns > 1 -> "360 shuvit"; f.turns > 1 -> "Double ${f.trick.label.lowercase()}"; else -> f.trick.label }, f.trick.points * f.turns)
    }

    /** What was done twice in a row is worth less. */
    private fun got(name: String, worth: Number) { points += worth.toFloat() / (1 + combo.count { it == name }); combo += name; quiet = 0f; say(combo.takeLast(3).joinToString(" + "), 1.6f) }
    private fun say(t: String, s: Float) { said = t; saidFor = s }

    fun step(dt: Float, lean: Float, nose: Float) { val n = maxOf(1, Math.ceil(dt * 120.0).toInt()); repeat(n) { tick(dt / n, lean, nose) } }

    private fun tick(dt: Float, lean: Float, nose: Float) {
        saidFor = maxOf(0f, saidFor - dt); hand += (lean.coerceIn(-1.2f, 1.2f) - hand) * ease(dt, 16f); up += (nose.coerceIn(-0.9f, 0.9f) - up) * ease(dt, 16f)
        when (phase) {
            Phase.Ready -> { roll = hand; pitch = up; return }
            Phase.Over -> { speed *= exp(-2.5f * dt); go(dt); roll = hand * 0.4f; pitch = 0f; if (air) fly(dt); return }
            Phase.Down -> { down += dt; if (y > 0 && ground(x, z) < y) { vy -= G * dt; y = maxOf(ground(x, z), y + vy * dt) }; if (down >= DOWN) stand(); clock(dt); return }
            Phase.Go -> Unit
        }
        // Tricks first: what's owed is turned at a steady pace (twice that at most, so asking for ever more ends in a fall), and he is off the board for as long.
        for (i in 0..2) if (owed[i] != 0f) { val s = minOf(abs(owed[i]), SPIN[i] * dt * (asked[i] / TURN).coerceIn(1f, 2f)); val d = if (owed[i] > 0) s else -s; owed[i] -= d; turned[i] += d }
        val spin = owed.any { abs(it) > 0.05f }; hop += ((if (spin) 0.5f else 0f) - hop) * ease(dt, if (spin) 9f else 14f)
        val to = if (grinding) 0f else (hand * 1.15f).coerceIn(-MOST, MOST); head += (to - head) * ease(dt, if (air) 0.8f else 3.2f)
        speed = (speed - speed * 0.05f * dt).coerceAtLeast(3f)
        val before = ground(x, z); val was = z; val side = x; go(dt); val g = ground(x, z)
        if (air) fly(dt) else if (grinding) slide(dt) else roll(dt, before, g, was)
        // It stops in front of what it hit, and not in it.
        if (phase != Phase.Go) { if (ground(x, z) > y + 0.05f) { x = side; z = was }; clock(dt); return }
        roll = hand * (if (air) 0.8f else 0.45f) + turned[1]; pitch = (if (manual || air) up else up * 0.25f) + turned[0] + if (!air && !grinding && on(Kind.Ramp)) 0.35f else 0f; yaw = turned[2]
        for (t in things) if (t.kind == Kind.Star && t.id !in taken && abs(t.x - x) < 0.9f && abs(t.z - z) < 0.6f && abs(t.h - (y + 0.5f)) < 0.95f) { taken += t.id; score += 25; beats += Beat.Star }
        clock(dt); ahead()
    }
    val taken = HashSet<Int>()

    private fun clock(dt: Float) { if (phase == Phase.Over) return; left -= dt; if (left <= 0 && !air && !grinding) { left = 0f; if (phase == Phase.Go) bank(); phase = Phase.Over; beats += Beat.Over } else left = maxOf(0f, left) }
    private fun go(dt: Float) { x += speed * sin(head) * dt; z += speed * cos(head) * dt }

    private fun roll(dt: Float, before: Float, g: Float, was: Float) {
        if (g > y + 0.16f) return bail("Ouch")
        if (things.any { it.kind == Kind.Rail && abs(it.x - x) < 0.13f && was < it.z && z >= it.z }) return bail("Ouch, the rail")
        if (g < y - 0.05f) { air = true; vy = 0f; if (things.any { it.kind == Kind.Ramp && z >= it.z + it.len && was <= it.z + it.len + 0.2f && abs(it.x - x) < it.w / 2 }) { vy = 3.4f + speed * 0.24f; beats += Beat.Pop; got("Air", 60) }; return }
        y = g
        if (up in 0.3f..0.85f) { tail += dt; if (tail > 0.35f && tail < 3.5f) { if (!manual) { manual = true; got("Manual", 40) }; points += 70 * dt; quiet = 0f } else manual = false } else { tail = 0f; manual = false }
        if (combo.isNotEmpty() && !manual) { quiet += dt; if (quiet > 1.1f) bank() }
    }

    private fun fly(dt: Float) {
        val was = y; vy -= G * dt; y += vy * dt; if (vy > 0) return; if (phase == Phase.Over) { if (y <= ground(x, z)) { y = ground(x, z); air = false }; return }
        things.firstOrNull { it.kind == Kind.Rail && abs(it.x - x) < CATCH && z > it.z - 0.2f && z < it.z + it.len - 0.3f && was >= it.h && y <= it.h + 0.04f }?.let { r ->
            if (unfinished()) return bail("Not quite round"); settle(); rail = r; grinding = true; air = false; y = r.h; vy = 0f; slip = 0f; beats += Beat.Grind; got("Grind", 80); return }
        val g = ground(x, z); if (y > g) return
        // Down beside something high: into its side, and not onto it.
        if (was < g - 0.25f) return bail("Ouch")
        if (unfinished()) return bail("Not quite round")
        if (abs(hand) > 0.85f) return bail("Keep it level")
        y = g; vy = 0f; air = false; settle(); quiet = 0f; beats += Beat.Land
    }

    private fun slide(dt: Float) {
        val r = rail ?: return; x += (r.x - x) * ease(dt, 14f); y = r.h; points += 110 * dt; quiet = 0f; slip = if (abs(hand) > 0.6f) slip + dt else 0f
        if (z > r.z + r.len) { grinding = false; rail = null; air = true; vy = 0.8f } else if (slip > 0.25f) { grinding = false; rail = null; air = true; vy = 0.4f; x += if (hand > 0) CATCH + 0.02f else -CATCH - 0.02f }
    }

    private fun unfinished() = owed[0].let(::abs) > 0.9f || abs(owed[1]) > 0.9f || abs(owed[2]) > 0.9f
    private fun settle() { owed.fill(0f); asked.fill(0f); turned.fill(0f) }
    private fun bank() { if (combo.isEmpty()) return; val w = worth; score += w; if (w > bestWorth) { bestWorth = w; best = combo.joinToString(" + ") }; say(if (combo.size > 1) "+$w  ×${combo.size}" else "+$w", 1.3f); combo.clear(); points = 0f; quiet = 0f; beats += Beat.Bank }
    private fun bail(why: String) { phase = Phase.Down; down = 0f; combo.clear(); points = 0f; speed = 0f; vy = 0f; air = false; grinding = false; rail = null; manual = false; beats += Beat.Bail; say(why, 1.2f) }
    private fun stand() { phase = Phase.Go; settle(); hop = 0f; vy = 0f; head = 0f; speed = 3.5f; things.filter { it.kind != Kind.Star && z > it.z - 1.2f && z < it.z + it.len && abs(it.x - x) < it.w / 2 + 0.4f }.maxByOrNull { it.z + it.len }?.let { z = it.z + it.len + 0.6f }; y = 0f }

    private fun on(k: Kind) = things.any { it.kind == k && z in it.z..it.z + it.len && abs(it.x - x) < it.w / 2 }
    /** How high the ground is there. Rails aren't ground. */
    fun ground(x: Float, z: Float): Float { var g = 0f; for (t in things) if ((t.kind == Kind.Box || t.kind == Kind.Ramp) && z >= t.z && z <= t.z + t.len && abs(t.x - x) < t.w / 2) g = maxOf(g, if (t.kind == Kind.Box) t.h else t.h * (z - t.z) / t.len); return g }

    private fun put(k: Kind, x: Float, z: Float, w: Float, len: Float, h: Float) { things += Thing(++ids, k, x, z, w, len, h) }
    /** Always near where you are, so that nobody rides off into nothing. */
    private fun ahead() {
        things.removeAll { it.z + it.len < z - 8f }
        while (made < z + SEE) {
            val n = stretch++; val x = this.x + (made - z) * sin(head) * 0.5f + if (n < 2) 0f else (luck.nextFloat() * 2 - 1) * 3.6f; val z = made + 8f
            val what = when (n) { 0 -> 2; 1 -> 0; else -> luck.nextInt(5) }
            when (what) {
                0 -> { val l = 8f + luck.nextFloat() * 7; put(Kind.Rail, x, z, 0.12f, l, 0.5f); for (i in 1..4) put(Kind.Star, x, z + l * i / 5, 0f, 0f, 1.1f); made = z + l }
                1 -> { val l = 5f + luck.nextFloat() * 5; put(Kind.Box, x, z, 2.4f, l, 0.45f); for (i in 1..3) put(Kind.Star, x, z + l * i / 4, 0f, 0f, 1.05f); made = z + l }
                2 -> { put(Kind.Ramp, x, z, 2.6f, 2.8f, 0.95f); for (i in 0..4) { val t = 0.2f + i * 0.22f; put(Kind.Star, x, z + 2.8f + t * 6.5f, 0f, 0f, 1.45f + 5f * t - G / 2 * t * t) }; made = z + 9f }
                // Up the ramp and over to a rail, for whoever is quick enough.
                3 -> { put(Kind.Ramp, x, z, 2.6f, 2.8f, 0.95f); put(Kind.Rail, x, z + 8.5f, 0.12f, 9f, 0.6f); for (i in 1..3) put(Kind.Star, x, z + 9f + i * 2.4f, 0f, 0f, 1.2f); made = z + 18f }
                else -> { for (i in 0..5) put(Kind.Star, x + sin(i * 0.9f) * 1.6f, z + i * 2f, 0f, 0f, 0.5f); made = z + 10f }
            }
            // Something at the side now and then, so the place isn't empty.
            if (luck.nextBoolean()) { val s = if (luck.nextBoolean()) 1 else -1; put(Kind.Box, x + s * (6f + luck.nextFloat() * 6), z + luck.nextFloat() * 5, 1.5f + luck.nextFloat() * 2, 2f + luck.nextFloat() * 3, 0.5f + luck.nextFloat() * 2.4f) }
        }
    }

    companion object {
        const val SEE = 85f; const val G = 9f; const val JUMP = 4.7f; const val FASTEST = 12f; const val DOWN = 1.3f; private const val MOST = 0.8f; private const val CATCH = 0.55f; private const val TURN = (2 * PI).toFloat()
        private val SPIN = floatArrayOf(10f, 13f, 9f)
        private fun ease(dt: Float, k: Float) = 1f - exp(-k * dt)
    }
}
