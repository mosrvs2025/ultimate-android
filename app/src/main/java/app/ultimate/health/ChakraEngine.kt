package app.ultimate.health

/**
 * The seven traditional chakra centers, ordered top-to-bottom along the vertical spine column:
 * Crown -> Third eye -> Throat -> Heart -> Solar plexus -> Sacral -> Root.
 *
 * Used strictly as a personal reflection lens. Clinical Health Connect values (HR, HRV, SpO2, steps, sleep)
 * are never mixed into these reflective levels.
 */
enum class ChakraCenter(
    val id: String,
    val title: String,
    val shortLabel: String,
    val theme: String,
    /** Distinct text glyph/symbol so color is never the only indicator. */
    val glyphSymbol: String,
    /** Traditional chakra color tuned for dark HUD surfaces (never red danger/error styling). */
    val darkColorArgb: Long,
    /** Traditional chakra color tuned for light Paper surfaces with legible contrast. */
    val lightColorArgb: Long,
    /** Vertical position along the ink figure spine (0f = top of canvas, 1f = bottom). */
    val spineYFraction: Float,
) {
    Crown(
        id = "crown",
        title = "Crown",
        shortLabel = "Crown",
        theme = "Meaning & spirit",
        glyphSymbol = "✺",
        darkColorArgb = 0xFFA78BFA,
        lightColorArgb = 0xFF6D28D9,
        spineYFraction = 0.10f,
    ),
    ThirdEye(
        id = "third_eye",
        title = "Third eye",
        shortLabel = "Third eye",
        theme = "Clarity & intuition",
        glyphSymbol = "◈",
        darkColorArgb = 0xFF818CF8,
        lightColorArgb = 0xFF3730A3,
        spineYFraction = 0.21f,
    ),
    Throat(
        id = "throat",
        title = "Throat",
        shortLabel = "Throat",
        theme = "Expression",
        glyphSymbol = "◎",
        darkColorArgb = 0xFF38BDF8,
        lightColorArgb = 0xFF0369A1,
        spineYFraction = 0.34f,
    ),
    Heart(
        id = "heart",
        title = "Heart",
        shortLabel = "Heart",
        theme = "Love & connection",
        glyphSymbol = "✧",
        darkColorArgb = 0xFF34D399,
        lightColorArgb = 0xFF047857,
        spineYFraction = 0.47f,
    ),
    SolarPlexus(
        id = "solar_plexus",
        title = "Solar plexus",
        shortLabel = "Solar",
        theme = "Confidence & energy",
        glyphSymbol = "△",
        darkColorArgb = 0xFFFBBF24,
        lightColorArgb = 0xFFB45309,
        spineYFraction = 0.60f,
    ),
    Sacral(
        id = "sacral",
        title = "Sacral",
        shortLabel = "Sacral",
        theme = "Emotion & creativity",
        glyphSymbol = "☾",
        darkColorArgb = 0xFFFB923C,
        lightColorArgb = 0xFFC2410C,
        spineYFraction = 0.73f,
    ),
    Root(
        id = "root",
        title = "Root",
        shortLabel = "Root",
        theme = "Safety, grounding & stability",
        glyphSymbol = "◇",
        // Warm terracotta / crimson-ochre rather than error red.
        darkColorArgb = 0xFFE07A5F,
        lightColorArgb = 0xFF9A3412,
        spineYFraction = 0.85f,
    );

    companion object {
        fun fromId(id: String): ChakraCenter? = entries.firstOrNull { it.id == id }
    }
}

/** Where a center's displayed level came from today. */
enum class ChakraLevelSource {
    None,
    FromDials,
    DirectRating,
}

/** Computed reflective state of one chakra center for a day. */
data class ChakraReading(
    val center: ChakraCenter,
    /** Reflective level in 1.0..5.0, or null when nothing contributing to this center has been logged today. */
    val level: Double?,
    val source: ChakraLevelSource,
    /** Visual brightness in 0.16f..1.0f (soft unlit outline when [level] is null). */
    val brightness: Float,
    /** Gentle, non-clinical reflection word (never diagnostic, never "blocked"). */
    val toneWord: String,
    /** Plain explanation of what lit this center. */
    val basis: String,
)

/**
 * Pure, documented mapping from the four reflective check-in dials (Mental, Emotional, Physical, Spiritual)
 * and optional direct chakra ratings to the seven chakra centers.
 *
 * Weights per center (renormalized over whichever contributing dials were logged):
 * - Crown (meaning, spirit):           80% Spiritual + 20% Mental
 * - Third eye (clarity, intuition):    75% Mental    + 25% Spiritual
 * - Throat (expression):               50% Mental    + 50% Emotional
 * - Heart (love, connection):          55% Emotional + 45% Spiritual
 * - Solar plexus (confidence, energy): 70% Physical  + 30% Mental
 * - Sacral (emotion, creativity):      75% Emotional + 25% Physical
 * - Root (grounding, stability):       85% Physical  + 15% Spiritual
 *
 * Precedence within a day:
 * - Each entry is processed chronologically (oldest -> newest).
 * - When an entry logs any dial contributing to a center, that center's dial-derived level updates from the
 *   most recent non-null values of its contributing dials.
 * - When an entry contains a direct rating for a center, it sets that center to [ChakraLevelSource.DirectRating].
 * - Whichever happened most recently (direct rating vs a newer dial check-in that touches that center) wins;
 *   if both appear in the same entry, the direct rating wins.
 * - If nothing contributing to a center was logged today, its level stays `null` (quiet outline, never guessed as 0).
 */
object ChakraEngine {
    enum class Dial(val label: String) { Mental("Mental"), Emotional("Emotional"), Physical("Physical"), Spiritual("Spiritual") }

    /** Documented weight table so tests and UI share the exact single source of truth. */
    val WEIGHTS: Map<ChakraCenter, List<Pair<Dial, Double>>> = mapOf(
        ChakraCenter.Crown to listOf(Dial.Spiritual to 0.80, Dial.Mental to 0.20),
        ChakraCenter.ThirdEye to listOf(Dial.Mental to 0.75, Dial.Spiritual to 0.25),
        ChakraCenter.Throat to listOf(Dial.Mental to 0.50, Dial.Emotional to 0.50),
        ChakraCenter.Heart to listOf(Dial.Emotional to 0.55, Dial.Spiritual to 0.45),
        ChakraCenter.SolarPlexus to listOf(Dial.Physical to 0.70, Dial.Mental to 0.30),
        ChakraCenter.Sacral to listOf(Dial.Emotional to 0.75, Dial.Physical to 0.25),
        ChakraCenter.Root to listOf(Dial.Physical to 0.85, Dial.Spiritual to 0.15),
    )

    /** Maps a single set of optional dials (each 1..5) directly to a center's level, or null if none of its dials are set. */
    fun mapDialsToCenter(
        center: ChakraCenter,
        mental: Int?,
        emotional: Int?,
        physical: Int?,
        spiritual: Int?,
    ): Double? {
        val weights = WEIGHTS[center].orEmpty()
        var weightedSum = 0.0
        var totalWeight = 0.0
        for ((dial, w) in weights) {
            val raw = when (dial) {
                Dial.Mental -> mental
                Dial.Emotional -> emotional
                Dial.Physical -> physical
                Dial.Spiritual -> spiritual
            } ?: continue
            val clamped = raw.coerceIn(1, 5).toDouble()
            weightedSum += clamped * w
            totalWeight += w
        }
        if (totalWeight <= 0.0) return null
        return (weightedSum / totalWeight).coerceIn(1.0, 5.0)
    }

    /** Computes today's seven chakra readings strictly from reflective [JournalEntry] records for [day]. */
    fun computeDay(entries: List<JournalEntry>, day: Long): List<ChakraReading> {
        val ordered = YouJournalMath.forDayChronological(entries, day)

        // Track latest non-null dial values as we replay the day chronologically.
        var latestMental: Int? = null
        var latestEmotional: Int? = null
        var latestPhysical: Int? = null
        var latestSpiritual: Int? = null

        val levelByCenter = HashMap<ChakraCenter, Double>()
        val sourceByCenter = HashMap<ChakraCenter, ChakraLevelSource>()

        for (entry in ordered) {
            val touchedDials = HashSet<Dial>()
            entry.mental?.let { latestMental = it.coerceIn(1, 5); touchedDials += Dial.Mental }
            entry.emotional?.let { latestEmotional = it.coerceIn(1, 5); touchedDials += Dial.Emotional }
            entry.physical?.let { latestPhysical = it.coerceIn(1, 5); touchedDials += Dial.Physical }
            entry.spiritual?.let { latestSpiritual = it.coerceIn(1, 5); touchedDials += Dial.Spiritual }

            if (touchedDials.isNotEmpty()) {
                for (center in ChakraCenter.entries) {
                    val weights = WEIGHTS[center].orEmpty()
                    if (weights.any { it.first in touchedDials }) {
                        val computed = mapDialsToCenter(center, latestMental, latestEmotional, latestPhysical, latestSpiritual)
                        if (computed != null) {
                            levelByCenter[center] = computed
                            sourceByCenter[center] = ChakraLevelSource.FromDials
                        }
                    }
                }
            }

            // Direct chakra ratings in this entry take precedence over dial mapping in the same entry.
            for ((center, rating) in entry.chakraRatings) {
                levelByCenter[center] = rating.coerceIn(1, 5).toDouble()
                sourceByCenter[center] = ChakraLevelSource.DirectRating
            }
        }

        return ChakraCenter.entries.map { center ->
            val level = levelByCenter[center]
            val source = sourceByCenter[center] ?: ChakraLevelSource.None
            ChakraReading(
                center = center,
                level = level,
                source = source,
                brightness = brightnessFor(level),
                toneWord = toneWordFor(level),
                basis = basisFor(center, source),
            )
        }
    }

    /** Brightness in 0.16..1.0; unlogged centers remain gently visible as a quiet outline. */
    fun brightnessFor(level: Double?): Float {
        if (level == null) return 0.16f
        val norm = ((level.coerceIn(1.0, 5.0) - 1.0) / 4.0).toFloat()
        return 0.30f + norm * 0.70f
    }

    /** Gentle reflective words only — never diagnostic, never "blocked". */
    fun toneWordFor(level: Double?): String = when {
        level == null -> "Not logged yet"
        level < 1.75 -> "Quiet"
        level < 2.6 -> "Soft"
        level < 3.5 -> "Steady"
        level < 4.35 -> "Warm"
        else -> "Bright"
    }

    private fun basisFor(center: ChakraCenter, source: ChakraLevelSource): String = when (source) {
        ChakraLevelSource.None -> "Tap to reflect directly, or log a check-in"
        ChakraLevelSource.DirectRating -> "Rated directly today"
        ChakraLevelSource.FromDials -> {
            val dials = WEIGHTS[center].orEmpty().joinToString(" + ") { it.first.label }
            "From today's $dials"
        }
    }
}
