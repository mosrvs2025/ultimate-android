package app.ultimate.inlight

import kotlin.math.PI
import kotlin.math.cos

/** Slow breathing, six a minute: in for four seconds, out for six. */
object Breath { const val S = 10.0; const val IN = 4.0
    /** 0 empty, 1 full. */ fun full(t: Double): Double { val x = ((t % S) + S) % S; return if (x < IN) (1 - cos(PI * x / IN)) / 2 else (1 + cos(PI * (x - IN) / (S - IN))) / 2 } }
