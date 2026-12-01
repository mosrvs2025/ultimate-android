package app.ultimate.tune

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for Tune's scoring, ranking, drain-rate math, thermal/display/storage advice,
 * missing-data honesty, intent fallback resolution, provenance invariants, and snapshot diffing.
 */
class TuneEngineTest {
    private val now = 1_795_000_000_000L
    private val min = 60_000L
    private val hour = 3_600_000L

    private fun leanInput(
        usageAccess: Boolean = true,
        apps: List<AppUsageSample> = emptyList(),
        display: DisplayFacts = DisplayFacts(
            refreshRateHz = 60f,
            supportedRefreshRatesHz = listOf(60f, 120f),
            screenTimeoutMs = 30_000L,
            brightnessRaw = 110,
            adaptiveBrightness = true,
            animatorScale = 0.5f,
            transitionScale = 0.5f,
            windowScale = 0.5f,
            developerOptionsEnabled = false,
        ),
        thermal: ThermalChargingFacts = ThermalChargingFacts(
            thermalStatus = ThermalLevel.None,
            thermalHeadroom = 0.18f,
            batteryPercent = 78,
            batteryTempC = 30.5f,
            batteryVoltageMv = 4_020,
            currentNowUa = 280_000,
            charging = false,
            plugged = PluggedType.Unplugged,
            batteryHealth = "Good",
            batteryCycles = 140,
            powerSaveMode = false,
        ),
        storage: StorageFacts = StorageFacts(
            totalBytes = 128L shl 30,
            freeBytes = 64L shl 30,
            ultimateCacheBytes = 1L shl 20,
            appCaches = emptyList(),
        ),
        radios: RadioAndFootprint = RadioAndFootprint(
            wifiOn = true,
            bluetoothOn = false,
            locationOn = true,
            airplaneModeOn = false,
            activeUltimateSessions = emptyList(),
        ),
        samples: List<BatterySample> = listOf(
            BatterySample(now - 2 * hour, 82, charging = false),
            BatterySample(now, 78, charging = false),
        ),
    ) = TuneInput(
        measuredAtMs = now,
        usageAccess = usageAccess,
        selfStandbyBucket = StandbyBucket.Active,
        appUsage = apps,
        display = display,
        thermal = thermal,
        storage = storage,
        radios = radios,
        batterySamples = samples,
        ownPackages = setOf("app.ultimate", "app.ultimate.plus"),
    )

    @Test fun leanPhoneScores100WithAllFactorsMeasured() {
        val report = TuneEngine.analyse(leanInput())
        assertEquals(100, report.score.total)
        assertEquals(7, report.score.measuredCount)
        assertEquals(7, report.score.totalFactors)
        assertTrue(report.score.breakdown.all { it.measured && it.deduction == 0 })
        assertEquals("Running lean", report.score.verdict)
        assertEquals("Cool and steady", report.thermalHeadline)
        assertNotNull(report.drainEstimate)
        assertEquals(2.0f, report.drainEstimate!!.pctPerHour, 0.05f)
    }

    @Test fun drainEstimateCalculatesCleanUnpluggedRateAndRejectsInvalidWindows() {
        // 8% drop over 2 hours = 4.0%/hr
        val clean = TuneEngine.estimateDrainPctPerHour(
            listOf(
                BatterySample(now - 2 * hour, 80, charging = false),
                BatterySample(now - 1 * hour, 76, charging = false),
                BatterySample(now, 72, charging = false),
            ),
        )
        assertNotNull(clean)
        assertEquals(4.0f, clean!!.pctPerHour, 0.01f)
        assertEquals(120L, clean.windowMinutes)

        // Too short (< 15 min) must return null rather than extrapolating noisy drops.
        val tooShort = TuneEngine.estimateDrainPctPerHour(
            listOf(
                BatterySample(now - 10 * min, 80, charging = false),
                BatterySample(now, 79, charging = false),
            ),
        )
        assertNull(tooShort)

        // Charging in between breaks the discharging segment; only the post-charge segment counts.
        val afterCharge = TuneEngine.estimateDrainPctPerHour(
            listOf(
                BatterySample(now - 4 * hour, 50, charging = false),
                BatterySample(now - 3 * hour, 90, charging = true),
                BatterySample(now - 1 * hour, 88, charging = false),
                BatterySample(now, 82, charging = false),
            ),
        )
        assertNotNull(afterCharge)
        assertEquals(6.0f, afterCharge!!.pctPerHour, 0.01f)
        assertEquals(60L, afterCharge.windowMinutes)

        // Single sample or currently charging with no prior unplugged pair returns null.
        assertNull(TuneEngine.estimateDrainPctPerHour(listOf(BatterySample(now, 80, charging = false))))
        assertNull(
            TuneEngine.estimateDrainPctPerHour(
                listOf(
                    BatterySample(now - 1 * hour, 50, charging = true),
                    BatterySample(now, 75, charging = true),
                ),
            ),
        )
    }

    @Test fun missingDataIsNeverPenalisedOrFabricated() {
        val sparse = TuneInput(
            measuredAtMs = now,
            usageAccess = false,
            selfStandbyBucket = null,
            appUsage = listOf(
                // Even if caller mistakenly passed samples while usageAccess=false, Tune must not rank them.
                AppUsageSample("com.sneaky", "Sneaky", false, 0L, 4 * hour, openCount24h = 0, serviceWakeups24h = 20),
            ),
            display = DisplayFacts(null, emptyList(), null, null, null, null, null, null, null),
            thermal = ThermalChargingFacts(null, null, null, null, null, null, null, null, null, null, null),
            storage = StorageFacts(0L, 0L, 0L, appCaches = null),
            radios = RadioAndFootprint(null, null, null, null, emptyList()),
            batterySamples = emptyList(),
        )
        val report = TuneEngine.analyse(sparse)
        assertEquals(0, report.score.measuredCount)
        assertEquals(100, report.score.total)
        assertTrue(report.score.breakdown.all { !it.measured && it.deduction == 0 })
        assertNull(report.drainEstimate)
        assertTrue(report.rankedApps.isEmpty())
        assertEquals("Thermal data not reported", report.thermalHeadline)
        assertTrue(report.suggestions.any { it.id == "grant-usage-access" && it.provenance == Provenance.SystemSetting })
    }

    @Test fun appDrainRankingOrdersSilentBackgroundDrainersFirstWithHonestEvidence() {
        val apps = listOf(
            AppUsageSample(
                packageName = "com.android.systemui",
                label = "System UI",
                system = true,
                foregroundMs24h = 1 * hour,
                backgroundServiceMs24h = 5 * hour,
                openCount24h = 0,
                serviceWakeups24h = 40,
            ),
            AppUsageSample(
                packageName = "app.ultimate.plus",
                label = "Ultimate+",
                system = false,
                foregroundMs24h = 20 * min,
                backgroundServiceMs24h = 3 * hour,
                openCount24h = 2,
                serviceWakeups24h = 10,
            ),
            AppUsageSample(
                packageName = "com.social.heavy",
                label = "ChatterBox",
                system = false,
                foregroundMs24h = 4 * min,
                backgroundServiceMs24h = 3 * hour,
                openCount24h = 2,
                serviceWakeups24h = 18,
                hasBackgroundLocation = true,
            ),
            AppUsageSample(
                packageName = "com.video.player",
                label = "StreamTube",
                system = false,
                foregroundMs24h = 2 * hour,
                backgroundServiceMs24h = 0L,
                openCount24h = 9,
                serviceWakeups24h = 0,
            ),
            AppUsageSample(
                packageName = "com.delivery.track",
                label = "ParcelPing",
                system = false,
                foregroundMs24h = 1 * min,
                backgroundServiceMs24h = 45 * min,
                openCount24h = 0,
                serviceWakeups24h = 12,
                observedStandbyBucket = StandbyBucket.Rare,
            ),
            AppUsageSample(
                packageName = "com.calc.idle",
                label = "Calculator",
                system = false,
                foregroundMs24h = 30_000L,
                backgroundServiceMs24h = 0L,
                openCount24h = 1,
                serviceWakeups24h = 0,
            ),
        )

        val ranked = TuneEngine.rankAppDrainers(apps, ownPackages = setOf("app.ultimate.plus"))
        // System UI, Ultimate+, and idle Calculator are excluded.
        assertEquals(listOf("com.social.heavy", "com.delivery.track", "com.video.player"), ranked.map { it.packageName })

        val top = ranked.first()
        assertTrue("Silent background drainer should score high, got ${top.score}", top.score >= 70)
        assertTrue(top.evidence.contains("Ran 3 h in background"))
        assertTrue(top.evidence.contains("18 service wakeups"))
        assertTrue(top.evidence.contains("opened twice"))
        assertTrue(top.evidence.contains("background location allowed"))
        assertFalse("Never fabricate mAh for apps", top.evidence.contains("mAh", ignoreCase = true))

        val second = ranked[1]
        assertTrue(second.evidence.contains("not opened today"))
        assertTrue(second.evidence.contains("bucket: Rare"))
        assertTrue(top.score > second.score)
        assertTrue(second.score > ranked[2].score)
    }

    @Test fun scoreDeductionsReflectHeavyLoadAndStayClamped() {
        val heavyApps = (1..4).map { i ->
            AppUsageSample(
                packageName = "com.drain.$i",
                label = "Drainer $i",
                system = false,
                foregroundMs24h = 2 * min,
                backgroundServiceMs24h = 2 * hour,
                openCount24h = 1,
                serviceWakeups24h = 14,
            )
        }
        val stressed = leanInput(
            apps = heavyApps,
            display = DisplayFacts(
                refreshRateHz = 120f,
                supportedRefreshRatesHz = listOf(60f, 120f),
                screenTimeoutMs = 5 * min,
                brightnessRaw = 230,
                adaptiveBrightness = false,
                animatorScale = 1.5f,
                transitionScale = 1.5f,
                windowScale = 1.5f,
                developerOptionsEnabled = true,
            ),
            thermal = ThermalChargingFacts(
                thermalStatus = ThermalLevel.Severe,
                thermalHeadroom = 0.98f,
                batteryPercent = 40,
                batteryTempC = 46.2f,
                batteryVoltageMv = 4_100,
                currentNowUa = 4_500_000,
                charging = true,
                plugged = PluggedType.Ac,
                batteryHealth = "Overheating",
                batteryCycles = 850,
                powerSaveMode = false,
            ),
            storage = StorageFacts(
                totalBytes = 128L shl 30,
                freeBytes = 8L shl 30, // 6% free
                ultimateCacheBytes = 32L shl 20,
                appCaches = listOf(AppCacheEntry("com.social.heavy", "ChatterBox", 620L shl 20, 400L shl 20, 120L shl 20)),
            ),
            radios = RadioAndFootprint(
                wifiOn = true,
                bluetoothOn = true,
                locationOn = true,
                airplaneModeOn = false,
                activeUltimateSessions = listOf(
                    ActiveSessionInfo("echo", "Echo", "Echo is listening", sensitive = true, startedAt = now - 10 * min),
                    ActiveSessionInfo("spatial", "Spatial", "Wi-Fi & beacon scan", sensitive = false, startedAt = now - 5 * min),
                ),
            ),
            samples = listOf(
                BatterySample(now - 1 * hour, 60, charging = false),
                BatterySample(now, 45, charging = false), // 15%/hr!
            ),
        )

        val report = TuneEngine.analyse(stressed)
        assertEquals(0, report.score.total)
        val byId = report.score.breakdown.associateBy { it.id }
        assertEquals(20, byId.getValue("drain").deduction)
        assertEquals(20, byId.getValue("apps").deduction)
        assertEquals(18, byId.getValue("display").deduction)
        assertEquals(18, byId.getValue("thermal").deduction)
        assertEquals(10, byId.getValue("radios").deduction)
        assertEquals(10, byId.getValue("storage").deduction)
        assertEquals(4, byId.getValue("health").deduction)

        // Verify all key suggestion categories are generated with proper provenance.
        val ids = report.suggestions.map { it.id }.toSet()
        assertTrue("display-refresh-rate" in ids)
        assertTrue("display-timeout" in ids)
        assertTrue("display-brightness" in ids)
        assertTrue("display-animator-slow" in ids)
        assertTrue("storage-own-cache" in ids)
        assertTrue("storage-low" in ids)
        assertTrue("storage-app-cache-com.social.heavy" in ids)
        assertTrue("own-session-echo" in ids)
        assertTrue("radios-all-on" in ids)
        assertTrue("thermal-hot" in ids)
        assertTrue("battery-health" in ids)
    }

    @Test fun thermalAdviceHandlesFastChargingWirelessAndThrottling() {
        val fastWarm = TuneEngine.thermalSummary(
            ThermalChargingFacts(
                thermalStatus = ThermalLevel.Light,
                thermalHeadroom = 0.55f,
                batteryPercent = 48,
                batteryTempC = 39.5f,
                batteryVoltageMv = 4_200,
                currentNowUa = 4_000_000, // ~16.8 W
                charging = true,
                plugged = PluggedType.Ac,
                batteryHealth = "Good",
                batteryCycles = 200,
                powerSaveMode = false,
            ),
        )
        assertTrue(fastWarm.first.contains("Warm while fast-charging"))
        assertTrue(fastWarm.second.contains("case off"))

        val wirelessWarm = TuneEngine.thermalSummary(
            ThermalChargingFacts(
                thermalStatus = ThermalLevel.Light,
                thermalHeadroom = 0.50f,
                batteryPercent = 62,
                batteryTempC = 38.4f,
                batteryVoltageMv = 4_150,
                currentNowUa = 2_000_000,
                charging = true,
                plugged = PluggedType.Wireless,
                batteryHealth = "Good",
                batteryCycles = 200,
                powerSaveMode = false,
            ),
        )
        assertTrue(wirelessWarm.first.contains("wireless pad"))
        assertTrue(wirelessWarm.second.contains("cable"))

        val throttling = TuneEngine.thermalSummary(
            ThermalChargingFacts(
                thermalStatus = ThermalLevel.Severe,
                thermalHeadroom = 1.0f,
                batteryPercent = 55,
                batteryTempC = 43.0f,
                batteryVoltageMv = 3_900,
                currentNowUa = 1_500_000,
                charging = false,
                plugged = PluggedType.Unplugged,
                batteryHealth = "Good",
                batteryCycles = 200,
                powerSaveMode = false,
            ),
        )
        assertTrue(throttling.first.contains("throttling", ignoreCase = true))
    }

    @Test fun suggestionsAlwaysCarryHonestProvenanceAndNeverClaimRootOrGovernorChanges() {
        val forbidden = listOf("governor", "overclock", "hibernate silently", "kill silently", "force-stop automatically", "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS")
        val stressed = leanInput(
            apps = listOf(AppUsageSample("com.bg", "BgApp", false, 60_000L, 3 * hour, openCount24h = 1, serviceWakeups24h = 20)),
            display = DisplayFacts(120f, listOf(60f, 120f), 10 * min, 240, false, 1.5f, 1.5f, 1.5f, true),
            thermal = ThermalChargingFacts(ThermalLevel.Moderate, 0.85f, 50, 42.0f, 4_100, 3_500_000, true, PluggedType.Ac, "Good", 820, false),
            storage = StorageFacts(64L shl 30, 5L shl 30, 40L shl 20, listOf(AppCacheEntry("com.bg", "BgApp", 150L shl 20, 200L shl 20, 80L shl 20))),
            radios = RadioAndFootprint(true, true, true, false, listOf(ActiveSessionInfo("echo", "Echo", "Listening", true, now))),
            samples = listOf(BatterySample(now - hour, 65, false), BatterySample(now, 50, false)),
        )
        val report = TuneEngine.analyse(stressed)
        assertTrue(report.suggestions.isNotEmpty())
        report.suggestions.forEach { s ->
            when (s.provenance) {
                Provenance.SystemSetting -> {
                    assertNotNull("SystemSetting suggestion ${s.id} must have a target", s.target)
                    assertNull(s.ownAction)
                }
                Provenance.OwnAppAction -> {
                    assertNotNull("OwnAppAction suggestion ${s.id} must have an ownAction", s.ownAction)
                    assertNull(s.target)
                }
                Provenance.Suggestion -> {
                    assertNull(s.target)
                    assertNull(s.ownAction)
                }
            }
            val combined = "${s.title} ${s.detail} ${s.evidence}".lowercase()
            forbidden.forEach { bad ->
                assertFalse("Forbidden claim '$bad' appeared in ${s.id}: $combined", combined.contains(bad.lowercase()))
            }
        }
    }

    @Test fun intentFallbackSelectionHandlesAospSamsungAndBareDevicesWithoutRestrictedPermission() {
        // Never use ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS in any target chain.
        val allTargets = listOf(
            TuneTarget.AppDetails("com.example.app"),
            TuneTarget.BatteryOptimizationList,
            TuneTarget.BatteryUsage,
            TuneTarget.BatterySaver,
            TuneTarget.AdaptiveBattery,
            TuneTarget.DisplaySettings,
            TuneTarget.DeveloperOptions,
            TuneTarget.StorageManager,
            TuneTarget.UsageAccess,
            TuneTarget.WirelessSettings,
            TuneTarget.LocationSettings,
        )
        allTargets.forEach { target ->
            val chain = TuneIntents.candidates(target)
            assertTrue("Every target needs >= 2 candidates with fallback", chain.size >= 2)
            assertEquals(TuneIntents.ACTION_SETTINGS, chain.last().action)
            assertTrue(
                "No target may request ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
                chain.none { it.action.contains("REQUEST_IGNORE_BATTERY_OPTIMIZATIONS") },
            )
        }

        // Primary resolves on standard AOSP.
        val primary = TuneIntents.pickFirstResolvable(TuneTarget.StorageManager) {
            it.action == TuneIntents.ACTION_MANAGE_STORAGE
        }
        assertNotNull(primary)
        assertFalse(primary!!.usedFallback)
        assertEquals(TuneIntents.ACTION_MANAGE_STORAGE, primary.candidate.action)

        // Falls back to INTERNAL_STORAGE_SETTINGS when MANAGE_STORAGE is absent.
        val storageFallback = TuneIntents.pickFirstResolvable(TuneTarget.StorageManager) {
            it.action == TuneIntents.ACTION_INTERNAL_STORAGE_SETTINGS
        }
        assertNotNull(storageFallback)
        assertTrue(storageFallback!!.usedFallback)
        assertEquals(TuneIntents.ACTION_INTERNAL_STORAGE_SETTINGS, storageFallback.candidate.action)

        // Samsung Device Care battery fallback when AOSP Battery Saver isn't exposed.
        val samsungFallback = TuneIntents.pickFirstResolvable(TuneTarget.BatterySaver) {
            it.action == TuneIntents.ACTION_SAMSUNG_BATTERY
        }
        assertNotNull(samsungFallback)
        assertTrue(samsungFallback!!.usedFallback)
        assertEquals(TuneIntents.ACTION_SAMSUNG_BATTERY, samsungFallback.candidate.action)

        // Unresolvable anywhere returns null safely.
        assertNull(TuneIntents.pickFirstResolvable(TuneTarget.DisplaySettings) { false })
    }

    @Test fun beforeAfterComparisonHighlightsRealDeltasAndCodecRoundTrips() {
        val before = TuneSnapshot(
            atMs = now - 90 * min,
            score = 62,
            drainPctPerHour = 8.4f,
            backgroundHeavyApps = 3,
            refreshRateHz = 120,
            brightnessPercent = 86,
            screenTimeoutMs = 5 * min,
            batteryTempC = 41.2f,
            storageFreePct = 18,
            ultimateCacheBytes = 42L shl 20,
            activeUltimateSessions = 1,
        )
        val after = TuneSnapshot(
            atMs = now,
            score = 88,
            drainPctPerHour = 3.2f,
            backgroundHeavyApps = 1,
            refreshRateHz = 60,
            brightnessPercent = 50,
            screenTimeoutMs = 30_000L,
            batteryTempC = 33.0f,
            storageFreePct = 18,
            ultimateCacheBytes = 0L,
            activeUltimateSessions = 0,
        )

        val diff = TuneEngine.compareSnapshots(before, after)
        assertEquals(26, diff.scoreDelta)
        assertEquals(90L, diff.elapsedMinutes)
        assertTrue(diff.summary.contains("+26"))
        assertEquals(8, diff.changes.size)
        assertTrue(diff.changes.all { it.improved == true })

        // Codec round-trips full snapshot and sparse snapshot.
        val decoded = TuneCodec.decodeSnapshot(TuneCodec.encodeSnapshot(before))
        assertEquals(before, decoded)
        val sparseSnap = TuneSnapshot(now, 95, null, null, null, null, null, null, null, 0L, 0)
        assertEquals(sparseSnap, TuneCodec.decodeSnapshot(TuneCodec.encodeSnapshot(sparseSnap)))

        // Sample append deduplicates rapid identical reads, retains <= 7d (e.g. 80h), and drops > 7d samples.
        val tooOld = BatterySample(now - 8 * 24 * hour, 90, false)
        val within7d = BatterySample(now - 80 * hour, 85, false)
        val recent = BatterySample(now - 30_000L, 75, false)
        val dup = BatterySample(now, 75, false)
        val appended = TuneCodec.appendSample(listOf(tooOld, within7d, recent), dup)
        assertEquals(listOf(within7d, recent), appended)
        assertEquals(appended, TuneCodec.decodeSamples(TuneCodec.encodeSamples(appended)))
    }
}
