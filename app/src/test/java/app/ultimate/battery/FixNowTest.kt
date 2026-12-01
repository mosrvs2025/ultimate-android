package app.ultimate.battery

import app.ultimate.tune.TuneIntents
import app.ultimate.tune.TuneTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fix Now state transitions (Suggested / Verified / Reviewed) and the OEM-safe per-app battery fallback chain. */
class FixNowTest {
    private val t0 = 1_800_000_000_000L
    private fun facts(
        saver: Boolean? = false, timeout: Long? = 30_000L, adaptive: Boolean? = true, hz: Float? = 60f, lower: Int? = null,
        pct: Int? = 80, charging: Boolean? = false, drain: Float? = null, heavy: Pair<String, String>? = null,
    ) = FixFacts(saver, timeout, adaptive, hz, lower, pct, charging, drain, heavy)

    private fun List<FixItem>.byId(id: String) = firstOrNull { it.id == id }

    @Test fun aReadableFixIsVerifiedOnlyAfterAReMeasureShowsTheChange() {
        val (first, recs1) = FixNow.evaluate(facts(timeout = 600_000L), emptyMap(), t0)
        assertEquals(FixState.Suggested, first.byId("screen_timeout")!!.state)
        assertFalse("readable items cannot be marked reviewed", first.byId("screen_timeout")!!.canMarkReviewed)
        // Re-measure with no change: still suggested.
        val (same, recs2) = FixNow.evaluate(facts(timeout = 600_000L), recs1, t0 + 60_000)
        assertEquals(FixState.Suggested, same.byId("screen_timeout")!!.state)
        // Re-measure after the user changed it: verified, with before/after evidence.
        val (done, recs3) = FixNow.evaluate(facts(timeout = 30_000L), recs2, t0 + 120_000)
        val item = done.byId("screen_timeout")!!
        assertEquals(FixState.Verified, item.state)
        assertEquals("Was timeout 600 s, now timeout 30 s (re-measured)", item.evidence)
        // Stays verified; and goes back to suggested if it regresses.
        assertEquals(FixState.Verified, FixNow.evaluate(facts(timeout = 30_000L), recs3, t0 + 180_000).first.byId("screen_timeout")!!.state)
        assertEquals(FixState.Suggested, FixNow.evaluate(facts(timeout = 600_000L), recs3, t0 + 240_000).first.byId("screen_timeout")!!.state)
    }

    @Test fun aSettingThatWasAlreadyFineIsNeverClaimedAsAFix() {
        val (items, recs) = FixNow.evaluate(facts(), emptyMap(), t0)
        assertNull(items.byId("screen_timeout"))
        assertNull(items.byId("adaptive_brightness"))
        assertTrue(items.none { it.state == FixState.Verified })
        assertTrue(recs.keys.none { it == "screen_timeout" })
    }

    @Test fun aVerifyNeedsALaterMeasurementThanTheSuggestion() {
        val recs = mapOf("screen_timeout" to FixRecord("screen_timeout", FixState.Suggested, t0, "timeout 600 s"))
        assertEquals(FixState.Suggested, FixNow.evaluate(facts(timeout = 30_000L), recs, t0).first.byId("screen_timeout")!!.state)
    }

    @Test fun unknownReadingsChangeNothing() {
        val (_, recs) = FixNow.evaluate(facts(adaptive = false), emptyMap(), t0)
        val (items, after) = FixNow.evaluate(facts(adaptive = null), recs, t0 + 60_000)
        assertEquals(FixState.Suggested, items.byId("adaptive_brightness")!!.state)
        assertEquals(recs["adaptive_brightness"], after["adaptive_brightness"])
    }

    @Test fun batterySaverIsSuggestedOnlyWhenLowOrDrainingAndVerifiedWhenTurnedOn() {
        assertNull(FixNow.evaluate(facts(pct = 80), emptyMap(), t0).first.byId("battery_saver"))
        val (low, recs) = FixNow.evaluate(facts(pct = 20), emptyMap(), t0)
        assertEquals(FixState.Suggested, low.byId("battery_saver")!!.state)
        assertEquals(FixState.Verified, FixNow.evaluate(facts(saver = true, pct = 19), recs, t0 + 60_000).first.byId("battery_saver")!!.state)
        assertEquals(FixState.Suggested, FixNow.evaluate(facts(drain = 9f), emptyMap(), t0).first.byId("battery_saver")!!.state)
        // Charged back up with Saver still off: not applicable any more, so dropped rather than "verified".
        val (charged, recs2) = FixNow.evaluate(facts(pct = 90), recs, t0 + 60_000)
        assertNull(charged.byId("battery_saver"))
        assertFalse(recs2.containsKey("battery_saver"))
    }

    @Test fun refreshRateIsOnlySuggestedWhenALowerModeExists() {
        assertNull(FixNow.evaluate(facts(hz = 120f, lower = null), emptyMap(), t0).first.byId("refresh_rate"))
        assertEquals(FixState.Suggested, FixNow.evaluate(facts(hz = 120f, lower = 60), emptyMap(), t0).first.byId("refresh_rate")!!.state)
    }

    @Test fun unreadableItemsCanOnlyBeReviewedNeverVerified() {
        val heavy = "com.example.chat" to "Chat"
        val (items, recs) = FixNow.evaluate(facts(heavy = heavy), emptyMap(), t0)
        val ab = items.byId("adaptive_battery")!!
        val app = items.byId("app_background:com.example.chat")!!
        assertEquals(FixKind.Unreadable, ab.kind)
        assertTrue(ab.canMarkReviewed && app.canMarkReviewed)
        assertTrue(app.detail.contains("messaging, alarms, wearables and VPNs"))
        assertEquals(TuneTarget.AppBattery("com.example.chat"), app.target)
        val reviewed = FixNow.markReviewed(recs, "adaptive_battery", t0 + 1)
        val after = FixNow.evaluate(facts(heavy = heavy), reviewed, t0 + 2).first
        assertEquals(FixState.Reviewed, after.byId("adaptive_battery")!!.state)
        assertEquals("Reviewed (unverified)", FixState.Reviewed.label)
        assertFalse(after.byId("adaptive_battery")!!.canMarkReviewed)
        assertEquals(FixState.Suggested, after.byId("app_background:com.example.chat")!!.state)
        assertTrue(after.none { it.kind == FixKind.Unreadable && it.state == FixState.Verified })
    }

    @Test fun readableItemsIgnoreMarkReviewed() {
        val (_, recs) = FixNow.evaluate(facts(timeout = 600_000L), emptyMap(), t0)
        assertEquals(recs, FixNow.markReviewed(recs, "screen_timeout", t0 + 1))
    }

    @Test fun recordsRoundTripAndSurviveCorruption() {
        val (_, recs) = FixNow.evaluate(facts(timeout = 600_000L, adaptive = false), emptyMap(), t0)
        val reviewed = FixNow.markReviewed(recs, "adaptive_battery", t0 + 5)
        assertEquals(reviewed, FixNow.decode(FixNow.encode(reviewed)))
        assertEquals(emptyMap<String, FixRecord>(), FixNow.decode("{oops"))
        assertEquals(emptyMap<String, FixRecord>(), FixNow.decode(null))
    }

    // --- per-app battery fallback chain ---

    @Test fun perAppBatteryChainGoesOemThenStandardThenGeneralSettings() {
        val pixel = TuneIntents.candidates(TuneTarget.AppBattery("com.example.chat", "Google"))
        assertEquals(
            listOf(TuneIntents.ACTION_APP_BATTERY_SETTINGS, TuneIntents.ACTION_VIEW_ADVANCED_POWER_USAGE_DETAIL, TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS, TuneIntents.ACTION_POWER_USAGE_SUMMARY, TuneIntents.ACTION_SETTINGS),
            pixel.map { it.action },
        )
        assertEquals("package:com.example.chat", pixel[0].dataUri)
        assertEquals("package:com.example.chat", pixel[1].dataUri)
        assertEquals("package:com.example.chat", pixel[2].dataUri)
        val samsung = TuneIntents.candidates(TuneTarget.AppBattery("com.example.chat", "samsung"))
        assertEquals(
            listOf(TuneIntents.ACTION_APP_BATTERY_SETTINGS, TuneIntents.ACTION_VIEW_ADVANCED_POWER_USAGE_DETAIL, TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS, TuneIntents.ACTION_SAMSUNG_BATTERY, TuneIntents.ACTION_POWER_USAGE_SUMMARY, TuneIntents.ACTION_SETTINGS),
            samsung.map { it.action },
        )
        // Never asks Android to exempt or restrict anything: only pages for the user to decide on.
        assertTrue((pixel + samsung).none { it.action.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS") })
    }

    @Test fun perAppBatteryFallbackPicksTheFirstPageThePhoneHas() {
        val target = TuneTarget.AppBattery("com.example.chat", "samsung")
        // Phone with the per-app page.
        assertEquals(TuneIntents.ACTION_APP_BATTERY_SETTINGS, TuneIntents.pickFirstResolvable(target) { true }!!.candidate.action)
        // Phone with only the AOSP advanced per-app page.
        assertEquals(TuneIntents.ACTION_VIEW_ADVANCED_POWER_USAGE_DETAIL, TuneIntents.pickFirstResolvable(target) { it.action != TuneIntents.ACTION_APP_BATTERY_SETTINGS }!!.candidate.action)
        // Older Samsung without either per-app page: App info.
        val appInfo = TuneIntents.pickFirstResolvable(target) { it.action != TuneIntents.ACTION_VIEW_ADVANCED_POWER_USAGE_DETAIL && it.action != TuneIntents.ACTION_APP_BATTERY_SETTINGS }!!
        assertEquals(TuneIntents.ACTION_APPLICATION_DETAILS_SETTINGS, appInfo.candidate.action)
        assertTrue(appInfo.usedFallback)
        // Only Device Care.
        assertEquals(TuneIntents.ACTION_SAMSUNG_BATTERY, TuneIntents.pickFirstResolvable(target) { it.action == TuneIntents.ACTION_SAMSUNG_BATTERY }!!.candidate.action)
        // Only general Settings.
        assertEquals(TuneIntents.ACTION_SETTINGS, TuneIntents.pickFirstResolvable(target) { it.action == TuneIntents.ACTION_SETTINGS }!!.candidate.action)
        // Nothing at all.
        assertNull(TuneIntents.pickFirstResolvable(target) { false })
        // The launcher's launch-and-catch variant follows the same order.
        val tried = mutableListOf<String>()
        val opened = BatterySettings.launchFirst(TuneIntents.candidates(target)) { tried += it.action; it.action == TuneIntents.ACTION_POWER_USAGE_SUMMARY }
        assertEquals(TuneIntents.ACTION_POWER_USAGE_SUMMARY, opened!!.action)
        assertEquals(5, tried.size)
    }
}
