package app.ultimate.declutter

import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.widget.Toast
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.checkup.engine.Collector
import app.ultimate.core.openApp
import app.ultimate.launcher.SettingsPage
import app.ultimate.pluck.engine.AppRepository
import app.ultimate.pluck.engine.SdkKind
import app.ultimate.pluck.engine.TrackerScanner
import app.ultimate.pluck.model.Replacements
import app.ultimate.storage.UnusedApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Snapshot loaded off the main thread from Android package, usage, storage and Pluck stores. */
internal data class DeclutterLoadedData(
    val inputs: List<DeclutterAppInput>,
    val availableTools: Map<String, String>,
    val defaultHomePackage: String?,
    val usageAccess: Boolean,
    val usageKnown: Boolean,
    val nowMs: Long,
)

/**
 * Android framework bridge for Declutter.
 * Reads installed apps via Pluck's [app.ultimate.pluck.engine.AppRepository], usage and sizes via Android's
 * UsageStatsManager/StorageStatsManager (only when Usage access is granted), and checks uninstall outcomes
 * using [PackageManager.getPackageInfo].
 */
internal object DeclutterLoader {
    fun hasUsageAccess(context: Context): Boolean =
        runCatching { Collector(context).hasUsageAccess() }.getOrDefault(false)

    /** The tool IDs built into this app, including Edge gestures when enabled by the edition. */
    fun ownToolIds(app: UltimateApp): Set<String> =
        app.tools.map { it.id }.toSet() + if (BuildConfig.HAS_EDGE_GESTURES) setOf("edge-gestures") else emptySet()

    suspend fun load(context: Context, app: UltimateApp): DeclutterLoadedData = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val pm = context.packageManager
        val allItems = runCatching { app.pluckRepository.loadAll() }.getOrDefault(emptyList())
        val installedPkgs = allItems.map { it.packageName }.toSet()
        val availableTools = Replacements.availability(ownToolIds(app), installedPkgs)
        val customMarks = app.pluckReplacements.marks.value.custom

        val launchable = AppRepository.launchablePackages(pm)
        val defaultHome = AppRepository.defaultHomePackage(pm)

        val usageAccess = hasUsageAccess(context)
        val usageStats = if (usageAccess) {
            runCatching {
                context.getSystemService(UsageStatsManager::class.java)
                    .queryAndAggregateUsageStats(now - UnusedApps.WINDOW_DAYS * UnusedApps.DAY, now)
            }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        val usageKnown = usageAccess && usageStats.isNotEmpty()
        val ssm = if (usageAccess) runCatching { context.getSystemService(StorageStatsManager::class.java) }.getOrNull() else null
        val userHandle = Process.myUserHandle()

        val scanRecords = app.pluckScans.results.value
        val sdkKinds = TrackerScanner.catalog.associate { it.name to it.kind }

        val inputs = allItems.mapNotNull { item ->
            if (item.isSystem) return@mapNotNull null
            if (item.packageName == context.packageName || item.packageName in Replacements.ours) return@mapNotNull null
            val relevant = item.packageName in launchable ||
                Replacements.forPackage(item.packageName) != null ||
                item.packageName in customMarks
            if (!relevant) return@mapNotNull null

            val stats = if (ssm != null) {
                runCatching { ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, item.packageName, userHandle) }.getOrNull()
            } else {
                null
            }
            val scan = scanRecords[item.packageName]?.takeIf {
                it.versionCode == item.versionCode && it.updateTime == item.updateTime
            }
            val trackerCount = scan?.sdks?.size
            val adSdkCount = scan?.sdks?.count { sdkKinds[it] == SdkKind.Ads }

            DeclutterAppInput(
                packageName = item.packageName,
                label = item.label,
                versionName = item.versionName,
                isSystem = item.isSystem,
                apkBytes = item.apkBytes,
                storageAppBytes = stats?.appBytes,
                storageDataBytes = stats?.dataBytes,
                storageCacheBytes = stats?.cacheBytes,
                lastUsedAt = if (usageKnown) usageStats[item.packageName]?.lastTimeUsed ?: 0L else 0L,
                installedAt = item.installTime,
                trackerCount = trackerCount,
                adSdkCount = adSdkCount,
                appItem = item,
                isLaunchable = item.packageName in launchable,
            )
        }
        DeclutterLoadedData(
            inputs = inputs,
            availableTools = availableTools,
            defaultHomePackage = defaultHome,
            usageAccess = usageAccess,
            usageKnown = usageKnown,
            nowMs = now,
        )
    }

    /**
     * Authoritative check for whether [pkg] is still installed.
     * Returns `false` ONLY when Android throws [PackageManager.NameNotFoundException]; any unexpected exception
     * propagates so [UninstallVerifier] records [RemovalStatus.Failed] instead of falsely claiming removal.
     */
    @Suppress("DEPRECATION")
    fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
            pm.getPackageInfo(pkg, 0)
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Opens Play Store (`market://details?id=...`), falling back to the web Play URL if no store handles `market://`. */
    fun openReinstall(context: Context, pkg: String) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse(ReinstallLinks.marketUri(pkg))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(market) }.isSuccess) return
        val web = Intent(Intent.ACTION_VIEW, Uri.parse(ReinstallLinks.webUrl(pkg))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(web) }.isSuccess) return
        Toast.makeText(context, "No app store or browser available", Toast.LENGTH_SHORT).show()
    }

    /** Opens the Ultimate tool for a replacement ("Try it first"). Handles Edge gestures via SettingsPage.EdgeGestures. */
    fun openUltimateTool(app: UltimateApp, context: Context, toolId: String) {
        if (toolId == "edge-gestures" && BuildConfig.HAS_EDGE_GESTURES) {
            app.shell.showSettings(SettingsPage.EdgeGestures)
            return
        }
        app.tools.firstOrNull { it.id == toolId }?.let { tool ->
            app.shell.open(tool)
            return
        }
        val edition = Replacements.homePackages(toolId).firstOrNull { pkg ->
            runCatching { isPackageInstalled(context.packageManager, pkg) }.getOrDefault(false)
        }
        if (edition != null) {
            openApp(context, edition)
        } else {
            Toast.makeText(context, "${Replacements.toolName(toolId)} is not available in this edition", Toast.LENGTH_SHORT).show()
        }
    }
}
