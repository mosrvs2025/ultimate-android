package app.ultimate.tune

/**
 * Pure Kotlin system-settings deep-link targets and graceful Samsung/AOSP fallback chains.
 *
 * Tune never uses ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS or REQUEST_IGNORE_BATTERY_OPTIMIZATIONS;
 * every target opens a user-facing Android Settings screen that the user reviews and confirms.
 */
sealed interface TuneTarget {
    /** Per-app battery restriction navigation: OEM/APP_BATTERY_SETTINGS -> App info -> Battery lists -> Settings. */
    data class AppBattery(val packageName: String) : TuneTarget
    /** Per-app App info page (e.g. Storage & cache inspection). */
    data class AppDetails(val packageName: String) : TuneTarget
    data object BatteryOptimizationList : TuneTarget
    data object BatteryUsage : TuneTarget
    data object BatterySaver : TuneTarget
    data object AdaptiveBattery : TuneTarget
    /** OEM-safe navigation to Battery Protection / charge-limit settings (never reads or writes OEM keys). */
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
    val extras: Map<String, String> = emptyMap(),
    val instructions: String? = null,
)

/** Result of resolving a [TuneTarget] against what the phone actually supports. */
data class ResolvedTarget(
    val candidate: IntentCandidate,
    val usedFallback: Boolean,
)

object TuneIntents {
    const val ACTION_APP_BATTERY_SETTINGS = "android.settings.APP_BATTERY_SETTINGS"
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
    const val EXTRA_APP_PACKAGE = "android.provider.extra.APP_PACKAGE"

    /** Ordered candidate chain from most specific to universal Settings fallback. */
    fun candidates(target: TuneTarget): List<IntentCandidate> = when (target) {
        is TuneTarget.AppBattery -> listOf(
            IntentCandidate(
                action = ACTION_APP_BATTERY_SETTINGS,
                dataUri = "package:${target.packageName}",
                label = "App battery settings",
                extras = mapOf(EXTRA_APP_PACKAGE to target.packageName),
                instructions = "Choose Optimized or Restricted if you do not need background activity.",
            ),
            IntentCandidate(
                action = ACTION_APPLICATION_DETAILS_SETTINGS,
                dataUri = "package:${target.packageName}",
                label = "App info (tap Battery)",
                instructions = "Tap Battery in App info to review or restrict background activity.",
            ),
            IntentCandidate(
                action = ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                dataUri = null,
                label = "Battery optimisation list",
                instructions = "Select the app in the list to review background battery settings.",
            ),
            IntentCandidate(
                action = ACTION_POWER_USAGE_SUMMARY,
                dataUri = null,
                label = "Battery usage",
                instructions = "Open the app from Battery usage to restrict background activity.",
            ),
            IntentCandidate(
                action = ACTION_SETTINGS,
                dataUri = null,
                label = "Settings",
                instructions = "Open Apps → select the app → Battery to restrict background activity.",
            ),
        )
        is TuneTarget.AppDetails -> listOf(
            IntentCandidate(ACTION_APPLICATION_DETAILS_SETTINGS, "package:${target.packageName}", "App info"),
            IntentCandidate(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, null, "Battery optimisation list"),
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
        )
        TuneTarget.BatteryOptimizationList -> listOf(
            IntentCandidate(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, null, "Battery optimisation"),
            IntentCandidate(ACTION_SAMSUNG_BATTERY, null, "Device Care battery"),
            IntentCandidate(ACTION_POWER_USAGE_SUMMARY, null, "Battery usage"),
            IntentCandidate(ACTION_SETTINGS, null, "Settings"),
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
        TuneTarget.BatteryProtection -> listOf(
            IntentCandidate(
                action = ACTION_SAMSUNG_BATTERY,
                dataUri = null,
                label = "Device Care battery",
                instructions = "Open Battery protection to review the 80–85% charge limit.",
            ),
            IntentCandidate(
                action = ACTION_POWER_USAGE_SUMMARY,
                dataUri = null,
                label = "Battery settings",
                instructions = "Look for Battery protection or Charging optimisation to review charge limits.",
            ),
            IntentCandidate(
                action = ACTION_BATTERY_SAVER_SETTINGS,
                dataUri = null,
                label = "Battery saver & settings",
                instructions = "Open Battery settings to review charge-limit options.",
            ),
            IntentCandidate(
                action = ACTION_SETTINGS,
                dataUri = null,
                label = "Settings",
                instructions = "Open Battery → Battery protection (or Charging optimisation) to review charge limits.",
            ),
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
