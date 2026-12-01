package app.ultimate.tune

import kotlin.math.roundToInt

/**
 * Pure Kotlin state machine for Tune Overview's curated **Fix Now** list.
 *
 * Honesty invariants:
 * - A public-API-verifiable item is marked [FixStatus.Verified] ONLY after a subsequent re-measure observes
 *   the underlying Android setting/state actually changed — never on button tap or on faith.
 * - Verified *setting* changes are explicitly distinguished from verified *battery savings*.
 * - Unobservable toggles (e.g. OEM Battery Protection / per-app background restriction) can only be marked
 *   [FixStatus.Reviewed] by the user and are NEVER shown as system-verified.
 * - Storage/cache items stay on the Storage tab unless storage is critically low (< 10% free).
 */
object TuneFixNow {
    const val ID_USAGE_ACCESS = "grant-usage-access"
    const val ID_BATTERY_SAVER = "high-drain-saver"
    const val ID_DISPLAY_REFRESH = "display-refresh-rate"
    const val ID_DISPLAY_TIMEOUT = "display-timeout"
    const val ID_DISPLAY_BRIGHTNESS = "display-brightness"
    const val ID_STORAGE_CRITICAL = "storage-low"
    const val ID_BATTERY_PROTECTION = "battery-protection"
    const val PREFIX_APP_DRAIN = "app-drain-"
    const val PREFIX_OWN_SESSION = "own-session-"

    const val BACKGROUND_RESTRICTION_WARNING =
        "Warning: restricting background activity can delay or break messaging, alarms, wearables, or VPNs."

    const val BRIGHTNESS_TRADEOFF =
        "Trade-off: lowering brightness or enabling Adaptive Brightness saves screen power but may look dimmer outdoors."

    const val MAX_OVERVIEW_ITEMS = 6

    /** Records that the user opened Settings or ran an action — NEVER grants Verified on tap! */
    fun recordAttempt(memory: FixNowMemory, id: String): FixNowMemory =
        memory.copy(attemptedIds = memory.attemptedIds + id)

    /** Marks a non-public-API item as Reviewed (unverified). Refuses to fake Verified. */
    fun markReviewed(memory: FixNowMemory, id: String): FixNowMemory =
        memory.copy(
            reviewedIds = memory.reviewedIds + id,
            dismissedIds = memory.dismissedIds - id,
        )

    /** Dismisses an item so it stays hidden across sessions until reset. */
    fun dismiss(memory: FixNowMemory, id: String): FixNowMemory =
        memory.copy(dismissedIds = memory.dismissedIds + id)

    /** Restores previously dismissed items. */
    fun resetDismissed(memory: FixNowMemory): FixNowMemory =
        memory.copy(dismissedIds = emptySet())

    /**
     * Checks whether a public-API-verifiable condition is currently satisfied in [input].
     * Returns `null` for items whose state Android does not expose to unrooted apps.
     */
    fun isPublicConditionSatisfied(id: String, input: TuneInput): Boolean? = when {
        id == ID_USAGE_ACCESS -> input.usageAccess
        id == ID_BATTERY_SAVER -> input.thermal.powerSaveMode
        id == ID_DISPLAY_REFRESH -> {
            val hz = input.display.refreshRateHz ?: return null
            hz <= TuneEngine.HIGH_REFRESH_HZ || input.display.lowerRefreshOptionHz == null
        }
        id == ID_DISPLAY_TIMEOUT -> {
            val ms = input.display.screenTimeoutMs ?: return null
            ms <= TuneEngine.HIGH_TIMEOUT_MS
        }
        id == ID_DISPLAY_BRIGHTNESS -> {
            val bp = input.display.brightnessPercent ?: return null
            bp <= TuneEngine.HIGH_BRIGHTNESS_PCT || input.display.adaptiveBrightness == true
        }
        id == ID_STORAGE_CRITICAL -> {
            val free = input.storage.freePercent ?: return null
            free >= 10
        }
        id.startsWith(PREFIX_OWN_SESSION) -> {
            val sessionId = id.removePrefix(PREFIX_OWN_SESSION)
            input.radios.activeUltimateSessions.none { it.id == sessionId }
        }
        // Per-app background restriction and OEM Battery Protection are not readable via public APIs.
        id.startsWith(PREFIX_APP_DRAIN) || id == ID_BATTERY_PROTECTION -> null
        else -> null
    }

    /**
     * Reconciles [memory] against a fresh [TuneInput] measurement and returns the updated [FixNowMemory]
     * along with the curated Fix Now items for Overview.
     */
    fun evaluate(
        input: TuneInput,
        drain: DrainEstimate?,
        rankedApps: List<AppDrainRank>,
        habits: ChargingHabitsSummary,
        memory: FixNowMemory,
    ): Pair<List<FixNowItem>, FixNowMemory> {
        val nextVerified = memory.verifiedIds.toMutableSet()
        val nextAttempted = memory.attemptedIds.toMutableSet()

        // 1. Re-check every previously verified item: if the user reverted the setting, revoke Verified honestly.
        memory.verifiedIds.forEach { id ->
            val ok = isPublicConditionSatisfied(id, input)
            if (ok != true) {
                nextVerified.remove(id)
            }
        }

        // 2. Re-check every attempted item: promote to Verified ONLY if the fresh measurement proves the fact changed.
        memory.attemptedIds.forEach { id ->
            val ok = isPublicConditionSatisfied(id, input)
            if (ok == true) {
                nextVerified.add(id)
                nextAttempted.remove(id)
            }
        }

        val updatedMemory = memory.copy(
            attemptedIds = nextAttempted,
            verifiedIds = nextVerified,
        )

        val items = mutableListOf<FixNowItem>()

        // Active items (filtered by dismissedIds):

        // A. Usage Access (PublicApiVerifiable)
        if (ID_USAGE_ACCESS !in updatedMemory.dismissedIds) {
            if (!input.usageAccess) {
                items += FixNowItem(
                    id = ID_USAGE_ACCESS,
                    title = "Allow usage access for screen-off & app estimates",
                    detail = "Enables local 24 h usage estimates and screen-on/off overnight drain analysis. Nothing leaves the phone.",
                    evidence = "Usage access is currently off",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Suggested,
                    priority = TunePriority.High,
                    actionLabel = "Open usage access",
                    target = TuneTarget.UsageAccess,
                )
            } else if (ID_USAGE_ACCESS in updatedMemory.verifiedIds) {
                items += FixNowItem(
                    id = ID_USAGE_ACCESS,
                    title = "Usage access enabled",
                    detail = "Confirmed via Android's usage access check. Tune can now classify screen-on/off intervals as samples arrive.",
                    evidence = "Setting verified on re-measure",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Verified,
                    priority = TunePriority.Low,
                )
            }
        }

        // B. High measured drain -> Battery Saver (PublicApiVerifiable via PowerManager.isPowerSaveMode)
        val highDrain = drain != null && !drain.resolutionLimited && drain.pctPerHour > 6f
        if (ID_BATTERY_SAVER !in updatedMemory.dismissedIds) {
            if (highDrain && input.thermal.powerSaveMode != true) {
                items += FixNowItem(
                    id = ID_BATTERY_SAVER,
                    title = "Turn on Battery Saver (${TuneEngine.formatDecimal(drain!!.pctPerHour)}%/hr drain)",
                    detail = "Limits background wakeups and animations right away while unplugged. Confirm in Android Settings.",
                    evidence = formatDrainEvidence(drain),
                    tradeOffNote = "Trade-off: may pause background sync, visual effects, and always-on display while active.",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Suggested,
                    priority = TunePriority.High,
                    actionLabel = "Open Battery Saver",
                    target = TuneTarget.BatterySaver,
                )
            } else if (ID_BATTERY_SAVER in updatedMemory.verifiedIds && input.thermal.powerSaveMode == true) {
                items += FixNowItem(
                    id = ID_BATTERY_SAVER,
                    title = "Battery Saver is on",
                    detail = "Setting change confirmed via PowerManager. Verifying actual battery savings needs more unplugged history under similar use.",
                    evidence = "PowerManager reports Battery Saver active",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Verified,
                    priority = TunePriority.Low,
                )
            }
        }

        // C. Leftover active Ultimate live sensor sessions (PublicApiVerifiable + OwnAppAction)
        input.radios.activeUltimateSessions.forEach { session ->
            val id = "$PREFIX_OWN_SESSION${session.id}"
            if (id !in updatedMemory.dismissedIds) {
                items += FixNowItem(
                    id = id,
                    title = "Stop active Ultimate ${session.module} session",
                    detail = "${session.label}. Stops Ultimate's own session inside this app immediately.",
                    evidence = "Live session running inside Ultimate",
                    provenance = Provenance.OwnAppAction,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Suggested,
                    priority = if (session.sensitive) TunePriority.High else TunePriority.Medium,
                    actionLabel = "Stop ${session.module}",
                    ownAction = OwnAction.StopUltimateSession(session.id),
                )
            }
        }
        updatedMemory.verifiedIds
            .filter { it.startsWith(PREFIX_OWN_SESSION) && it !in updatedMemory.dismissedIds }
            .forEach { id ->
                val name = id.removePrefix(PREFIX_OWN_SESSION)
                items += FixNowItem(
                    id = id,
                    title = "Stopped Ultimate session ($name)",
                    detail = "Confirmed no longer running in Ultimate. Watch the timeline over the next hours to see endurance impact.",
                    evidence = "Verified inside Ultimate on re-measure",
                    provenance = Provenance.OwnAppAction,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Verified,
                    priority = TunePriority.Low,
                )
            }

        // D. Heavy background apps (TradeOffSuggested — Android does NOT expose restriction state; can only be Reviewed)
        if (input.usageAccess) {
            rankedApps.filter { it.score >= TuneEngine.HEAVY_BG_APP_SCORE }.take(2).forEach { app ->
                val id = "$PREFIX_APP_DRAIN${app.packageName}"
                if (id !in updatedMemory.dismissedIds) {
                    val reviewed = id in updatedMemory.reviewedIds
                    items += FixNowItem(
                        id = id,
                        title = "Review background battery for ${app.label}",
                        detail = "Restrict background activity in system Settings if you do not need it active in the background. Usage estimate only — not mAh.",
                        evidence = "${app.evidence} · estimate ${app.score}/100",
                        tradeOffNote = BACKGROUND_RESTRICTION_WARNING,
                        provenance = Provenance.SystemSetting,
                        verificationKind = FixVerificationKind.TradeOffSuggested,
                        status = if (reviewed) FixStatus.Reviewed else FixStatus.Suggested,
                        priority = if (reviewed) TunePriority.Low else if (app.score >= 55) TunePriority.High else TunePriority.Medium,
                        actionLabel = "Review background battery",
                        target = TuneTarget.AppBattery(app.packageName),
                    )
                }
            }
        }

        // E. Display refresh rate (PublicApiVerifiable)
        val disp = input.display
        val lowerHz = disp.lowerRefreshOptionHz
        if (ID_DISPLAY_REFRESH !in updatedMemory.dismissedIds) {
            if (disp.refreshRateHz != null && disp.refreshRateHz > TuneEngine.HIGH_REFRESH_HZ && lowerHz != null) {
                items += FixNowItem(
                    id = ID_DISPLAY_REFRESH,
                    title = "Review ${disp.refreshRateHz.roundToInt()} Hz display refresh rate",
                    detail = "Switching to $lowerHz Hz or adaptive smoothness in Display settings lowers screen power draw.",
                    evidence = "Current: ${disp.refreshRateHz.roundToInt()} Hz · lower mode: $lowerHz Hz",
                    tradeOffNote = "Trade-off: scrolling looks less fluid at $lowerHz Hz.",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Suggested,
                    priority = TunePriority.Medium,
                    actionLabel = "Display settings",
                    target = TuneTarget.DisplaySettings,
                )
            } else if (ID_DISPLAY_REFRESH in updatedMemory.verifiedIds && disp.refreshRateHz != null) {
                items += FixNowItem(
                    id = ID_DISPLAY_REFRESH,
                    title = "Refresh rate lowered to ${disp.refreshRateHz.roundToInt()} Hz",
                    detail = "Display mode change confirmed on re-measure. Measuring real screen-on endurance impact takes more unplugged time.",
                    evidence = "DisplayManager reports ${disp.refreshRateHz.roundToInt()} Hz",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Verified,
                    priority = TunePriority.Low,
                )
            }
        }

        // F. Display timeout (PublicApiVerifiable)
        if (ID_DISPLAY_TIMEOUT !in updatedMemory.dismissedIds) {
            if (disp.screenTimeoutMs != null && disp.screenTimeoutMs > TuneEngine.HIGH_TIMEOUT_MS) {
                items += FixNowItem(
                    id = ID_DISPLAY_TIMEOUT,
                    title = "Shorten ${TuneEngine.formatDuration(disp.screenTimeoutMs)} screen timeout",
                    detail = "Setting screen timeout to 30 s or 1 min avoids wasting display power after setting the phone down.",
                    evidence = "Screen timeout: ${TuneEngine.formatDuration(disp.screenTimeoutMs)}",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Suggested,
                    priority = if (disp.screenTimeoutMs >= TuneEngine.VERY_HIGH_TIMEOUT_MS) TunePriority.Medium else TunePriority.Low,
                    actionLabel = "Display settings",
                    target = TuneTarget.DisplaySettings,
                )
            } else if (ID_DISPLAY_TIMEOUT in updatedMemory.verifiedIds && disp.screenTimeoutMs != null) {
                items += FixNowItem(
                    id = ID_DISPLAY_TIMEOUT,
                    title = "Screen timeout set to ${TuneEngine.formatDuration(disp.screenTimeoutMs)}",
                    detail = "Setting change confirmed on re-measure.",
                    evidence = "Settings reports ${TuneEngine.formatDuration(disp.screenTimeoutMs)}",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.PublicApiVerifiable,
                    status = FixStatus.Verified,
                    priority = TunePriority.Low,
                )
            }
        }

        // G. Display brightness (TradeOffSuggested; verifiable if lowered / adaptive turned on, or can be Reviewed)
        val bp = disp.brightnessPercent
        if (ID_DISPLAY_BRIGHTNESS !in updatedMemory.dismissedIds) {
            if (bp != null && bp > TuneEngine.HIGH_BRIGHTNESS_PCT) {
                val reviewed = ID_DISPLAY_BRIGHTNESS in updatedMemory.reviewedIds
                items += FixNowItem(
                    id = ID_DISPLAY_BRIGHTNESS,
                    title = "Display brightness is at $bp%",
                    detail = if (disp.adaptiveBrightness == false) {
                        "Manual brightness is high with Adaptive Brightness off."
                    } else {
                        "Brightness is high right now — dimming slightly reduces screen draw."
                    },
                    evidence = "Brightness $bp% · Adaptive: ${if (disp.adaptiveBrightness == true) "On" else if (disp.adaptiveBrightness == false) "Off" else "Unavailable"}",
                    tradeOffNote = BRIGHTNESS_TRADEOFF,
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.TradeOffSuggested,
                    status = if (reviewed) FixStatus.Reviewed else FixStatus.Suggested,
                    priority = if (reviewed) TunePriority.Low else TunePriority.Medium,
                    actionLabel = "Display settings",
                    target = TuneTarget.DisplaySettings,
                )
            } else if (ID_DISPLAY_BRIGHTNESS in updatedMemory.verifiedIds && bp != null) {
                items += FixNowItem(
                    id = ID_DISPLAY_BRIGHTNESS,
                    title = "Brightness adjusted ($bp%)",
                    detail = "Display setting change confirmed on re-measure.",
                    evidence = "Brightness $bp%",
                    provenance = Provenance.SystemSetting,
                    verificationKind = FixVerificationKind.TradeOffSuggested,
                    status = FixStatus.Verified,
                    priority = TunePriority.Low,
                )
            }
        }

        // H. Critically low storage ONLY (< 10% free); regular cache/storage items remain on the Storage tab.
        val freePct = input.storage.freePercent
        if (ID_STORAGE_CRITICAL !in updatedMemory.dismissedIds && freePct != null && freePct < 10) {
            items += FixNowItem(
                id = ID_STORAGE_CRITICAL,
                title = "Storage critically low ($freePct% free)",
                detail = "Nearly full storage hurts responsiveness and updates. Clearing cache or files frees storage space (not a battery win).",
                evidence = "${TuneEngine.formatSize(input.storage.freeBytes)} free of ${TuneEngine.formatSize(input.storage.totalBytes)}",
                provenance = Provenance.SystemSetting,
                verificationKind = FixVerificationKind.PublicApiVerifiable,
                status = FixStatus.Suggested,
                priority = TunePriority.High,
                actionLabel = "Storage manager",
                target = TuneTarget.StorageManager,
            )
        }

        // I. Battery Protection (UserReviewedOnly — Android does not expose OEM charge-limit state; never reads OEM keys).
        val showChargeLimit = habits.overnightFullCount7d >= 1 ||
            habits.longSitAtFullCount7d >= 1 ||
            (input.thermal.charging == true && (input.thermal.batteryPercent ?: 0) >= 95) ||
            ID_BATTERY_PROTECTION in updatedMemory.reviewedIds
        if (showChargeLimit && ID_BATTERY_PROTECTION !in updatedMemory.dismissedIds) {
            val reviewed = ID_BATTERY_PROTECTION in updatedMemory.reviewedIds
            items += FixNowItem(
                id = ID_BATTERY_PROTECTION,
                title = "Review Battery Protection (80–85% limit)",
                detail = "Lifetime battery health only — does not extend today's runtime. Android does not expose this toggle, so mark it Reviewed after checking Settings.",
                evidence = if (habits.overnightFullCount7d > 0) {
                    "${habits.overnightFullCount7d} overnight ~100% charge${if (habits.overnightFullCount7d == 1) "" else "s"} in 7 d"
                } else {
                    "Charging near full (${input.thermal.batteryPercent ?: 100}%)"
                },
                tradeOffNote = "Trade-off: starts the day at 80–85% instead of 100% to preserve long-term cell capacity.",
                provenance = Provenance.SystemSetting,
                verificationKind = FixVerificationKind.UserReviewedOnly,
                status = if (reviewed) FixStatus.Reviewed else FixStatus.Suggested,
                priority = TunePriority.Low,
                actionLabel = "Battery settings",
                target = TuneTarget.BatteryProtection,
            )
        }

        val sorted = items.sortedWith(
            compareBy<FixNowItem> {
                when (it.status) {
                    FixStatus.Suggested -> 0
                    FixStatus.Verified -> 1
                    FixStatus.Reviewed -> 2
                }
            }.thenBy { it.priority.ordinal },
        ).take(MAX_OVERVIEW_ITEMS)

        return sorted to updatedMemory
    }

    internal fun formatDrainEvidence(drain: DrainEstimate): String {
        val dur = TuneEngine.formatDuration(drain.windowMinutes * 60_000L)
        return when {
            drain.resolutionLimited -> "0% drop over $dur (resolution-limited)"
            drain.totalDropPct == (drain.startPct - drain.endPct) -> "${drain.startPct}% → ${drain.endPct}% over $dur"
            else -> "${drain.totalDropPct}% total drop over $dur unplugged"
        }
    }
}
