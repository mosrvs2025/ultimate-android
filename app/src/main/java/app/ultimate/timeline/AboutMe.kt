package app.ultimate.timeline

import java.util.TimeZone

/**
 * "About me", written from the phone's own records, for giving an AI (or yourself) the context of how you live: your
 * daily rhythm, the apps you use, who reaches you, what you watch, how you focus. Made on the phone and only shared if
 * you share it. Pure, so what goes in it is tested.
 */
object AboutMe {
    private fun hm(ms: Long) = if (ms >= 3_600_000) "${ms / 3_600_000}h ${ms / 60_000 % 60}m" else "${ms / 60_000} min"

    /**
     * [rhythm] are plain sentences about the day (from Footprint's usage reading), [topApps] the apps opened most, and
     * [all] every moment from the last [days] days.
     * [deep] are the findings that took reading the records across each other; they come first.
     */
    fun build(all: List<Moment>, rhythm: List<String>, topApps: List<String>, now: Long, days: Int = 30, zone: TimeZone = TimeZone.getDefault(), deep: List<Deep> = emptyList()): String = buildString {
        appendLine("# About me, from my phone (last $days days)")
        appendLine()
        appendLine("_Written on my phone by the Ultimate app from its own records. I'm sharing it so you know my habits and context. Nothing here was guessed by an AI._")
        fun section(title: String, lines: List<String>) { if (lines.isEmpty()) return; appendLine(); appendLine("## $title"); lines.forEach { appendLine("- $it") } }

        Theme.entries.forEach { t -> section(t.title, deep.filter { it.theme == t }.map { it.finding.text }.let { l -> if (t == Theme.Links && l.isNotEmpty()) l + "These went together more than chance explains. That doesn't show that one causes the other." else l }) }
        section("Daily rhythm (last 7 days)", rhythm)
        section("Apps I open most (last 7 days)", if (topApps.isEmpty()) emptyList() else listOf(topApps.take(6).joinToString(", ")))

        val notes = all.filter { it.source == Source.Notification }
        if (notes.isNotEmpty()) {
            // Counted over the days the records cover, so a phone that started last week isn't averaged over a month.
            val covered = (TimelineMath.dayOf(now, zone) - TimelineMath.dayOf(notes.minOf { it.at }, zone) + 1).toInt().coerceIn(1, days)
            val perDay = notes.size / covered
            val top = notes.groupingBy { it.app }.eachCount().entries.sortedByDescending { it.value }.take(4).joinToString(", ") { "${it.key} (${it.value})" }
            section("Notifications", listOf("About $perDay a day.", "Most from: $top."))
        }

        val played = all.filter { it.source == Source.Watched }
        if (played.isNotEmpty()) {
            val total = played.sumOf { it.end - it.at }
            val who = played.filter { it.detail.isNotBlank() }.groupBy { it.detail }.mapValues { (_, v) -> v.sumOf { it.end - it.at } }.entries.sortedByDescending { it.value }.take(5).joinToString(", ") { it.key }
            val apps = played.groupBy { it.app }.mapValues { (_, v) -> v.sumOf { it.end - it.at } }.entries.sortedByDescending { it.value }.take(3).joinToString(", ") { it.key }
            section("What I watch and listen to", listOfNotNull(
                "About ${hm(total * 7 / days.coerceAtLeast(1))} a week, mostly on $apps.",
                who.takeIf { it.isNotBlank() }?.let { "Artists and channels I spend the most time with: $it." },
            ))
        }

        val focus = all.filter { it.source == Source.Focus }
        if (focus.isNotEmpty()) {
            val tasks = focus.sortedByDescending { it.at }.map { it.title }.distinct().take(5).joinToString("; ") { "\"$it\"" }
            section("Focus", listOf("${focus.size} focus sessions, ${hm(focus.sumOf { it.end - it.at })} in total.", "Recent things I worked on: $tasks."))
        }

        val patterns = TimelineMath.findings(all, now, zone)
        val photos = all.count(DeepFindings::camera); val shots = all.count { it.source == Source.Screenshot }
        // Said once: with enough of them, the patterns below give the number and when.
        if (photos + shots > 0 && patterns.none { it.source == Source.Photo || it.source == Source.Screenshot }) section("Photos", listOf("$photos photos and $shots screenshots."))
        val installs = all.filter { it.source == Source.Install }
        if (installs.isNotEmpty()) section("New apps", listOf(installs.sortedByDescending { it.at }.take(6).joinToString(", ") { it.title }))

        section("Patterns across all of it", patterns.filter { it.source != Source.Install || installs.isEmpty() }.map { it.text })
    }
}
