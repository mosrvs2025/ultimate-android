package app.ultimate.pluck.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The user's pattern for saved file names, e.g. "{name}_{version}". Unknown braces are kept as typed. */
object FileNames {
    const val DEFAULT = "{name}_{version}"

    /** Placeholder and what it becomes, for the picker. */
    val TOKENS = listOf(
        "{name}" to "App name",
        "{package}" to "Package",
        "{version}" to "Version",
        "{code}" to "Version code",
        "{date}" to "Today's date",
    )

    val PRESETS = listOf(DEFAULT, "{name}", "{package}_{code}", "{name}-v{version}-{date}")

    /** Fills in [template] for [app]. Characters that file systems or share targets choke on become "_". Never blank. */
    fun render(template: String, app: AppItem, now: Date = Date(), timeZone: TimeZone = TimeZone.getDefault()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }
        val filled = template
            .replace("{name}", app.label)
            .replace("{package}", app.packageName)
            .replace("{version}", app.versionName)
            .replace("{code}", app.versionCode.toString())
            .replace("{date}", fmt.format(now))
        val cleaned = filled.trim().map { if (it.isLetterOrDigit() || it in "._-+() " ) it else '_' }.joinToString("")
            .replace(Regex("_{2,}"), "_").trim('_', '.', ' ')
        return cleaned.ifBlank { app.packageName }.take(120)
    }
}
