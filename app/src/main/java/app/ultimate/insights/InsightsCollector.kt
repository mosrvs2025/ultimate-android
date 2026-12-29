package app.ultimate.insights

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import app.ultimate.BuildConfig
import app.ultimate.UltimateApp
import app.ultimate.checkup.engine.Collector
import app.ultimate.pluck.model.Replacements
import app.ultimate.pluck.engine.AppRepository
import app.ultimate.screentime.ScreenTime
import app.ultimate.speech.Transcriber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.ultimate.battery.BatteryRepository
import app.ultimate.battery.BatteryDrain
import app.ultimate.battery.ScreenDrain
import app.ultimate.tune.TuneCollector
import app.ultimate.alfie.LocalChat

/** Gathers everything the report needs. Only launchable apps are listed, so background system parts stay out. */
object InsightsCollector {
    private const val DAY = 86_400_000L

    suspend fun collect(app: UltimateApp, includeApps: Boolean, notes: String, words: Boolean = false, checks: List<AlfieCheck> = emptyList()): InsightsInput = withContext(Dispatchers.IO) {
        val stats = app.insights
        val tools = app.tools.map { t ->
            val lib = t.library.value
            val (ok, failed, ms) = stats.jobs(t.id)
            ToolUse(t.id, t.title, stats.opens(t.id), stats.minutes(t.id), stats.lastAt(t.id), lib.size, lib.sumOf { it.bytes }, stats.quick(t.id), ok, failed, ms)
        }
        val usage = Collector(app).hasUsageAccess()
        InsightsInput(
            version = BuildConfig.VERSION_NAME, edition = BuildConfig.FLAVOR,
            device = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}", android = "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            generatedAt = System.currentTimeMillis(), trackingSince = stats.since, tools = tools,
            apps = if (includeApps) otherApps(app, usage) else null, usageAccess = usage,
            crashes = stats.crashes(), notes = notes,
            features = stats.events(), problems = stats.problems(), unmatched = stats.unmatchedSearches(), setup = setup(app, usage),
            alfie = if (!BuildConfig.HAS_ORB) null else AlfieReport(runCatching { LocalChat.engine?.setup(app) }.getOrNull().orEmpty(), AlfieLog.load(app), checks, words),
        )
    }

    /** What the phone and its settings allow, which explains many "it didn't work" reports. */
    private fun setup(app: UltimateApp, usage: Boolean): List<Pair<String, String>> = buildList {
        val nm = app.getSystemService(android.app.NotificationManager::class.java)
        add("Notifications" to if (nm.areNotificationsEnabled()) "allowed" else "off")
        add("Usage access" to if (usage) "allowed" else "off")
        add("On-device speech" to (Transcriber(app).unavailableReason() ?: "available"))
        val am = app.getSystemService(android.app.ActivityManager::class.java)
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        add("RAM" to String.format(java.util.Locale.US, "%.1f GB", mem.totalMem / 1e9))
        val c = app.resources.configuration
        add("Screen now" to "${c.screenWidthDp}×${c.screenHeightDp} dp" + if (c.smallestScreenWidthDp >= 600) " (unfolded)" else "")
        val encoders = runCatching {
            android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder && it.isHardwareAccelerated }
                .flatMap { it.supportedTypes.toList() }.filter { it.startsWith("video/") }.distinct().joinToString { it.removePrefix("video/") }
        }.getOrDefault("unknown")
        add("Hardware video encoders" to encoders.ifEmpty { "none found" })
        add("Weekly checkup" to if (app.automations.weeklyCheckup) "on" else "off")
        add("Screen-recording watch" to if (app.automations.screenRecordings) "on" else "off")
        add("Daily limits set" to "${ScreenTime(app).limits().size}")
        add("Custom recipes" to "${app.recipes.custom.value.size}")
        if (BuildConfig.HAS_ORB) runCatching { battery(app, usage) }.getOrNull()?.let(::addAll)
        add("Transcripts" to "${app.transcripts.all.value.size}")
    }

    /** How fast the battery goes here, and what of this app runs right now with nothing open. */
    private fun battery(app: UltimateApp, usage: Boolean): List<Pair<String, String>> = buildList {
        val now = System.currentTimeMillis(); val day = now - 24 * 3_600_000L; val l = BatteryRepository.get(app).since(day); val words = BatteryDrain::words
        add("Battery use, last 24 h" to words(BatteryDrain.overWindow(l, day, now)))
        if (usage) TuneCollector(app).readScreenEvents(day, now)?.let { add("Battery use with the screen off" to words(ScreenDrain.summarise(it, l, emptyList(), day, now).combined)) }
        WatchDrain.words(app, now)?.let { add("Watch battery" to it) }
        @Suppress("DEPRECATION") val on = app.getSystemService(android.app.ActivityManager::class.java).getRunningServices(100).filter { it.service.packageName == app.packageName }.map { it.service.className.substringAfterLast('.') }.distinct().sorted()
        add("Running in the background now" to on.joinToString().ifEmpty { "nothing" })
    }

    private fun otherApps(context: Context, usage: Boolean): List<OtherApp> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val found = pm.queryIntentActivities(launcher, 0).mapNotNull { it.activityInfo?.applicationInfo }.distinctBy { it.packageName }
        val time = if (usage) runCatching {
            val usm = context.getSystemService(UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            val week = usm.queryAndAggregateUsageStats(now - 7 * DAY, now)
            val longer = usm.queryAndAggregateUsageStats(now - 60 * DAY, now)
            (week.keys + longer.keys).associateWith { (week[it]?.totalTimeInForeground ?: 0L) to (longer[it]?.lastTimeUsed ?: 0L) }
        }.getOrDefault(emptyMap()) else emptyMap()
        val defaultHome = AppRepository.defaultHomePackage(pm)
        return found.filter { it.packageName !in Replacements.ours }.map { info ->
            val t = time[info.packageName]
            val label = pm.getApplicationLabel(info).toString()
            OtherApp(
                label = label, packageName = info.packageName, category = category(info),
                minutes7d = if (usage) (t?.first ?: 0L) / 60_000 else null, lastUsedAt = if (usage) t?.second ?: 0L else null,
                coveredBy = if (info.packageName == defaultHome || Replacements.isNotesApp(label, info.packageName)) null else Replacements.forPackage(info.packageName)?.let { r -> app(context).tools.firstOrNull { it.id == r.toolId }?.title },
            )
        }
    }

    private fun app(c: Context) = c.applicationContext as UltimateApp

    private fun category(info: ApplicationInfo): String = when (info.category) {
        ApplicationInfo.CATEGORY_GAME -> "Game"
        ApplicationInfo.CATEGORY_AUDIO -> "Audio"
        ApplicationInfo.CATEGORY_VIDEO -> "Video"
        ApplicationInfo.CATEGORY_IMAGE -> "Photos"
        ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        ApplicationInfo.CATEGORY_NEWS -> "News"
        ApplicationInfo.CATEGORY_MAPS -> "Maps"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
        ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Accessibility"
        else -> if (info.flags and ApplicationInfo.FLAG_SYSTEM != 0) "System" else "Other"
    }
}
