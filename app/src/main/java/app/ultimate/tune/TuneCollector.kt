package app.ultimate.tune

import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.location.LocationManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import android.view.Display
import app.ultimate.checkup.engine.Collector
import app.ultimate.core.Senses
import java.io.File

/** Result of opening a system settings screen via [TuneCollector.openTarget]. */
data class TargetLaunchResult(
    val opened: Boolean,
    val label: String,
    val usedFallback: Boolean,
    val message: String,
)

/**
 * Android reader & safe action bridge for Tune.
 *
 * Strictly unrooted, read-only on system settings (never writes Settings.Global or Settings.System),
 * never requests REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, and leaves unreadable metrics null rather than guessing.
 */
class TuneCollector(private val context: Context) {
    private val pm = context.packageManager
    private val checkupCollector = Collector(context)

    fun hasUsageAccess(): Boolean = checkupCollector.hasUsageAccess()

    fun collect(
        samples: List<BatterySample>,
        sessions: List<Senses.Session>,
        ownPackages: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
        identitiesBudget: IdentitiesBudgetSnapshot? = null,
        chargeSessions: List<ChargeSession> = emptyList(),
        fixNowMemory: FixNowMemory = FixNowMemory(),
    ): TuneInput {
        val usageAccess = hasUsageAccess()
        val selfBucket = readSelfStandbyBucket()
        val display = readDisplay()
        val thermal = readThermalAndCharging()
        val storage = readStorage(usageAccess)
        val appUsage = if (usageAccess) readAppUsage(nowMs) else emptyList()
        val screenEvents = if (usageAccess) readScreenEvents(nowMs) else emptyList()
        val radios = readRadiosAndFootprint(sessions, identitiesBudget)
        return TuneInput(
            measuredAtMs = nowMs,
            usageAccess = usageAccess,
            selfStandbyBucket = selfBucket,
            appUsage = appUsage,
            display = display,
            thermal = thermal,
            storage = storage,
            radios = radios,
            batterySamples = samples,
            ownPackages = ownPackages,
            chargeSessions = chargeSessions,
            screenEvents = screenEvents,
            fixNowMemory = fixNowMemory,
        )
    }

    /** Current rich battery sample, or null if Android did not report level. */
    fun currentBatterySample(nowMs: Long = System.currentTimeMillis()): BatterySample? =
        BatterySampler.readSample(context, SampleSource.TuneRefresh, nowMs = nowMs)

    /** Actually deletes files inside Ultimate's own cache directories (`cacheDir` and `externalCacheDir`). */
    fun clearUltimateCache(): Long {
        val before = measureUltimateCacheBytes()
        listOfNotNull(context.cacheDir, runCatching { context.externalCacheDir }.getOrNull()).forEach { dir ->
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { child -> runCatching { child.deleteRecursively() } }
            }
        }
        val after = measureUltimateCacheBytes()
        return (before - after).coerceAtLeast(0L)
    }

    fun measureUltimateCacheBytes(): Long {
        return listOfNotNull(context.cacheDir, runCatching { context.externalCacheDir }.getOrNull())
            .distinctBy { it.absolutePath }
            .sumOf { dirSize(it) }
    }

    /** Opens the first resolvable and launchable system settings screen for [target], falling back safely across OEMs. */
    fun openTarget(target: TuneTarget): TargetLaunchResult {
        val candidates = TuneIntents.candidates(target)
        val tried = mutableSetOf<Int>()
        while (true) {
            val resolved = TuneIntents.pickFirstResolvable(target) { candidate ->
                val idx = candidates.indexOf(candidate)
                idx !in tried && canResolve(toIntent(candidate))
            } ?: break
            val idx = candidates.indexOf(resolved.candidate)
            tried += idx
            val launched = runCatching {
                context.startActivity(toIntent(resolved.candidate))
            }.isSuccess
            if (launched) {
                val hint = resolved.candidate.instructions?.let { " $it" }.orEmpty()
                return TargetLaunchResult(
                    opened = true,
                    label = resolved.candidate.label,
                    usedFallback = resolved.usedFallback,
                    message = if (resolved.usedFallback) {
                        "Opened ${resolved.candidate.label} (fallback for this phone).$hint"
                    } else {
                        "Opened ${resolved.candidate.label}.$hint"
                    },
                )
            }
        }

        val fallback = runCatching {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        val hint = candidates.lastOrNull()?.instructions?.let { " $it" }.orEmpty()
        return TargetLaunchResult(
            opened = fallback,
            label = "Settings",
            usedFallback = true,
            message = if (fallback) {
                "Opened Settings.$hint"
            } else {
                "This phone does not expose that settings page directly — open Settings manually.$hint"
            },
        )
    }

    private fun toIntent(candidate: IntentCandidate): Intent =
        Intent(candidate.action).apply {
            candidate.dataUri?.let { data = Uri.parse(it) }
            candidate.extras.forEach { (k, v) -> putExtra(k, v) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    @Suppress("DEPRECATION")
    private fun canResolve(intent: Intent): Boolean = runCatching {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        info != null && info.activityInfo?.exported != false
    }.getOrDefault(false)

    /**
     * Reads Ultimate's own standby bucket via UsageStatsManager.getAppStandbyBucket().
     * Android restricts reading other apps' buckets to system apps; Tune stays honest about this limit.
     */
    private fun readSelfStandbyBucket(): StandbyBucket? = runCatching {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        mapStandbyBucket(usm.appStandbyBucket)
    }.getOrNull()

    private fun mapStandbyBucket(raw: Int): StandbyBucket = when (raw) {
        5 -> StandbyBucket.Exempted
        UsageStatsManager.STANDBY_BUCKET_ACTIVE -> StandbyBucket.Active
        UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> StandbyBucket.WorkingSet
        UsageStatsManager.STANDBY_BUCKET_FREQUENT -> StandbyBucket.Frequent
        UsageStatsManager.STANDBY_BUCKET_RARE -> StandbyBucket.Rare
        45 -> StandbyBucket.Restricted // STANDBY_BUCKET_RESTRICTED (API 30+)
        else -> StandbyBucket.Unknown
    }

    private fun readAppUsage(nowMs: Long): List<AppUsageSample> {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val fromMs = nowMs - DAY_MS
        val aggregated = runCatching { usm.queryAndAggregateUsageStats(fromMs, nowMs) }.getOrDefault(emptyMap())

        val opens = HashMap<String, Int>()
        val wakeups = HashMap<String, Int>()
        val fgsStart = HashMap<String, Long>()
        val fgsFromEvents = HashMap<String, Long>()
        val observedBuckets = HashMap<String, StandbyBucket>()

        runCatching {
            val events = usm.queryEvents(fromMs, nowMs)
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                val pkg = e.packageName ?: continue
                when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> {
                        opens[pkg] = (opens[pkg] ?: 0) + 1
                    }
                    UsageEvents.Event.FOREGROUND_SERVICE_START -> {
                        wakeups[pkg] = (wakeups[pkg] ?: 0) + 1
                        if (pkg !in fgsStart) fgsStart[pkg] = e.timeStamp
                    }
                    UsageEvents.Event.FOREGROUND_SERVICE_STOP -> {
                        val started = fgsStart.remove(pkg)
                        if (started != null && e.timeStamp > started) {
                            fgsFromEvents[pkg] = (fgsFromEvents[pkg] ?: 0L) + (e.timeStamp - started)
                        }
                    }
                    UsageEvents.Event.STANDBY_BUCKET_CHANGED -> {
                        val b = mapStandbyBucket(e.appStandbyBucket)
                        if (b != StandbyBucket.Unknown) observedBuckets[pkg] = b
                    }
                }
            }
            // Any foreground service still open at nowMs gets credited up to nowMs.
            fgsStart.forEach { (pkg, started) ->
                if (nowMs > started) {
                    fgsFromEvents[pkg] = (fgsFromEvents[pkg] ?: 0L) + (nowMs - started)
                }
            }
        }

        val installed = installedPackages().associateBy { it.packageName }
        val pkgs = (aggregated.keys + opens.keys + wakeups.keys + fgsFromEvents.keys).distinct()
        return pkgs.mapNotNull { pkg ->
            val pkgInfo = installed[pkg]
            val appInfo = pkgInfo?.applicationInfo
            val stat = aggregated[pkg]
            val fgMs = stat?.totalTimeInForeground ?: 0L
            val fgsAggMs = stat?.totalTimeForegroundServiceUsed ?: 0L
            val bgMs = maxOf(fgsAggMs, fgsFromEvents[pkg] ?: 0L)
            val visMs = stat?.totalTimeVisible ?: 0L
            val openCount = opens[pkg] ?: 0
            val wakeupCount = wakeups[pkg] ?: 0
            if (fgMs == 0L && bgMs == 0L && openCount == 0 && wakeupCount == 0) return@mapNotNull null

            val system = appInfo != null &&
                (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
            val label = appInfo?.let { runCatching { it.loadLabel(pm).toString() }.getOrNull() } ?: pkg
            val hasBgLoc = hasPermissionGranted(pkgInfo, "android.permission.ACCESS_BACKGROUND_LOCATION")

            AppUsageSample(
                packageName = pkg,
                label = label,
                system = system,
                foregroundMs24h = fgMs,
                backgroundServiceMs24h = bgMs,
                visibleMs24h = visMs,
                openCount24h = openCount,
                serviceWakeups24h = wakeupCount,
                lastUsedAt = stat?.lastTimeUsed ?: 0L,
                hasBackgroundLocation = hasBgLoc,
                observedStandbyBucket = observedBuckets[pkg],
            )
        }
    }

    /**
     * Reads `SCREEN_INTERACTIVE` / `SCREEN_NON_INTERACTIVE` events (API 28+) over the last 48 h
     * using the existing optional Usage Access permission (no new permissions).
     */
    private fun readScreenEvents(nowMs: Long): List<ScreenStateEvent> {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val fromMs = nowMs - TWO_DAYS_MS
        val out = mutableListOf<ScreenStateEvent>()
        runCatching {
            val events = usm.queryEvents(fromMs, nowMs)
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.SCREEN_INTERACTIVE -> out += ScreenStateEvent(e.timeStamp, interactive = true)
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE -> out += ScreenStateEvent(e.timeStamp, interactive = false)
                }
            }
        }
        return out
    }

    private fun readDisplay(): DisplayFacts {
        val dm = context.getSystemService(DisplayManager::class.java)
        val display = runCatching { dm?.getDisplay(Display.DEFAULT_DISPLAY) }.getOrNull()
        val refresh = runCatching { display?.mode?.refreshRate ?: display?.refreshRate }.getOrNull()
            ?.takeIf { it > 0f && !it.isNaN() }
        val supported = runCatching {
            display?.supportedModes.orEmpty()
                .map { it.refreshRate }
                .filter { it > 0f && !it.isNaN() }
                .distinctBy { it.toInt() }
                .sorted()
        }.getOrDefault(emptyList())

        val cr = context.contentResolver
        val timeout = runCatching { Settings.System.getLong(cr, Settings.System.SCREEN_OFF_TIMEOUT) }.getOrNull()
            ?.takeIf { it > 0L }
        val brightness = runCatching { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS) }.getOrNull()
            ?.takeIf { it in 0..255 }
        val adaptive = runCatching {
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        }.getOrNull()
        val animScale = runCatching { Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE) }.getOrNull()
            ?.takeIf { !it.isNaN() }
        val transScale = runCatching { Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE) }.getOrNull()
            ?.takeIf { !it.isNaN() }
        val winScale = runCatching { Settings.Global.getFloat(cr, Settings.Global.WINDOW_ANIMATION_SCALE) }.getOrNull()
            ?.takeIf { !it.isNaN() }
        val devOpts = runCatching { Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 }.getOrNull()

        return DisplayFacts(
            refreshRateHz = refresh,
            supportedRefreshRatesHz = supported,
            screenTimeoutMs = timeout,
            brightnessRaw = brightness,
            adaptiveBrightness = adaptive,
            animatorScale = animScale,
            transitionScale = transScale,
            windowScale = winScale,
            developerOptionsEnabled = devOpts,
        )
    }

    private fun readThermalAndCharging(): ThermalChargingFacts {
        val power = context.getSystemService(PowerManager::class.java)
        val thermalStatus = runCatching {
            when (power?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> ThermalLevel.None
                PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.Light
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.Moderate
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.Severe
                PowerManager.THERMAL_STATUS_CRITICAL -> ThermalLevel.Critical
                PowerManager.THERMAL_STATUS_EMERGENCY -> ThermalLevel.Emergency
                PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.Shutdown
                else -> null
            }
        }.getOrNull()
        val headroom = if (Build.VERSION.SDK_INT >= 30) {
            runCatching { power?.getThermalHeadroom(10) }
                .getOrNull()
                ?.takeIf { !it.isNaN() && it >= 0f }
        } else {
            null
        }
        val powerSave = runCatching { power?.isPowerSaveMode }.getOrNull()

        val battery = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val percent = battery?.let { b ->
            val l = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val s = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (l >= 0) (l * 100 / s).coerceIn(0, 100) else null
        }
        val tempC = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE && it > -500 && it < 1500 }
            ?.let { it / 10f }
        val voltageMv = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)?.takeIf { it > 0 }
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status?.takeIf { it != -1 }?.let {
            it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL
        }
        val plugged = battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)?.takeIf { it >= 0 }?.let { code ->
            when {
                code == 0 -> PluggedType.Unplugged
                (code and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> PluggedType.Wireless
                (code and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> PluggedType.Ac
                (code and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> PluggedType.Usb
                Build.VERSION.SDK_INT >= 33 && (code and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> PluggedType.Dock
                else -> PluggedType.Unplugged
            }
        }
        val health = battery?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)?.let(::healthName)
        val cycles = battery?.getIntExtra("android.os.extra.CYCLE_COUNT", -1)?.takeIf { it >= 0 }

        val bm = context.getSystemService(BatteryManager::class.java)
        val currentNowUa = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                ?.takeIf { it != Int.MIN_VALUE && it != 0 }
        }.getOrNull()
        val chargeCounterUah = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
                ?.takeIf { it != Int.MIN_VALUE && it > 0 }
                ?.toLong()
        }.getOrNull()

        return ThermalChargingFacts(
            thermalStatus = thermalStatus,
            thermalHeadroom = headroom,
            batteryPercent = percent,
            batteryTempC = tempC,
            batteryVoltageMv = voltageMv,
            currentNowUa = currentNowUa,
            charging = charging,
            plugged = plugged,
            batteryHealth = health,
            batteryCycles = cycles,
            powerSaveMode = powerSave,
            chargeCounterUah = chargeCounterUah,
        )
    }

    private fun readStorage(usageAccess: Boolean): StorageFacts {
        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val total = stat?.totalBytes ?: 0L
        val free = stat?.availableBytes ?: 0L
        val ownCache = measureUltimateCacheBytes()
        val appCaches = if (usageAccess) readAppCaches() else null
        return StorageFacts(
            totalBytes = total,
            freeBytes = free,
            ultimateCacheBytes = ownCache,
            appCaches = appCaches,
        )
    }

    private fun readAppCaches(): List<AppCacheEntry> {
        val ssm = context.getSystemService(StorageStatsManager::class.java) ?: return emptyList()
        val user = Process.myUserHandle()
        return installedPackages().mapNotNull { pkgInfo ->
            val info = pkgInfo.applicationInfo ?: return@mapNotNull null
            val isSystem = (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
            if (isSystem) return@mapNotNull null
            runCatching {
                val stats = ssm.queryStatsForPackage(info.storageUuid ?: StorageManager.UUID_DEFAULT, pkgInfo.packageName, user)
                val cache = stats.cacheBytes.coerceAtLeast(0L)
                val data = (stats.dataBytes - cache).coerceAtLeast(0L)
                val app = stats.appBytes.coerceAtLeast(0L)
                val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkgInfo.packageName)
                AppCacheEntry(pkgInfo.packageName, label, cache, data, app)
            }.getOrNull()
        }.sortedByDescending { it.cacheBytes }.take(20)
    }

    private fun readRadiosAndFootprint(
        sessions: List<Senses.Session>,
        identitiesBudget: IdentitiesBudgetSnapshot?,
    ): RadioAndFootprint {
        val cr = context.contentResolver
        // Read-only Settings.Global keys require no extra permissions (so offline Ultimate stays free of ACCESS_WIFI_STATE / ACCESS_NETWORK_STATE).
        val wifiOn = runCatching { Settings.Global.getInt(cr, Settings.Global.WIFI_ON) }.getOrNull()?.let { it != 0 }
        val btOn = runCatching { Settings.Global.getInt(cr, Settings.Global.BLUETOOTH_ON) }.getOrNull()?.let { it != 0 }
        val airplaneOn = runCatching { Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON) }.getOrNull()?.let { it != 0 }
        val locationOn = runCatching { context.getSystemService(LocationManager::class.java)?.isLocationEnabled }.getOrNull()
        return RadioAndFootprint(
            wifiOn = wifiOn,
            bluetoothOn = btOn,
            locationOn = locationOn,
            airplaneModeOn = airplaneOn,
            activeUltimateSessions = sessions.map {
                ActiveSessionInfo(it.id, it.module, it.label, it.sensitive, it.startedAt)
            },
            identitiesBudget = identitiesBudget,
        )
    }

    @Suppress("DEPRECATION")
    private fun installedPackages(): List<PackageInfo> = runCatching {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }
    }.getOrDefault(emptyList())

    private fun hasPermissionGranted(pkgInfo: PackageInfo?, permission: String): Boolean {
        if (pkgInfo == null) return false
        val names = pkgInfo.requestedPermissions ?: return false
        val flags = pkgInfo.requestedPermissionsFlags ?: return false
        names.forEachIndexed { idx, name ->
            if (name == permission && idx < flags.size && (flags[idx] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                return true
            }
        }
        return false
    }

    private fun healthName(code: Int): String? = when (code) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
        BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
        BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
        else -> null
    }

    private fun dirSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return runCatching { file.length() }.getOrDefault(0L)
        return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
    }

    private companion object {
        const val DAY_MS = 24L * 60L * 60L * 1000L
        const val TWO_DAYS_MS = 48L * 60L * 60L * 1000L
    }
}
