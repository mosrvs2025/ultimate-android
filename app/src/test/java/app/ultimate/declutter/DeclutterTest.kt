package app.ultimate.declutter

import app.ultimate.pluck.model.Coverage
import app.ultimate.pluck.model.Replacement
import app.ultimate.pluck.model.Replacements
import app.ultimate.storage.UnusedApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeclutterTest {
    private val day = UnusedApps.DAY
    private val now = 1_800_000_000_000L
    private val mb = 1_000_000L

    private val fullTools = Replacements.availability(
        ownTools = setOf("squeeze", "audio", "pluck", "studio", "sound-meter", "recorder", "edge-gestures", "launcher"),
        installed = setOf("app.ultimate"),
    )

    private fun appInput(
        pkg: String,
        label: String,
        apkMb: Long = 20,
        appMb: Long? = apkMb,
        dataWithCacheMb: Long? = 40,
        cacheMb: Long? = 10,
        usedDaysAgo: Long? = null,
        installedDaysAgo: Long = 200,
        isSystem: Boolean = false,
    ) = DeclutterAppInput(
        packageName = pkg,
        label = label,
        versionName = "1.0",
        isSystem = isSystem,
        apkBytes = apkMb * mb,
        storageAppBytes = appMb?.let { it * mb },
        storageDataBytes = dataWithCacheMb?.let { it * mb },
        storageCacheBytes = cacheMb?.let { it * mb },
        lastUsedAt = usedDaysAgo?.let { now - it * day } ?: 0L,
        installedAt = now - installedDaysAgo * day,
    )

    @Test fun currentHomeCannotMatchKnownCustomOrGuessedLauncher() {
        for (pkg in listOf("com.teslacoilsw.launcher", "example.launcher", "com.toralabs.apkextractor")) {
            val input = appInput(pkg, "Test Launcher", usedDaysAgo = 80)
            val custom = mapOf(pkg to Replacement(pkg, input.label, "launcher", Coverage.Full))
            assertNull(Replacements.resolveReplacement(pkg, input.label, false, fullTools, defaultHomePackage = pkg))
            assertNull(Replacements.resolveReplacement(pkg, input.label, false, fullTools, custom, pkg))
            assertTrue(DeclutterEngine.classify(listOf(input), now, true, fullTools,
                customReplacements = custom, defaultHomePackage = pkg).allCandidates.isEmpty())
        }
    }

    @Test fun pluckAndDeclutterAgreeOnVisibilityNotesAndKeeps() {
        val inputs = listOf(
            appInput("example.visible", "Bright Flashlight"),
            appInput("example.hidden", "Bright Flashlight").copy(isLaunchable = false),
            appInput("example.notes", "Notes"),
            appInput("example.kept", "Bright Flashlight"),
            appInput("com.toralabs.apkextractor", "Apk Extractor").copy(isLaunchable = false),
        )
        val items = inputs.map { a ->
            app.ultimate.pluck.model.AppItem(a.packageName, a.label, "1", 1L, false, true,
                emptyList(), 0L, 0L, 0L, null, 29, 35, 0, 0)
        }
        val custom = mapOf("example.notes" to Replacement("example.notes", "Notes", "launcher", Coverage.Full))
        val kept = mapOf("example.kept" to KeptRecord("example.kept", "Bright Flashlight", now))
        val pluck = Replacements.find(items, fullTools, custom, emptySet(), kept.keys,
            launchable = inputs.filter { it.isLaunchable }.map { it.packageName }.toSet())
        val deck = DeclutterEngine.classify(inputs, now, false, fullTools, custom, kept = kept)
        assertEquals(setOf("example.visible", "com.toralabs.apkextractor"), pluck.map { it.app.packageName }.toSet())
        assertEquals(pluck.map { it.app.packageName }.toSet(), deck.replaceable.map { it.packageName }.toSet())
    }

    @Test fun laterConsumesOnlyRemainderAndReversesBeforeBodyScroll() {
        assertEquals(0f, LaterSwipeMath.preScrollConsumeY(0f, -150f), 0f)
        assertEquals(0f, LaterSwipeMath.postScrollConsumeY(0f, 0f), 0f)
        assertEquals(-100f, LaterSwipeMath.postScrollConsumeY(0f, -100f), 0f)
        assertEquals(100f, LaterSwipeMath.preScrollConsumeY(-100f, 160f), 0f)
        assertFalse(LaterSwipeMath.shouldCommitLater(-30f, 500f, -2000f))
        assertTrue(LaterSwipeMath.shouldCommitLater(-100f, 500f))
    }

    @Test fun failedKeepDoesNotPublishAnUnsavedRecord() {
        val invalidParent = java.io.File.createTempFile("kept", ".tmp")
        try {
            val store = KeptAppsStore(java.io.File(invalidParent, "kept.json"))
            assertFalse(store.keepDurable("example", "Example", now))
            assertTrue(store.records.value.isEmpty())
        } finally {
            invalidParent.delete()
        }
    }

    @Test fun keepAndUndoSurviveImmediateReopen() {
        val file = java.io.File.createTempFile("kept", ".json")
        try {
            val store = KeptAppsStore(file)
            store.keepDurable("example", "Example", now)
            val original = KeptAppsStore(file).records.value.getValue("example")
            assertEquals(now, original.keptAt)
            store.keepDurable("example", "Example", now + day)
            store.restoreDurable(original)
            assertEquals(original, KeptAppsStore(file).records.value["example"])
            store.unkeepDurable("example")
            assertTrue(KeptAppsStore(file).records.value.isEmpty())
        } finally {
            file.delete()
        }
    }

    // ───────────────────────────── Pile classification ─────────────────────────────

    @Test fun withoutUsageAccessOffersNothingBasedOnUsageButStillFindsReplacementsWithApkOnly() {
        val oldGame = appInput("com.example.oldgame", "Old Puzzle", apkMb = 50, appMb = null, dataWithCacheMb = null, cacheMb = null, usedDaysAgo = 55)
        val oho = appInput("com.samsung.android.sidegesturepad", "One Hand Operation +", apkMb = 18, appMb = null, dataWithCacheMb = null, cacheMb = null, usedDaysAgo = 2)

        val ov = DeclutterEngine.classify(listOf(oldGame, oho), now, usageKnown = false, availableTools = fullTools)

        assertTrue("Not used pile must be empty without Usage access", ov.notUsed.isEmpty())
        assertEquals(listOf("com.samsung.android.sidegesturepad"), ov.replaceable.map { it.packageName })
        val item = ov.replaceable.single()
        assertEquals(SizeSource.ApkOnly, item.size.source)
        assertEquals(18 * mb, item.size.totalBytes)
        assertEquals("APK size only", item.size.label)
        assertEquals("Usage unavailable", item.lastOpenedLabel)
        assertNull(item.idleDays)
    }

    @Test fun classifiesNotUsedUsingExistingUnusedAppsRulesAndHonestAtLeastWording() {
        val recent = appInput("com.ex.recent", "Recent App", usedDaysAgo = 29)
        val idle30 = appInput("com.ex.idle30", "Idle Month", usedDaysAgo = 30)
        val newNever = appInput("com.ex.newnever", "Fresh Install", usedDaysAgo = null, installedDaysAgo = 12)
        val never45 = appInput("com.ex.never45", "Installed 45d", usedDaysAgo = null, installedDaysAgo = 45)
        val ancient = appInput("com.ex.ancient", "Ancient App", usedDaysAgo = null, installedDaysAgo = 500)

        val ov = DeclutterEngine.classify(listOf(recent, idle30, newNever, never45, ancient), now, usageKnown = true, availableTools = fullTools)
        val byPkg = ov.notUsed.associateBy { it.packageName }

        assertFalse("29 days is below 30-day threshold", "com.ex.recent" in byPkg)
        assertFalse("12-day-old never-opened app is too new", "com.ex.newnever" in byPkg)
        assertTrue("com.ex.idle30" in byPkg)
        assertEquals(30L, byPkg.getValue("com.ex.idle30").idleDays)
        assertFalse(byPkg.getValue("com.ex.idle30").atLeast)

        assertTrue("com.ex.never45" in byPkg)
        assertEquals(45L, byPkg.getValue("com.ex.never45").idleDays)
        assertFalse(byPkg.getValue("com.ex.never45").atLeast)

        val old = byPkg.getValue("com.ex.ancient")
        assertEquals(UnusedApps.WINDOW_DAYS, old.idleDays)
        assertTrue(old.atLeast)
        assertEquals("Not opened in at least 60 days", old.reason)
        assertEquals("Not opened in at least 60 days", old.lastOpenedLabel)
    }

    @Test fun appInBothPilesIsDeduplicatedInCombinedDeckAndTotalBytes() {
        val compressor = appInput(
            "com.compress.video.compressor.size.reducer",
            "Compress Video Size",
            appMb = 40,
            dataWithCacheMb = 60,
            cacheMb = 15,
            usedDaysAgo = 45,
        )
        val ov = DeclutterEngine.classify(listOf(compressor), now, usageKnown = true, availableTools = fullTools)

        assertEquals(1, ov.notUsed.size)
        assertEquals(1, ov.replaceable.size)
        assertEquals(1, ov.allCandidates.size)
        assertEquals(setOf(DeclutterPile.NotUsed, DeclutterPile.Replaceable), ov.allCandidates.single().piles)
        assertEquals(DeclutterPile.Replaceable, ov.allCandidates.single().primaryPile)
        // Total bytes must equal 40 + 60 = 100 MB (counted once, cache not doubled).
        assertEquals(100 * mb, ov.totalPotentialBytes)
    }

    @Test fun excludesSystemAppsAndAllUltimateEditionsIncludingOrbitPreviewAndCompanion() {
        val apps = listOf(
            appInput("com.android.system", "System App", isSystem = true, usedDaysAgo = 90),
            appInput("app.ultimate", "Ultimate", usedDaysAgo = 90),
            appInput("app.ultimate.plus", "Ultimate+", usedDaysAgo = 90),
            appInput("app.ultimate.orbitpreview", "Ultimate Orbit Preview", usedDaysAgo = 90),
            appInput("app.ultimate.companion", "Ultimate Companion", usedDaysAgo = 90),
            appInput("com.example.ordinary", "Ordinary App", usedDaysAgo = 90),
        )
        val custom = mapOf(
            "app.ultimate.orbitpreview" to Replacement("app.ultimate.orbitpreview", "Orbit", "squeeze", Coverage.Full),
            "app.ultimate.companion" to Replacement("app.ultimate.companion", "Companion", "squeeze", Coverage.Full),
        )
        val ov = DeclutterEngine.classify(apps, now, usageKnown = true, availableTools = fullTools, customReplacements = custom)
        assertEquals(listOf("com.example.ordinary"), ov.allCandidates.map { it.packageName })
    }

    // ───────────────────────────── Precious rules ─────────────────────────────

    @Test fun preciousAppsCarryFlagAndAreNeverSuggestedForRemoval() {
        val apps = listOf(
            appInput("com.google.android.apps.authenticator2", "Google Authenticator", usedDaysAgo = 90),
            appInput("com.samsung.android.spay", "Samsung Wallet", usedDaysAgo = 90),
            appInput("org.thoughtcrime.securesms", "Signal", usedDaysAgo = 90),
            appInput("com.chase.sig.android", "Chase Mobile Bank", usedDaysAgo = 90),
            appInput("com.example.game", "Chess Classic", usedDaysAgo = 90),
        )
        val ov = DeclutterEngine.classify(apps, now, usageKnown = true, availableTools = fullTools)
        val preciousPkgs = ov.allCandidates.filter { it.precious }.map { it.packageName }.toSet()
        assertEquals(
            setOf(
                "com.google.android.apps.authenticator2",
                "com.samsung.android.spay",
                "org.thoughtcrime.securesms",
                "com.chase.sig.android",
            ),
            preciousPkgs,
        )
        assertEquals(listOf("com.example.game"), DeclutterEngine.suggestedForRemoval(ov.allCandidates).map { it.packageName })
    }

    // ───────────────────────────── Notes exclusion ─────────────────────────────

    @Test fun notesAppsAreNeverOfferedAsReplaceableEvenIfIdleOrCustomMarked() {
        val samsungNotes = appInput("com.samsung.android.app.notes", "Samsung Notes", usedDaysAgo = 2)
        val googleKeep = appInput("com.google.android.keep", "Google Keep", usedDaysAgo = 5)
        val idleNotes = appInput("com.socialnmobile.dictapps.notepad.color.note", "ColorNote Notepad", usedDaysAgo = 75)
        val memoApp = appInput("com.example.quickmemo", "Quick Memo", usedDaysAgo = 1)
        val voiceMemo = appInput("com.example.voicememo", "Voice Memo", usedDaysAgo = 1)

        val custom = mapOf(
            "com.samsung.android.app.notes" to Replacement("com.samsung.android.app.notes", "Samsung Notes", "edge-gestures", Coverage.Full),
        )

        val ov = DeclutterEngine.classify(
            listOf(samsungNotes, googleKeep, idleNotes, memoApp, voiceMemo),
            now,
            usageKnown = true,
            availableTools = fullTools,
            customReplacements = custom,
        )

        assertTrue("No notes/memo app may appear in Replaceable", ov.replaceable.isEmpty())
        assertTrue("Idle notes must stay out of the removal deck", ov.allCandidates.isEmpty())
        assertTrue(ov.notUsed.isEmpty())
    }

    // ───────────────────────────── Extended replacements ─────────────────────────────

    @Test fun extendedReplacementsMatchOhoFlashlightAndThirdPartyLaunchers() {
        val oho = appInput("com.samsung.android.sidegesturepad", "One Hand Operation +", usedDaysAgo = 0)
        val homeUp = appInput("com.samsung.android.app.homestar", "Home Up", usedDaysAgo = 0)
        val flashlight = appInput("com.example.bright", "Super Bright Flashlight", usedDaysAgo = 0)
        val pytorch = appInput("org.pytorch.demo", "PyTorch Demo", usedDaysAgo = 0)
        val launcher = appInput("com.teslacoilsw.launcher", "Nova Launcher", usedDaysAgo = 0)
        val sysLauncher = appInput("com.sec.android.app.launcher", "One UI Home Launcher", usedDaysAgo = 0, isSystem = true)

        val ov = DeclutterEngine.classify(
            listOf(oho, homeUp, flashlight, pytorch, launcher, sysLauncher),
            now,
            usageKnown = true,
            availableTools = fullTools,
        )
        val byPkg = ov.replaceable.associateBy { it.packageName }

        assertEquals(setOf("com.samsung.android.sidegesturepad", "com.example.bright", "com.teslacoilsw.launcher"), byPkg.keys)

        val ohoRep = byPkg.getValue("com.samsung.android.sidegesturepad").replacement!!
        assertEquals("edge-gestures", ohoRep.replacement.toolId)
        assertEquals(Coverage.Mostly, ohoRep.replacement.coverage)
        assertTrue(ohoRep.replacement.missing.isNotEmpty())
        assertFalse(ohoRep.safe)

        val flashRep = byPkg.getValue("com.example.bright").replacement!!
        assertEquals("edge-gestures", flashRep.replacement.toolId)
        assertEquals(Coverage.Mostly, flashRep.replacement.coverage)

        val launchRep = byPkg.getValue("com.teslacoilsw.launcher").replacement!!
        assertEquals("launcher", launchRep.replacement.toolId)
        assertEquals(Coverage.Mostly, launchRep.replacement.coverage)
        assertTrue(
            "Launcher note/missing must mention layout",
            (launchRep.replacement.note.orEmpty() + launchRep.replacement.missing.joinToString(" ")).contains("layout", ignoreCase = true),
        )
    }

    // ───────────────────────────── Kept-list 90-day expiry ─────────────────────────────

    @Test fun keptListSuppressesFor90DaysThenExpires() {
        val app = appInput("com.ex.idle", "Idle App", usedDaysAgo = 80)
        val keptAt = now - 89 * day
        val kept = mapOf(app.packageName to KeptRecord(app.packageName, app.label, keptAt))

        // At 89 days: still active (1 day remaining), suppressed from Declutter.
        assertTrue(KeptRules.isActive(kept.getValue(app.packageName), now))
        assertEquals(1L, KeptRules.daysRemaining(kept.getValue(app.packageName), now))
        val day89 = DeclutterEngine.classify(listOf(app), now, usageKnown = true, availableTools = fullTools, kept = kept)
        assertTrue(day89.allCandidates.isEmpty())
        assertEquals(1, day89.activeKept.size)

        // At exactly 90 days: expired, reappears in Declutter.
        val atDay90 = keptAt + 90 * day
        assertFalse(KeptRules.isActive(kept.getValue(app.packageName), atDay90))
        assertEquals(0L, KeptRules.daysRemaining(kept.getValue(app.packageName), atDay90))
        val day90 = DeclutterEngine.classify(listOf(app), atDay90, usageKnown = true, availableTools = fullTools, kept = kept)
        assertEquals(listOf(app.packageName), day90.allCandidates.map { it.packageName })
        assertTrue(day90.activeKept.isEmpty())

        // Defensive clock-skew check (now before keptAt): stays active, clamped to 90 days.
        assertEquals(90L, KeptRules.daysRemaining(KeptRecord("x", "X", now + 5 * day), now))
    }

    // ───────────────────────────── Uninstall verifier (pure logic) ─────────────────────────────

    @Test fun uninstallVerifierChecksPackagePresenceRatherThanActivityResult() {
        val (goneStatus, goneDetail) = UninstallVerifier.verify(launchSucceeded = true, isStillInstalled = { false })
        assertEquals(RemovalStatus.Removed, goneStatus)
        assertNull(goneDetail)

        val (stillStatus, stillDetail) = UninstallVerifier.verify(launchSucceeded = true, isStillInstalled = { true })
        assertEquals(RemovalStatus.Kept, stillStatus)
        assertNotNull(stillDetail)

        val (launchErrStatus, launchErrDetail) = UninstallVerifier.verify(launchSucceeded = false, isStillInstalled = { false }, errorMessage = "No activity")
        assertEquals(RemovalStatus.Failed, launchErrStatus)
        assertEquals("No activity", launchErrDetail)

        val (queryErrStatus, queryErrDetail) = UninstallVerifier.verify(launchSucceeded = true, isStillInstalled = { throw SecurityException("denied") })
        assertEquals(RemovalStatus.Failed, queryErrStatus)
        assertEquals("denied", queryErrDetail)
    }

    // ───────────────────────────── Freed-space math & cache non-doubling ─────────────────────────────

    @Test fun storageSizeSubtractsCacheFromDataAndNeverDoubleCounts() {
        val full = DeclutterSizes.compute(
            apkBytes = 40 * mb,
            storageAppBytes = 100 * mb,
            storageDataBytes = 300 * mb, // already includes 80 MB cache
            storageCacheBytes = 80 * mb,
        )
        assertEquals(SizeSource.FullStorage, full.source)
        assertEquals(100 * mb, full.appBytes)
        assertEquals(220 * mb, full.userDataBytes)
        assertEquals(80 * mb, full.cacheBytes)
        assertEquals(400 * mb, full.totalBytes) // NOT 480 MB

        // Edge case: OEM reports cacheBytes > dataBytes -> clamp userDataBytes to 0.
        val odd = DeclutterSizes.compute(apkBytes = 10 * mb, storageAppBytes = 50 * mb, storageDataBytes = 20 * mb, storageCacheBytes = 35 * mb)
        assertEquals(0L, odd.userDataBytes)
        assertEquals(20 * mb, odd.cacheBytes)
        assertEquals(70 * mb, odd.totalBytes)

        // Without StorageStatsManager -> APK size only, clearly labeled.
        val apkOnly = DeclutterSizes.compute(apkBytes = 24 * mb, storageAppBytes = null, storageDataBytes = null, storageCacheBytes = null)
        assertEquals(SizeSource.ApkOnly, apkOnly.source)
        assertEquals(24 * mb, apkOnly.totalBytes)
        assertEquals("APK size only", apkOnly.label)
    }

    @Test fun freedSpaceCountsOnlyRemovedAppsAndFormatsHeadlines() {
        val ov = DeclutterEngine.classify(
            listOf(
                appInput("com.a", "App A", appMb = 100, dataWithCacheMb = 200, cacheMb = 50, usedDaysAgo = 60),
                appInput("com.b", "App B", appMb = 50, dataWithCacheMb = 100, cacheMb = 20, usedDaysAgo = 60),
                appInput("com.c", "App C", appMb = 80, dataWithCacheMb = 120, cacheMb = 10, usedDaysAgo = 60),
            ),
            now,
            usageKnown = true,
            availableTools = fullTools,
        )
        val byPkg = ov.allCandidates.associateBy { it.packageName }
        val entries = listOf(
            RemovalEntry(byPkg.getValue("com.a"), RemovalStatus.Removed),
            RemovalEntry(byPkg.getValue("com.b"), RemovalStatus.Kept, detail = "Cancelled"),
            RemovalEntry(byPkg.getValue("com.c"), RemovalStatus.Failed, detail = "Error"),
        )
        val summary = DeclutterEngine.sessionSummary(entries, keptInDeckCount = 2)
        assertEquals(300 * mb, summary.freedBytes) // ONLY App A (100 + 200)
        assertEquals(1, summary.removedCount)
        assertEquals(2, summary.keptCount)
        assertEquals(1, summary.stillInstalledCount)
        assertEquals(1, summary.failedCount)
        assertEquals("Estimated recovery 300 MB · 1 removed · 2 kept in review · 1 still installed · 1 failed", DeclutterEngine.doneHeadline(summary))

        assertEquals("market://details?id=com.a", ReinstallLinks.marketUri("com.a"))
        assertEquals("https://play.google.com/store/apps/details?id=com.a", ReinstallLinks.webUrl("com.a"))
    }

    // ───────────────────────────── Deck state & Undo ─────────────────────────────

    @Test fun deckDecisionsUndoAndTransitionToSummary() {
        val ov = DeclutterEngine.classify(
            listOf(
                appInput("com.one", "App One", appMb = 100, dataWithCacheMb = 50, cacheMb = 10, usedDaysAgo = 60),
                appInput("com.two", "App Two", appMb = 80, dataWithCacheMb = 20, cacheMb = 5, usedDaysAgo = 60),
            ),
            now,
            usageKnown = true,
            availableTools = fullTools,
        )
        var state = DeclutterUiState(
            usageAccess = true,
            usageKnown = true,
            overview = ov,
            stage = DeclutterStage.Deck(),
            deckQueue = ov.allCandidates,
            deckTotal = ov.allCandidates.size,
        )

        // Swipe left (Remove) on first card -> stays on deck with 1 left.
        state = DeclutterEngine.applyDecision(state, DeckDecision.Remove)
        assertEquals(1, state.deckQueue.size)
        assertEquals(1, state.queuedRemoveCandidates.size)
        assertEquals(150 * mb, state.queuedRemoveBytes)

        // Undo -> brings first card back on top and empties removal queue.
        val (afterUndo, undone) = DeclutterEngine.undoLastDecision(state)
        assertEquals("com.one", undone?.candidate?.packageName)
        assertEquals(2, afterUndo.deckQueue.size)
        assertEquals(0, afterUndo.queuedRemoveCandidates.size)

        // Now Remove first, Keep second -> transitions to Summary with 1 app.
        state = DeclutterEngine.applyDecision(afterUndo, DeckDecision.Remove)
        state = DeclutterEngine.applyDecision(state, DeckDecision.Keep)
        assertEquals(DeclutterStage.Summary, state.stage)
        assertEquals(listOf("com.one"), state.summaryItems.map { it.packageName })
        assertEquals(setOf("com.one"), state.summarySelected)
        assertEquals("Remove 1 app · free about 150 MB", DeclutterEngine.summaryHeadline(state.summaryItems))
    }

    @Test fun protectedLabelsOverrideKnownGuessesAndAcceptedCustomMarks() {
        val known = appInput("com.samsung.android.sidegesturepad", "MyNotes")
        val guess = appInput("com.ex.memo", "QuickMemo Voice Recorder")
        val marked = listOf(
            appInput("com.google.android.keep", "Local"),
            appInput("com.samsung.android.app.notes", "Local"),
            appInput("com.ex.wallet", "Flashlight"),
            appInput("org.thoughtcrime.securesms", "Signal"),
        )
        val custom = marked.associate { it.packageName to Replacement(it.packageName, it.label, "audio", Coverage.Full) }
        val apps = marked + known + guess
        for (usage in listOf(false, true)) {
            val ov = DeclutterEngine.classify(apps, now, usage, fullTools, custom, custom.keys)
            assertTrue(ov.replaceable.isEmpty())
            assertEquals(if (usage) setOf("com.ex.wallet", "org.thoughtcrime.securesms") else emptySet(),
                ov.notUsed.map { it.packageName }.toSet())
            assertTrue(ov.allCandidates.all { it.protectedApp && it.replacement == null })
            assertTrue(DeclutterEngine.suggestedForRemoval(ov.allCandidates).isEmpty())
        }
    }

    @Test fun keepExpiresToTheMillisecondInBothPiles() {
        val input = appInput("com.ex.light", "Flashlight")
        val record = KeptRecord(input.packageName, input.label, now - 90 * day)
        fun at(time: Long) = DeclutterEngine.classify(listOf(input), time, true, fullTools,
            kept = mapOf(input.packageName to record))
        assertEquals(1L, KeptRules.daysRemaining(record, now - 1))
        assertTrue(at(now - 1).allCandidates.isEmpty())
        assertEquals(0L, KeptRules.daysRemaining(record, now))
        assertEquals(2, at(now).allCandidates.single().piles.size)
    }

    @Test fun noUsageStillResolvesCustomAndGuessedToolsButNeverInfersIdle() {
        val apps = listOf(appInput("a", "Flashlight"), appInput("b", "Other"), appInput("c", "Launcher"))
            .map { it.copy(storageDataBytes = null) }
        val custom = mapOf("b" to Replacement("b", "Other", "audio", Coverage.Full))
        val ov = DeclutterEngine.classify(apps, now, false, fullTools - "launcher", custom)
        assertEquals(setOf("a", "b"), ov.replaceable.map { it.packageName }.toSet())
        assertTrue(ov.notUsed.isEmpty())
        assertTrue(ov.replaceable.all { it.idleDays == null && !it.atLeast && it.size.source == SizeSource.ApkOnly })
        assertEquals(40 * mb, ov.totalPotentialBytes)
    }

    private fun cards() = DeclutterEngine.classify(
        listOf(appInput("a", "Alpha"), appInput("b", "Beta"), appInput("c", "Chess")),
        now, true, fullTools,
    ).allCandidates

    @Test fun finalKeepAndLaterCanBeUndoneWithoutLosingPriorKeepRecord() {
        val first = cards().first()
        val previous = KeptRecord(first.packageName, "Older label", now - 91 * day)
        val deck = DeclutterUiState(stage = DeclutterStage.Deck(), deckQueue = listOf(first), deckTotal = 1)
        for (decision in DeckDecision.values()) {
            val decided = DeclutterEngine.applyDecision(deck, decision, previous)
            assertEquals(if (decision == DeckDecision.Remove) DeclutterStage.Summary else DeclutterStage.Done, decided.stage)
            val (restored, step) = DeclutterEngine.undoLastDecision(decided)
            assertEquals(deck, restored)
            assertEquals(previous, step?.previousKept)
            assertEquals(decision, step?.decision)
        }
    }

    @Test fun failedLaunchSkipsQueryAndUnknownPresenceNeverCountsAsRemoved() {
        val launch = UninstallVerifier.verify(false, { throw AssertionError("Unexpected query") })
        val query = UninstallVerifier.verify(true, { throw IllegalStateException() })
        for ((status, detail) in listOf(launch, query)) {
            assertEquals(RemovalStatus.Failed, status)
            assertFalse(detail.isNullOrBlank())
        }
    }

    @Test fun incompleteBackupReturnsToSummaryAndSuccessfulRetryUnlocksOnlyFirstPrompt() {
        val items = cards()
        val batch = DeclutterUiState(stage = DeclutterStage.Removing, backupStatusText = "Starting",
            summaryItems = items, summarySelected = items.map { it.packageName }.toSet(),
            removalEntries = items.map { RemovalEntry(it, backedUp = it.packageName == "a") })
        assertEquals(batch, DeclutterEngine.advanceRemoval(batch))
        val retry = DeclutterEngine.finishBackup(batch, setOf("b"))
        assertEquals(DeclutterStage.Summary, retry.stage)
        assertEquals(batch.summarySelected, retry.summarySelected)
        assertTrue(retry.removalEntries.isEmpty())
        assertEquals(retry, DeclutterEngine.advanceRemoval(retry))
        val ready = DeclutterEngine.finishBackup(batch, setOf("b", "c"))
        assertTrue(ready.removalEntries.all { it.backedUp })
        val asking = DeclutterEngine.advanceRemoval(ready)
        assertEquals(listOf(RemovalStatus.Asking, RemovalStatus.Pending, RemovalStatus.Pending),
            asking.removalEntries.map { it.status })
        assertEquals(asking, DeclutterEngine.advanceRemoval(asking))
    }

    @Test fun sequentialRemovalPreservesResultsAndStopWaitsForCurrentPrompt() {
        val batch = DeclutterUiState(stage = DeclutterStage.Removing, removalEntries = cards().map { RemovalEntry(it) })
        var state = batch
        for ((i, result) in listOf(RemovalStatus.Failed, RemovalStatus.Removed, RemovalStatus.Kept).withIndex()) {
            state = DeclutterEngine.advanceRemoval(state)
            assertEquals(batch.removalEntries[i].candidate, state.removalEntries.single { it.status == RemovalStatus.Asking }.candidate)
            val stopping = state.copy(removingStopRequested = true)
            assertEquals(stopping, DeclutterEngine.advanceRemoval(stopping))
            state = state.copy(removalEntries = state.removalEntries.mapIndexed { index, entry ->
                if (index == i) entry.copy(status = result) else entry
            })
            val stopped = DeclutterEngine.advanceRemoval(state.copy(removingStopRequested = true))
            assertEquals(DeclutterStage.Done, stopped.stage)
            assertEquals(state.removalEntries.take(i + 1), stopped.removalEntries.take(i + 1))
            assertTrue(stopped.removalEntries.drop(i + 1).all { it.status == RemovalStatus.Kept })
        }
        val done = DeclutterEngine.advanceRemoval(state)
        assertEquals(DeclutterStage.Done, done.stage)
        assertEquals(60 * mb, DeclutterEngine.sessionSummary(done.removalEntries, 0).freedBytes)
        assertEquals(done, DeclutterEngine.advanceRemoval(done))
    }

    // ───────────────────────────── Summary re-entry and headlines ─────────────────────────────

    @Test fun summaryKeepsUncheckedAppsUncheckedAfterGoingBackToTheDeck() {
        val ov = DeclutterEngine.classify(
            listOf(
                appInput("com.one", "App One", usedDaysAgo = 60),
                appInput("com.two", "App Two", usedDaysAgo = 59),
                appInput("com.three", "App Three", usedDaysAgo = 58),
            ),
            now,
            usageKnown = true,
            availableTools = fullTools,
        )
        var state = DeclutterUiState(
            overview = ov,
            stage = DeclutterStage.Deck(),
            deckQueue = ov.allCandidates,
            deckTotal = ov.allCandidates.size,
        )
        val (first, second, third) = ov.allCandidates.map { it.packageName }
        state = DeclutterEngine.applyDecision(state, DeckDecision.Remove)
        state = DeclutterEngine.applyDecision(state, DeckDecision.Remove)
        state = DeclutterEngine.toSummary(state)
        assertEquals(setOf(first, second), state.summarySelected)

        // Uncheck one, go back to the deck, file the last card: the unchecked app stays unchecked.
        state = DeclutterEngine.toggleSummaryItem(state, first)
        assertEquals(setOf(second), state.summarySelected)
        state = state.copy(stage = DeclutterStage.Deck())
        state = DeclutterEngine.applyDecision(state, DeckDecision.Remove)
        assertEquals(DeclutterStage.Summary, state.stage)
        assertEquals(listOf(first, second, third), state.summaryItems.map { it.packageName })
        assertEquals(setOf(second, third), state.summarySelected)

        // Re-checking clears the exclusion.
        state = DeclutterEngine.toggleSummaryItem(state, first)
        assertEquals(setOf(first, second, third), state.summarySelected)
        assertTrue(state.summaryExcluded.isEmpty())
    }

    @Test fun undoingARemoveForgetsThatAppsEarlierUncheck() {
        val ov = DeclutterEngine.classify(
            listOf(appInput("com.one", "App One", usedDaysAgo = 60), appInput("com.two", "App Two", usedDaysAgo = 59)),
            now,
            usageKnown = true,
            availableTools = fullTools,
        )
        var state = DeclutterUiState(overview = ov, stage = DeclutterStage.Deck(), deckQueue = ov.allCandidates, deckTotal = 2)
        state = DeclutterEngine.applyDecision(state, DeckDecision.Remove)
        state = DeclutterEngine.applyDecision(state, DeckDecision.Remove)
        val last = state.summaryItems.last().packageName
        state = DeclutterEngine.toggleSummaryItem(state, last)
        state = DeclutterEngine.undoLastDecision(state).first
        assertFalse(last in state.summaryExcluded)
        state = DeclutterEngine.applyDecision(state, DeckDecision.Remove)
        assertTrue("Filing it again is a fresh choice", last in state.summarySelected)
    }

    @Test fun headlinesOnlyWrapBetweenSegments() {
        val nb = '\u00A0'
        assertEquals(
            "Remove${nb}3${nb}apps · free${nb}about${nb}384${nb}MB",
            keepSegmentsTogether("Remove 3 apps · free about 384 MB"),
        )
        assertEquals(
            "Estimated${nb}recovery${nb}384${nb}MB · 3${nb}removed · 2${nb}kept",
            keepSegmentsTogether("Estimated recovery 384 MB · 3 removed · 2 kept"),
        )
    }
}
