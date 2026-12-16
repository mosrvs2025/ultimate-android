package app.ultimate.health

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneOffset

class YouTrendsTest {
    private val math = YouTrendsMath
    private val entries = (1L..10L).map { day ->
        JournalEntry("day-$day", day, day * 86_400_000L, CheckInMode.FullCheckIn,
            physical = if (day <= 5) 2 else 4, practice = if (day > 5) "Swim" else null)
    }
    private val days = entries.map { HealthDay(it.day, sleepMin = it.physical!! * 120L, steps = it.day * 100) }
    private val sleep = setOf(PassiveSignal.Sleep)

    @Test fun averagesByDayPreserveGapsAndPreferDirectRatings() {
        val last = entries.last()
        val data = entries.take(8) + last + last.copy(physical = 2, chakraRatings = mapOf(ChakraCenter.Root to 1))
        for (range in TrendRange.entries) {
            val summary = math.summarize(data, TrendSeries.Physical, range, 10)
            assertEquals(range.days, summary.points.size)
            assertNull(summary.points[range.days - 2].value)
            assertEquals(3.0, summary.points.last().value!!, 0.0)
            assertEquals(1.0, math.dailyMeans(data, TrendSeries.Root).getValue(10L), 0.0)
            assertEquals(TrendDirection.Rising, summary.direction)
            val description = math.contentDescription(summary)
            assertTrue(description.contains(range.label) && description.contains("average") && description.contains("rising"))
        }
    }

    @Test fun correlationsNeedTenDistinctSameDayPairsAndGrantedSignal() {
        assertTrue(math.insights(entries.take(9), days, sleep, TrendRange.Month, 10).isEmpty())
        assertTrue(math.correlations(entries, days, emptySet(), TrendRange.Month, 10).isEmpty())
        assertTrue(math.correlations(entries, days.drop(1) + days.last(), sleep, TrendRange.Month, 10).isEmpty())
        assertNull(math.pearson(List(10) { 1.0 }, days.map { it.day.toDouble() }))
        val insight = math.insights(entries, days, sleep, TrendRange.Month, 10).single { it.kind == InsightKind.Correlation }
        assertEquals("Physical tends to be higher after nights with more sleep (10 paired days).", insight.text)
        assertEquals(listOf("Physical", "sleep"), insight.factors)
        assertEquals(1.0, insight.strength, 0.00001)
        for (signal in PassiveSignal.entries) {
            val permission = HealthFill.Metric.valueOf(signal.name).permission
            assertEquals(setOf(signal), math.sharedSignals(true, setOf(permission)))
        }
        assertTrue(math.sharedSignals(false, setOf(ExportHealthMetric.Sleep.permission)).isEmpty())
    }

    @Test fun weakCorrelationsStayOutOfProseAndInverseAssociationsSayLower() {
        val weak = days.map { it.copy(sleepMin = 400L + it.day % 2 * 60L) }
        val correlation = math.correlations(entries, weak, sleep, TrendRange.Month, 10).single()
        assertTrue(kotlin.math.abs(correlation.r) < YouTrendsMath.MIN_ABS_R)
        assertTrue(math.insights(entries, weak, sleep, TrendRange.Month, 10).none { it.kind == InsightKind.Correlation })
        val inverse = days.map { it.copy(sleepMin = 720 - it.sleepMin!!) }
        val observation = math.insights(entries, inverse, sleep, TrendRange.Month, 10).single { it.kind == InsightKind.Correlation }
        assertEquals("Physical tends to be lower after nights with more sleep (10 paired days).", observation.text)
    }

    @Test fun recordedZeroStepsAndMissingStepsStayDistinct() {
        val points = math.passiveSeries(listOf(HealthDay(9, steps = 0)), PassiveSignal.Steps, TrendRange.Week, 10).points
        assertEquals(0.0, points[5].value!!, 0.0)
        assertNull(points.last().value)
    }

    @Test fun splitNeedsBothGroupsAndMeaningfulDifference() {
        fun observations(data: List<JournalEntry>) = math.insights(data, emptyList(), emptySet(), TrendRange.Month, 10)
        val split = observations(entries).single()
        assertTrue(split.text.contains("higher on swim days"))
        assertTrue(split.text.contains("5 swim days, 5 other days"))
        assertEquals(listOf("Physical", "practice: Swim"), split.factors)
        assertTrue(observations(entries.map { if (it.day <= 8) it.copy(practice = null) else it }).isEmpty())
        assertTrue(observations(entries.map { it.copy(physical = 3) }).isEmpty())
        val smallGap = entries.map { it.copy(physical = if (it.day >= 9) 4 else 3) }
        assertTrue(observations(smallGap).isEmpty()) // 0.4 is below the half-point cutoff.
        val halfPoint = smallGap + smallGap[7].copy(id = "extra", physical = 4)
        assertEquals(0.5, observations(halfPoint).single().strength, 0.0)
    }

    @Test fun exportScopesTrendsAndFiltersTagsBeforeBuildingInsightText() {
        val snapshot = ExportSnapshot(10 * 86_400_000L, ZoneOffset.UTC, "test", 1,
            journal = JournalReadResult(entries.map { it.copy(soreness = it.practice?.let { "password=sentinel" }) }),
            health = HealthExportInput(true, setOf(ExportHealthMetric.Sleep.permission), days),
            rawSettingsByFile = mapOf("you_lock" to mapOf("pin" to "sentinel"),
                "launcher" to mapOf("biometricData" to "sentinel", "fingerprintTemplate" to "sentinel")),
            youLockEnabled = true)
        val result = YouExportBuilder.build(snapshot)
        val sections = result.json.getJSONObject("sections")
        val lock = sections.getJSONObject("settings").getJSONObject("you_lock")
        assertEquals(setOf("enabled", "method"), lock.keys().asSequence().toSet())
        assertTrue(lock.getBoolean("enabled"))
        assertEquals("biometric_or_device_credential", lock.getString("method"))
        val ranges = sections.getJSONObject("journal").getJSONArray("trends")
        assertEquals(listOf(7, 30, 90), (0..2).map { ranges.getJSONObject(it).getInt("range_days") })
        val month = ranges.getJSONObject(1)
        assertEquals(3.0, month.getJSONObject("averages").getDouble("physical"), 0.0)
        assertEquals(11, month.getJSONObject("averages").length())
        assertEquals(1, month.getJSONArray("correlations").length())
        assertEquals(10, month.getJSONArray("correlations").getJSONObject(0).getInt("paired_days"))
        assertTrue(month.getJSONArray("insights").toString().contains("more sleep"))
        assertFalse(YouExportBuilder.buildAiText(result).contains("sentinel"))
        val off = YouExportBuilder.build(snapshot.copy(youLockEnabled = false), setOf(ExportSection.Settings))
            .json.getJSONObject("sections").getJSONObject("settings").getJSONObject("you_lock")
        assertFalse(off.getBoolean("enabled"))
        assertEquals("none", off.getString("method"))
        val journalOnly = YouExportBuilder.build(snapshot, setOf(ExportSection.Journal))
        assertFalse(journalOnly.prettyJson.contains("more sleep"))
        assertFalse(journalOnly.prettyJson.contains("you_lock"))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class YouLockManagerTest {
    @Test fun optInPersistsButNewSessionsBeginLocked() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = YouLockManager(context)
        assertFalse(manager.enabled)
        assertFalse(manager.locked)
        manager.setEnabled(true)
        manager.onAuthenticated()
        assertFalse(manager.locked)
        manager.onAppBackgrounded()
        assertTrue(manager.locked)
        manager.onAuthenticated()
        val next = YouLockManager(context)
        assertTrue(next.enabled)
        assertTrue(next.locked)
        next.setEnabled(false)
        assertFalse(YouLockManager(context).locked)
    }
}
