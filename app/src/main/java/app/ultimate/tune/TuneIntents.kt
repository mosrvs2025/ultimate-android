package app.ultimate.tune

/**
 * Pure Kotlin system-settings deep-link targets and graceful Samsung/AOSP fallback chains.
 *
 * Tune never uses ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS or REQUEST_IGNORE_BATTERY_OPTIMIZATIONS;
 * every target opens a user-facing Android Settings screen that the user reviews and confirms.
 */
sealed interface TuneTarget {
    data class AppDetails(val packageName: String) : TuneTarget
    /**
     * One app's battery page (Unrestricted / Optimized / Restricted). Opened only for you to decide; Ultimate never writes it.
     * [manufacturer] picks the OEM step of the chain (Build.MANUFACTURER; empty in tests).
     */
    data class AppBattery(val packageName: String, val manufacturer: String = "") : TuneTarget
    data object BatteryOptimizationList : TuneTarget
    data object BatteryUsage : TuneTarget
    data object BatterySaver : TuneTarget
    data object AdaptiveBattery : TuneTarget
    /** Wherever this phone keeps its charge limit / Battery Protection. Opened only; Ultimate never reads or writes it. */
    data object BatteryProtection : TuneTarget
    data object DisplaySettings : TuneTarget
    data object DeveloperOptions : TuneTarget
    data object StorageManager : TuneTarget
    data object UsageAccess : TuneTarget
    data object WirelessSettings : TuneTarget
    data object LocationSettings : TuneTarget
}

/** One candidate Android Intent specification (pure Kotlin, no Android framework dependency). */
data class IntentCandidate(
    val action: String,
    val dataUri: String? = null,
    val label: String,
    /** String extras for the intent (e.g. the app's package for per-app battery pages). */
    val extras: Map<String, String> = emptyMap(),
    /** What to tap once this page is open; shown when Tune had to fall back to it. */
    val instructions: String? = null,
)

/** Result of resolving a [TuneTarget] against what the phone actually supports. */
data class ResolvedTarget(
    val candidate: IntentCandidate,
    val usedFallback: Boolean,
)

object TuneIntents {
    const val ACTION_APPLICATION_DETAILS_SETTINGS = "android.settings.APPLICATION_DETAILS_SETTINGS"
    const val ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS = "android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS"
    const val ACTION_POWER_USAGE_SUMMARY = "android.intent.action.POWER_USAGE_SUMMARY"
    const val ACTION_BATTERY_SAVER_SETTINGS = "android.settings.BATTERY_SAVER_SETTINGS"
    const val ACTION_SAMSUNG_BATTERY = "com.samsung.android.sm.ACTION_BATTERY"
    const val ACTION_DISPLAY_SETTINGS = "android.settings.DISPLAY_SETTINGS"
    const val ACTION_APPLICATION_DEVELOPMENT_SETTINGS = "android.settings.APPLICATION_DEVELOPMENT_SETTINGS"
    const val ACTION_DEVICE_INFO_SETTINGS = "android.settings.DEVICE_INFO_SETTINGS"
    const val ACTION_MANAGE_STORAGE = "android.os.storage.action.MANAGE_STORAGE"
    const val ACTION_INTERNAL_STORAGE_SETTINGS = "android.settings.INTERNAL_STORAGE_SETTINGS"
    const val ACTION_USAGE_ACCESS_SETTINGS = "android.settings.USAGE_ACCESS_SETTINGS"
    const val ACTION_WIRELESS_SETTINGS = "android.settings.WIRELESS_SETTINGS"
    const val ACTION_WIFI_SETTINGS = "android.settings.WIFI_SETTINGS"
    const val ACTION_LOCATION_SOURCE_SETTINGS = "android.settings.LOCATION_SOURCE_SETTINGS"
    const val ACTION_SETTINGS = "android.settings.SETTINGS"
    /** AOSP Settings' per-app battery page (Android 12+), exported by Pixel and many OEM Settings apps; resolved before use. */
    const val ACTION_VIEW_ADVANCED_POWER_USAGE_DETAIL = "android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL"
    /** AOSP's per-app battery page action (hidden in the SDK, exported by some OEM Settings apps such as OnePlus); resolved before use. */
    const val ACTION_APP_BATTERY_SETTINGS = "android.settings.APP_BATTERY_SETTINGS"
    const val EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE"

    /**
     * Per-app battery pages that an OEM documents or ships publicly, by lower-case manufacturer. Empty on purpose for now:
     * no Samsung per-app battery intent is public, and Tune does not guess private ones (it never reads or writes Samsung's
     * own battery keys either). Samsung therefore goes straight to the standard pages below, then to Device Care's battery.
     */
    val OEM_APP_BATTERY: Map<String, (String) -> List<IntentCandidate>> = emptyMap()

    /**
     * The OEM-safe chain for one app's battery setting: OEM per-app page (if any) -> Android's per-app battery page ->
     * App info (whose Battery entry holds the same choice on every Android 12+ phone, Samsung included) -> the OEM's battery
     * screen -> Battery usage -> general Settings. Android's per-app page is tried as APP_BATTERY_SETTINGS first, then
     * VIEW_ADVANCED_POWER_USAGE_DETAIL. Every fallback step says what to tap there.
     */
    fun appBatteryChain(packageName: String, manufacturer: String): List<IntentCandidate> = buildList {
        val oem = manufacturer.trim().lowercase()
        val pkg = "package:$packageName"
        OEM_APP_BATTERY[oem]?.let { addAll(it(packageName)) }
        add(IntentCandidate(ACTION_APP_BATTERY_SETTINGS, pkg, "App battery settings", mapOf(EXTRA_APP_PACKAGE to packageName),
            "Choose Optimized or Restricted if you don't need it running in the background."))
        add(IntentCandidate(ACTION_VIEW_ADVANCED_POWER_USAGE_DETAIL, pkg, "App battery", instructions = "Choose Optimized or Restricted if you don't need it running in the background."))
        add(IntentCandidate(ACTION_APPLICATION_DETAILS_SETTINGS, pkg, "App info (tap Battery)", instructions = "Tap Battery, then choose Optimized or Restricted."))
        if (oem == "samsung") add(IntentCandidate(ACTION_SAMSUNG_BATTERY, null, "Device Care battery", instructions = "Tap Background usage limits, then add the app to Sleeping apps if you don't need it."))
        add(IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage", instructions = "Tap the app in the list, then choose Optimized or Restricted."))
        add(IntentCandidate(ACTION_SETTINGS, null, "Settings", instructions = "Open Apps, pick the app, then Battery, and choose Optimized or Restricted."))
    }

    /** Ordered candidate chain from most specific to universal Settings fallback. */
    fun candidates(target: TuneTarget): List<IntentCandidate> = when (target) {
        is TuneTarget.AppDetails -> listOf(
            IntentCandidate(ACTION_APPLICATION_DETAILS_SETTINGS, "package:${target.packageName}", "App info & battery"),
            IntentCandidate(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, null, "Battery optimisation list"),
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        is TuneTarget.AppBattery -> appBatteryChain(target.packageName, target.manufacturer)
        TuneTarget.BatteryOptimizationList -> listOf(
            IntentCandidate(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, null, "Battery optimisation"),
            IntentCandidate(ACTION_SAMSUNG_BATTERY, null, "Device Care battery"),
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.BatteryProtection -> listOf(
            IntentCandidate(ACTION_SAMSUNG_BATTERY, null, "Device Care battery", instructions = "Tap More battery settings, then Protect battery (or Battery protection)."),
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery settings", instructions = "Look for Battery protection, Charging optimization or Adaptive charging."),
            IntentCandidate(ACTION_BATTERY_SAVER_SETTINGS, null, "Battery saver", instructions = "Go back one level to Battery and look for Battery protection or Charging optimization."),
            IntentCandidate(ACTION_SETTINGS, null, "Settings", instructions = "Open Battery (or Battery and device care), then Battery protection or Charging optimization."),
        )
        TuneTarget.BatteryUsage -> listOf(
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage"),
            IntentCandidate(ACTION_SAMSUNG_BATTERY, null, "Device Care battery"),
            IntentCandidate(ACTION_BATTERY_SAVER_SETTINGS, null, "Battery saver"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.BatterySaver -> listOf(
            IntentCandidate(ACTION_BATTERY_SAVER_SETTINGS, null, "Battery saver"),
            IntentCandidate(ACTION_SAMSUNG_BATTERY, null, "Device Care battery"),
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.AdaptiveBattery -> listOf(
            IntentCandidate(ACTION_SAMSUNG_BATTERY, null, "Device Care battery"),
            IntentCandidate(ACTION_BATTERY_SAVER_SETTINGS, null, "Adaptive battery / Battery saver"),
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage"),
            IntentCandidate(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, null, "Battery optimisation"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.DisplaySettings -> listOf(
            IntentCandidate(ACTION_DISPLAY_SETTINGS, null, "Display settings"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.DeveloperOptions -> listOf(
            IntentCandidate(ACTION_APPLICATION_DEVELOPMENT_SETTINGS, null, "Developer options"),
            IntentCandidate(ACTION_DEVICE_INFO_SETTINGS, null, "About phone"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.StorageManager -> listOf(
            IntentCandidate(ACTION_MANAGE_STORAGE, null, "Storage manager"),
            IntentCandidate(ACTION_INTERNAL_STORAGE_SETTINGS, null, "Internal storage"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.UsageAccess -> listOf(
            IntentCandidate(ACTION_USAGE_ACCESS_SETTINGS, null, "Usage access"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.WirelessSettings -> listOf(
            IntentCandidate(ACTION_WIRELESS_SETTINGS, null, "Network & internet"),
            IntentCandidate(ACTION_WIFI_SETTINGS, null, "Wi-Fi settings"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.LocationSettings -> listOf(
            IntentCandidate(ACTION_LOCATION_SOURCE_SETTINGS, null, "Location settings"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
    }

    /**
     * Picks the first candidate that [canResolve] confirms is handled on this device.
     * Returns null only if not even the base Settings intent can be resolved.
     */
    fun pickFirstResolvable(
        target: TuneTarget,
        canResolve: (IntentCandidate) -> Boolean,
    ): ResolvedTarget? {
        val list = candidates(target)
        list.forEachIndexed { index, candidate ->
            if (canResolve(candidate)) {
                return ResolvedTarget(candidate, usedFallback = index > 0)
            }
        }
        return null
    }
}
