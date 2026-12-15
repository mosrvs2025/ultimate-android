package app.ultimate.health

import app.ultimate.core.MotionPrefs
import app.ultimate.core.PulseTempo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/**
 * Pure JVM unit tests for 2.64.0 You magic UI logic:
 * - Glowing orb drag-to-level and position mapping, bloom growth, and reduced-motion stillness
 * - Breathing chakra figure scale/glow and ripple curves under normal vs reduced motion
 * - Staggered bottom-to-top rising light save animation math
 * - Restrained background color mix from today's ratings
 * - Weekly 7-day constellation layout, unlogged days, links, a11y descriptions, and twinkle stillness
 */
class YouMagicUiTest {
    private val today = 20_500L
    private val baseMs = LocalDate.ofEpochDay(today).atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test fun dragRoundingClampsAtEveryStartingLevelAndSurvivesInvalidGeometry() {
        for (start in 1..5) {
            for (steps in -6..6) {
                assertEquals((start + steps).coerceIn(1, 5), OrbMath.verticalDragToLevel(start, -steps * 26f, 26f))
            }
            assertEquals(start, OrbMath.verticalDragToLevel(start, 12.9f, 26f))
            assertEquals(start, OrbMath.verticalDragToLevel(start, -12.9f, 26f))
            assertEquals(start, OrbMath.verticalDragToLevel(start, 30f, Float.NaN))
            assertEquals(5, OrbMath.verticalDragToLevel(start, -Float.MAX_VALUE, 26f))
        }
    }

    @Test fun allSevenPulsesPeakInOrderAndStopAtBothEnds() {
        val centers = ChakraCenter.entries.reversed()
        assertEquals(ChakraCenter.Root, centers.first())
        assertEquals(ChakraCenter.Crown, centers.last())
        val frames = 0..RisingLightMath.DURATION_MS
        val peaks = centers.map { center ->
            fun glow(ms: Int) = RisingLightMath.centerGlow(center, ms.toFloat() / frames.last, false)
            assertEquals(0f, glow(0), 0f)
            assertEquals(0f, glow(frames.last), 0f)
            val peak = frames.maxBy { glow(it) }
            assertTrue(glow(peak) > 0.99f)
            peak
        }
        assertTrue(peaks.zipWithNext().all { (a, b) -> b > a })
        assertTrue(frames.last in 1..1500)
        assertEquals(0f, RisingLightMath.beamAlpha(0f, false), 0f)
        assertEquals(0f, RisingLightMath.beamAlpha(1f, false), 0f)
    }

    @Test fun zeroAnimatorScaleFreezesEveryCenterAndStarThroughoutTheRise() {
        val reduced = !MotionPrefs.on(0f)
        assertTrue(reduced)
        assertTrue(MotionPrefs.on(0.5f))
        for (ms in 0..RisingLightMath.DURATION_MS step 23) {
            val progress = ms.toFloat() / RisingLightMath.DURATION_MS
            assertEquals(0f, RisingLightMath.beamAlpha(progress, reduced), 0f)
            for (center in ChakraCenter.entries) {
                assertEquals(0f, RisingLightMath.centerGlow(center, progress, reduced), 0f)
                assertEquals(ConstellationEngine.STATIC_TWINKLE,
                    ConstellationEngine.twinkle(center.ordinal, ms.toLong(), reduced), 0f)
            }
        }
    }

    @Test fun emptyWeekIgnoresOutsideDatesAndDistinguishesMissingDialFromMissingDay() {
        val entries = listOf(
            JournalEntry("past", today - 7, baseMs, CheckInMode.FullCheckIn, mental = 1),
            JournalEntry("future", today + 1, baseMs, CheckInMode.FullCheckIn, mental = 5),
            JournalEntry("mood", today, baseMs, CheckInMode.QuickMood, emotional = 4),
        )
        val week = ConstellationEngine.buildWeek(entries, today, ConstellationMode.Mental, Locale.US)
        assertEquals((today - 6..today).toList(), week.map { it.day })
        assertTrue(week.all { it.score == null && it.yFraction == ConstellationEngine.EMPTY_Y })
        assertTrue(ConstellationEngine.links(week).isEmpty())
        assertTrue(week.first().a11yDescription.contains("no check-in"))
        assertTrue(week.last().a11yDescription.contains("no mental rating"))
        val mood = ConstellationEngine.buildWeek(entries, today, ConstellationMode.Emotional, Locale.US)
        assertEquals(4.0, mood.last().score!!, 0.0)
        assertTrue(ConstellationEngine.links(mood).isEmpty())
    }

    // ---- Glowing orbs ----

    @Test fun orbVerticalDragUpIncreasesAndDownDecreasesWithClamping() {
        val step = 30f
        assertEquals(3, OrbMath.verticalDragToLevel(3, 0f, step))
        assertEquals(4, OrbMath.verticalDragToLevel(3, -30f, step))
        assertEquals(5, OrbMath.verticalDragToLevel(3, -65f, step))
        assertEquals(5, OrbMath.verticalDragToLevel(3, -500f, step)) // clamped at MAX_LEVEL
        assertEquals(2, OrbMath.verticalDragToLevel(3, 30f, step))
        assertEquals(1, OrbMath.verticalDragToLevel(3, 70f, step))
        assertEquals(1, OrbMath.verticalDragToLevel(3, 400f, step)) // clamped at MIN_LEVEL
        assertEquals(4, OrbMath.verticalDragToLevel(4, Float.NaN, step))
        assertEquals(2, OrbMath.verticalDragToLevel(2, -100f, 0f))
    }

    @Test fun orbPositionToLevelMapsVerticalAndHorizontalAxes() {
        assertEquals(5, OrbMath.verticalPositionToLevel(0f, 100f))
        assertEquals(3, OrbMath.verticalPositionToLevel(50f, 100f))
        assertEquals(1, OrbMath.verticalPositionToLevel(100f, 100f))

        assertEquals(1, OrbMath.horizontalPositionToLevel(0f, 200f))
        assertEquals(3, OrbMath.horizontalPositionToLevel(100f, 200f))
        assertEquals(5, OrbMath.horizontalPositionToLevel(200f, 200f))
    }

    @Test fun orbBloomAndCoreGrowMonotonicallyWithLevel() {
        for (level in 1..4) {
            assertTrue(OrbMath.bloomRadiusFactor(level + 1f) > OrbMath.bloomRadiusFactor(level.toFloat()))
            assertTrue(OrbMath.coreRadiusFactor(level + 1f) > OrbMath.coreRadiusFactor(level.toFloat()))
            assertTrue(OrbMath.bloomAlpha(level + 1, light = false) > OrbMath.bloomAlpha(level, light = false))
            assertTrue(OrbMath.bloomAlpha(level + 1, light = true) > OrbMath.bloomAlpha(level, light = true))
        }
    }

    @Test fun orbBreathScaleHoldsStillUnderReducedMotion() {
        assertEquals(1.0f, OrbMath.breathScale(1_300L, reducedMotion = true), 1e-6f)
        assertEquals(1.0f, OrbMath.breathScale(2_600L, reducedMotion = true), 1e-6f)
        val liveA = OrbMath.breathScale(1_300L, reducedMotion = false)
        val liveB = OrbMath.breathScale(3_900L, reducedMotion = false)
        assertTrue("live orb breath should modulate gently", liveA != liveB)
    }

    // ---- Breathing chakra figure, ripples, rising light ----

    @Test fun chakraFigureBreathAndGlowRespectReducedMotion() {
        assertEquals(PulseTempo.STATIC_LEVEL, chakraBreathPhase(1_500L, reducedMotion = true), 1e-6f)
        assertEquals(1.0f, chakraFigureBreathScale(0.95f, reducedMotion = true), 1e-6f)
        assertEquals(0.0f, chakraFigureGlowAlpha(0.95f, reducedMotion = true, light = false), 1e-6f)
        assertEquals(0.0f, chakraFigureGlowAlpha(0.95f, reducedMotion = true, light = true), 1e-6f)

        val scaleExhale = chakraFigureBreathScale(0.0f, reducedMotion = false)
        val scaleInhale = chakraFigureBreathScale(1.0f, reducedMotion = false)
        assertTrue("inhale scale should exceed exhale scale", scaleInhale > scaleExhale)
        assertTrue("scale modulation should stay subtle", (scaleInhale - scaleExhale) < 0.05f)
        assertTrue(chakraFigureGlowAlpha(1.0f, reducedMotion = false, light = false) > chakraFigureGlowAlpha(0.0f, reducedMotion = false, light = false))
    }

    @Test fun chakraRippleExpandsAndFadesOutAtEndpoints() {
        assertEquals(0f, chakraRippleAlpha(0f), 1e-6f)
        assertEquals(0f, chakraRippleAlpha(1f), 1e-6f)
        assertTrue(chakraRippleAlpha(0.35f) > 0.2f)
        assertTrue(chakraRippleRadiusPx(20f, 0.8f) > chakraRippleRadiusPx(20f, 0.2f))
    }

    @Test fun risingLightTravelsFromRootToCrownWithStaggeredLightUps() {
        assertEquals(ChakraCenter.Root.spineYFraction, RisingLightMath.headYFraction(0f), 1e-4f)
        assertEquals(ChakraCenter.Crown.spineYFraction, RisingLightMath.headYFraction(1f), 1e-4f)
        assertTrue(RisingLightMath.headYFraction(0.5f) < RisingLightMath.headYFraction(0.2f))

        // Early in the rise, Root glows strongly while Crown has not yet lit.
        assertTrue(RisingLightMath.centerGlow(ChakraCenter.Root, 0.14f, reducedMotion = false) > 0.5f)
        assertEquals(0f, RisingLightMath.centerGlow(ChakraCenter.Crown, 0.14f, reducedMotion = false), 1e-6f)

        // Late in the rise, Crown glows while Root has already settled.
        assertTrue(RisingLightMath.centerGlow(ChakraCenter.Crown, 0.82f, reducedMotion = false) > 0.5f)
        assertEquals(0f, RisingLightMath.centerGlow(ChakraCenter.Root, 0.82f, reducedMotion = false), 1e-6f)

        // Under reduced motion, beam and all center glows stay strictly 0.
        assertEquals(0f, RisingLightMath.beamAlpha(0.5f, reducedMotion = true), 1e-6f)
        ChakraCenter.entries.forEach { center ->
            assertEquals(0f, RisingLightMath.centerGlow(center, 0.5f, reducedMotion = true), 1e-6f)
        }
    }

    // ---- Background color mix ----

    @Test fun backgroundMixIsSilentWhenUnloggedAndRestrainedWhenLogged() {
        val emptyMix = YouAtmosphere.computeMix(emptyList(), today, light = false)
        assertFalse(emptyMix.hasReadings)
        assertEquals(0f, emptyMix.washAlpha, 1e-6f)

        val lowDay = listOf(JournalEntry("low", today, baseMs, CheckInMode.FullCheckIn, mental = 1, emotional = 1, physical = 1, spiritual = 1))
        val brightDay = listOf(JournalEntry("hi", today, baseMs, CheckInMode.FullCheckIn, mental = 5, emotional = 5, physical = 5, spiritual = 5))
        val lowMix = YouAtmosphere.computeMix(lowDay, today, light = false)
        val brightMix = YouAtmosphere.computeMix(brightDay, today, light = false)
        val paperMix = YouAtmosphere.computeMix(brightDay, today, light = true)

        assertTrue(lowMix.hasReadings && brightMix.hasReadings && paperMix.hasReadings)
        assertTrue("brighter day should carry slightly stronger wash", brightMix.washAlpha > lowMix.washAlpha)
        assertTrue("dark wash must stay restrained for readability", brightMix.washAlpha in 0.05f..0.16f)
        assertTrue("light paper wash must stay restrained for readability", paperMix.washAlpha in 0.04f..0.12f)

        // Distinct dominant center ratings produce distinct primary colors.
        val heartOnly = listOf(YouJournalMath.chakraDirectEntry(today, ChakraCenter.Heart, 5, baseMs))
        val crownOnly = listOf(YouJournalMath.chakraDirectEntry(today, ChakraCenter.Crown, 5, baseMs))
        assertNotEquals(
            YouAtmosphere.computeMix(heartOnly, today, light = false).primary,
            YouAtmosphere.computeMix(crownOnly, today, light = false).primary,
        )
    }

    // ---- Weekly constellation ----

    @Test fun constellationBuildsSevenDaysWithScoresEmptyPointsLinksAndA11y() {
        val entries = listOf(
            JournalEntry("d-5", today - 5, baseMs - 5 * 86_400_000L, CheckInMode.FullCheckIn, mental = 2, emotional = 2, physical = 2, spiritual = 2),
            JournalEntry("d-4", today - 4, baseMs - 4 * 86_400_000L, CheckInMode.FullCheckIn, mental = 4, emotional = 3, physical = 4, spiritual = 3),
            // today - 3 and today - 2 intentionally empty
            JournalEntry("d-1", today - 1, baseMs - 1 * 86_400_000L, CheckInMode.FullCheckIn, mental = 5, emotional = 4, physical = 4, spiritual = 5),
            JournalEntry("d-0", today, baseMs, CheckInMode.FullCheckIn, mental = 5, emotional = 5, physical = 4, spiritual = 5),
        )

        val stars = ConstellationEngine.buildWeek(entries, today, ConstellationMode.Overall, Locale.US)
        assertEquals(7, stars.size)
        assertEquals(today - 6, stars.first().day)
        assertEquals(today, stars.last().day)
        assertTrue(stars.last().isToday)
        assertTrue(stars.dropLast(1).none { it.isToday })

        // X coordinates strictly increase from left to right.
        for (i in 0 until stars.lastIndex) {
            assertTrue(stars[i + 1].xFraction > stars[i].xFraction)
        }

        // Empty days have null score, EMPTY_Y, and honest a11y description.
        assertNull(stars[0].score)
        assertEquals(ConstellationEngine.EMPTY_Y, stars[0].yFraction, 1e-5f)
        assertTrue(stars[0].a11yDescription.contains("no check-in logged"))

        // Higher score sits higher in sky (smaller yFraction).
        assertTrue(stars[6].yFraction < stars[1].yFraction)
        assertTrue(stars[6].a11yDescription.contains("Today"))
        assertTrue(stars[6].a11yDescription.contains("of 5"))

        // Links connect logged indices: 1->2 (adjacent), 2->5 (bridgedGap), 5->6 (adjacent).
        val links = ConstellationEngine.links(stars)
        assertEquals(3, links.size)
        assertEquals(ConstellationLink(1, 2, bridgedGap = false), links[0])
        assertEquals(ConstellationLink(2, 5, bridgedGap = true), links[1])
        assertEquals(ConstellationLink(5, 6, bridgedGap = false), links[2])

        // Mode filtering isolates Mental dial values accurately.
        val mentalStars = ConstellationEngine.buildWeek(entries, today, ConstellationMode.Mental, Locale.US)
        assertEquals(2.0, mentalStars[1].score!!, 1e-6)
        assertEquals(5.0, mentalStars[6].score!!, 1e-6)
    }

    @Test fun constellationTwinkleHoldsStillUnderReducedMotion() {
        for (i in 0..6) {
            assertEquals(
                ConstellationEngine.STATIC_TWINKLE,
                ConstellationEngine.twinkle(i, elapsedMs = 2_400L, reducedMotion = true),
                1e-6f,
            )
        }
        val t1 = ConstellationEngine.twinkle(0, elapsedMs = 0L, reducedMotion = false)
        val t2 = ConstellationEngine.twinkle(0, elapsedMs = 1_200L, reducedMotion = false)
        assertTrue("live twinkle should vary smoothly", t1 != t2)
        assertTrue(t1 in 0.68f..1.0f && t2 in 0.68f..1.0f)
    }
}
