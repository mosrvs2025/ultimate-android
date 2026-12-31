package app.ultimate.ask

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import app.ultimate.lens.Lens
import app.ultimate.lens.Spot as Shown
import app.ultimate.lens.Spots
import app.ultimate.BuildConfig
import app.ultimate.MainActivity
import app.ultimate.UltimateApp
import app.ultimate.battery.BatterySampler
import app.ultimate.clips.ClipKind
import app.ultimate.core.copyText
import app.ultimate.core.formatBytes
import app.ultimate.drive.ParkingPin
import app.ultimate.drive.RoadEvent
import app.ultimate.drive.RoadEventKind
import app.ultimate.drive.RoadMath
import app.ultimate.drive.RoadStore
import app.ultimate.drive.Trip
import app.ultimate.drive.TripText
import app.ultimate.drive.WifiLog
import app.ultimate.footprint.FootprintReaders
import app.ultimate.footprint.MediaLog
import app.ultimate.health.HealthReader
import app.ultimate.left.LeftAndroid
import app.ultimate.left.LeftStore
import app.ultimate.room.Seen
import app.ultimate.room.WhereIs
import app.ultimate.left.LeftThings
import app.ultimate.inbox.BehindMath
import app.ultimate.left.LeftThingsActivity
import app.ultimate.left.Spot
import app.ultimate.left.Thing
import app.ultimate.left.ThingKind
import app.ultimate.home.YouTarget
import app.ultimate.recorder.RecorderMath
import app.ultimate.schedule.ScheduleReader
import app.ultimate.screentime.ScreenTime
import app.ultimate.screentime.UsageMath
import app.ultimate.storage.UnusedApps
import app.ultimate.storage.loadInstalledApps
import app.ultimate.timeline.ChargeLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale

/** One line of an answer. [pkg] shows that app's icon. */
class AskRow(val title: String, val sub: String = "", val pkg: String? = null, val run: () -> Unit)

/** A photo or video in an answer. */
class AskThumb(val uri: Uri, val video: Boolean, val label: String, val run: () -> Unit)

/** What's missing for an answer: a permission to ask for, or a settings page to open. Only ever asked for when you tap it. */
class AskNeed(val label: String, val permissions: List<String> = emptyList(), val open: Intent? = null)

/** An answer from the phone's own records. [title] is the answer itself; the rest is what it rests on. */
class AskAnswer(val title: String, val detail: String = "", val rows: List<AskRow> = emptyList(), val thumbs: List<AskThumb> = emptyList(), val need: AskNeed? = null, val more: AskRow? = null)

/**
 * Looks up the answer to a question in what the phone already keeps: usage, notifications, copied text, photos, files, battery, health,
 * calendar, recordings, contacts and drives. Reads only, on the phone; nothing is sent anywhere. Null when there is nothing to say.
 */
class AskReader(private val app: UltimateApp, private val hidden: Set<String> = emptySet(), private val now: () -> Long = System::currentTimeMillis) {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private fun has(tool: String) = app.tools.any { it.id == tool }
    private fun allowed(p: String) = app.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    suspend fun answer(q: AskQuery): AskAnswer? = withContext(Dispatchers.IO) {
        // An app you hid from the home screen isn't given away by a question.
        if (q.app?.id in hidden) return@withContext null
        try {
            withTimeoutOrNull(6_000) {
                when (q.kind) {
                    AskKind.Messages -> messages(q); AskKind.ScreenTime -> screenTime(q); AskKind.Copied -> copied(q); AskKind.Media -> media(q)
                    AskKind.Files -> files(q); AskKind.Storage -> storage(); AskKind.Battery -> battery(q); AskKind.Apps -> apps(q); AskKind.Played -> played(q)
                    AskKind.Health -> health(q); AskKind.Calendar -> calendar(q); AskKind.Recordings -> recordings(q); AskKind.Contact -> contact(q)
                    AskKind.Drives -> drives(q); AskKind.Things -> things(q); AskKind.Other -> null
                }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    }

    // ---- opening things

    private fun start(i: Intent) { runCatching { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Toast.makeText(app, "Nothing here can open that", Toast.LENGTH_SHORT).show() } }
    private fun tool(id: String, query: String? = null, source: String? = null, item: String? = null) = start(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(MainActivity.EXTRA_TOOL, id).putExtra(MainActivity.EXTRA_QUERY, query).putExtra(MainActivity.EXTRA_SOURCE, source).putExtra(MainActivity.EXTRA_ITEM, item))
    private fun map(lat: Double, lon: Double, label: String) { val at = String.format(Locale.US, "%.5f,%.5f", lat, lon); start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(label)})"))) }
    private fun view(u: Uri, mime: String) = start(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))

    // ---- words

    private fun ago(at: Long) = if (now() - at < 60_000) "just now" else DateUtils.getRelativeTimeSpanString(at, now(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    private fun clock(at: Long): String = android.text.format.DateFormat.getTimeFormat(app).format(Date(at))
    private fun day(at: Long): String {
        val d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate(); val t = Instant.ofEpochMilli(now()).atZone(zone).toLocalDate()
        return when (val n = t.toEpochDay() - d.toEpochDay()) { 0L -> "Today"; 1L -> "Yesterday"; -1L -> "Tomorrow"; in 2..6 -> d.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }
            else -> SimpleDateFormat(if (n in -300..300) "EEE, MMM d" else "MMM d, yyyy", Locale.getDefault()).format(Date(at)) }
    }
    private fun n(k: Int, one: String, many: String = one + "s") = "$k ${if (k == 1) one else many}"
    private fun label(pkg: String) = runCatching { app.packageManager.getApplicationLabel(app.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
    private fun q(vararg w: String, t: String): Boolean = AskText.words(t).any { it in w }
    private fun inTime(t: AskWhen?, at: Long) = t == null || at in t.from until t.to

    // ---- the answers

    private fun messages(q: AskQuery): AskAnswer? {
        if (!BuildConfig.HAS_INBOX) return null
        val removed = q("deleted", "unsent", "removed", t = q.text)
        val on = Settings.Secure.getString(app.contentResolver, "enabled_notification_listeners").orEmpty().contains(app.packageName)
        val need = if (on) null else AskNeed("Let it keep notifications", open = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        if (!removed && q.person == null && q.topic.all { it in COUNTING }) behind(q)?.let { return it }
        val word = q.person ?: q.topic.maxByOrNull { it.length }.orEmpty()
        val all = app.notificationLog.search(word, q.app?.id, removed, 300).filter { l -> l.pkg !in hidden && inTime(q.time, l.at) && (l.title.isNotBlank() || l.text.isNotBlank()) &&
            (q.person == null || AskText.plain(l.title + " " + l.conversation.orEmpty()).contains(AskText.plain(q.person))) &&
            q.topic.all { w -> AskText.plain("${l.title} ${l.text} ${l.app}").contains(w) } &&
            // "Messages" means people writing, not every app that made a noise.
            (q.app != null || q.person != null || q.topic.isNotEmpty() || !q("message", "messages", "text", "texted", "texts", "messaged", t = q.text) || l.conversation != null || isChat(l.pkg)) }
            .distinctBy { Triple(it.pkg, it.title, it.text) }
        val who = q.person?.replaceFirstChar { it.uppercase() } ?: q.app?.label
        val whenText = q.time?.let { " ${it.label}" }.orEmpty()
        if (all.isEmpty()) return AskAnswer("Nothing${who?.let { " from $it" }.orEmpty()}$whenText", if (on) "In the notifications kept on this phone" else "Notifications aren't being kept yet", need = need)
        val last = all.first()
        return AskAnswer(if (q.person != null) last.text.ifBlank { last.title } else n(all.size, if (removed) "deleted message" else "notification") + (who?.let { " from $it" }.orEmpty()) + whenText,
            if (q.person != null) "$who in ${last.app}, ${ago(last.at)}" + (if (all.size > 1) " · ${all.size - 1} more" else "") else "Newest first",
            all.drop(if (q.person != null) 1 else 0).take(5).map { l -> AskRow(l.title.ifBlank { l.app }, "${l.text.lineSequence().firstOrNull().orEmpty().take(120)} · ${ago(l.at)}", l.pkg) { tool("inbox", word.ifBlank { l.app }) } },
            need = need, more = AskRow("Open notification history") { tool("inbox", word.ifBlank { q.app?.label }) })
    }
    /** "Why so many from Discord?": who and what the number is made of. Without an app, which apps send the most. Null when there are too few to sum up. */
    private fun behind(q: AskQuery): AskAnswer? {
        val from = q.time?.from ?: (now() - 30 * AskTime.DAY); val label = q.time?.label ?: "in the last 30 days"
        q.app?.let { a ->
            val b = BehindMath.of(app.notificationLog.of(a.id, from).filter { inTime(q.time, it.at) }); if (b.count < 8 || b.bunches.isEmpty()) return null
            return AskAnswer("${b.count} from ${a.label} $label", b.line, b.bunches.take(5).map { x -> AskRow("${x.name} · ${x.count}", x.latest.first().let { r -> "${r.text.lineSequence().lastOrNull { it.isNotBlank() }.orEmpty().take(120)} · ${ago(r.at)}" }, a.id) { tool("inbox", x.find.ifBlank { a.label }) } },
                more = AskRow("See everything behind it") { tool("inbox", a.label) })
        }
        if (!q("many", "most", "why", "lot", "noisy", "noisiest", "spam", "spamming", t = q.text)) return null
        val all = app.notificationLog.since(from).filter { it.pkg !in hidden && inTime(q.time, it.at) }; if (all.size < 8) return null
        val by = all.groupBy { it.pkg }.values.sortedByDescending { it.size }
        return AskAnswer("${n(all.size, "notification")} $label", "Most from ${by[0][0].app}", by.take(5).map { l -> AskRow("${l[0].app} · ${l.size}", BehindMath.of(l).line, l[0].pkg) { tool("inbox", l[0].app) } }, more = AskRow("Open notification history") { tool("inbox") })
    }
    private fun isChat(pkg: String) = Regex("messag|mms|whatsapp|discord|telegram|signal|orca|instagram|snapchat|slack|teams", RegexOption.IGNORE_CASE).containsMatchIn(pkg)

    private fun screenTime(q: AskQuery): AskAnswer? {
        if (!FootprintReaders.hasUsageAccess(app)) return AskAnswer("I can't see app use yet", "Android asks you to allow it once", need = AskNeed("Allow usage access", open = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
        val from = q.time?.from ?: UsageMath.startOfDay(now()); val to = minOf(q.time?.to ?: now(), now())
        val whenText = q.time?.label ?: "today"
        if (to <= from) return null
        val events = ScreenTime(app).events(from - 3_600_000, to)
        // Android keeps these events for about a week; saying "0 minutes" about a month ago would be wrong.
        if (events.isEmpty()) return AskAnswer("Android no longer has that", "It keeps app use for about a week")
        val old = from < now() - 8 * AskTime.DAY
        val launchable = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.toSet()
        val homes = app.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet()
        val totals = UsageMath.totals(events, from, to).filterKeys { it in launchable && it !in hidden && (it !in homes || it == app.packageName && it !in homes) }
        val note = if (old) "Only the last week or so is still kept" else ""
        q.app?.let { a ->
            val ms = totals[a.id] ?: 0L; val opens = opens(events, a.id, from)
            return AskAnswer(if (ms < 60_000) "Under a minute on ${a.label} $whenText".takeIf { ms > 0 } ?: "You didn't open ${a.label} $whenText" else "${UsageMath.hm(ms)} on ${a.label} $whenText",
                listOf(if (opens > 0) "Opened ${n(opens, "time")}" else "", note).filter { it.isNotEmpty() }.joinToString(" · "), more = if (has("screentime")) AskRow("Open Screen time") { tool("screentime") } else null)
        }
        if (totals.isEmpty()) return AskAnswer("No app use $whenText", note)
        return AskAnswer("${UsageMath.hm(totals.values.sum())} on your phone $whenText", note, totals.entries.sortedByDescending { it.value }.take(5).map { (p, ms) ->
            AskRow(label(p) ?: p, UsageMath.hm(ms), p) { app.packageManager.getLaunchIntentForPackage(p)?.let(::start) } }, more = if (has("screentime")) AskRow("Open Screen time") { tool("screentime") } else null)
    }
    /** Times an app came to the front after something else was there (a second page of the same app isn't another opening). */
    private fun opens(e: List<app.ultimate.screentime.UseEvent>, pkg: String, from: Long): Int { var last = ""; return e.filter { it.resumed }.sortedBy { it.at }.count { x -> (x.pkg == pkg && last != pkg && x.at >= from).also { last = x.pkg } } }

    private fun copied(q: AskQuery): AskAnswer? {
        if (!BuildConfig.HAS_CLIPS) return null
        val kind = when { q("link", "links", "url", t = q.text) -> ClipKind.Link; q("number", "phone", t = q.text) -> ClipKind.Phone; q("code", t = q.text) -> ClipKind.Code; q("email", t = q.text) -> ClipKind.Email; else -> null }
        val list = app.clips.clips.value.filter { c -> inTime(q.time, c.at) && (kind == null || c.kind == kind || kind == ClipKind.Phone && c.kind == ClipKind.Number || kind == ClipKind.Code && c.kind == ClipKind.Number) && q.topic.all { AskText.plain(c.text).contains(it) } }.sortedByDescending { it.at }
        val more = AskRow("Open the clipboard") { tool("clips") }
        if (list.isEmpty()) return AskAnswer("Nothing copied${q.time?.let { " ${it.label}" }.orEmpty()} that fits", "Android only lets it see copies while Ultimate is open or you save one", more = more)
        return AskAnswer(list[0].text.lineSequence().first().take(120), "Copied ${ago(list[0].at)} · tap one to copy it again", list.take(5).map { c -> AskRow(c.text.lineSequence().first().take(80), ago(c.at)) { copyText(app, "Copied", c.text); Toast.makeText(app, "Copied", Toast.LENGTH_SHORT).show() } }, more = more)
    }

    private val mediaPerms = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    private fun media(q: AskQuery): AskAnswer? {
        val part = Build.VERSION.SDK_INT >= 34 && allowed("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        if (mediaPerms.none(::allowed) && !part) return AskAnswer("I can't see your photos yet", "Android asks you once", need = AskNeed("Allow photos and videos", mediaPerms))
        val t = q.text.lowercase(Locale.ROOT)
        val shot = "screenshot" in t; val rec = Regex("screen ?record").containsMatchIn(t); val dash = Regex("dash ?cam").containsMatchIn(t)
        val video = rec || dash || Regex("\\bvid").containsMatchIn(t); val photo = !video && Regex("photo|pic|image|selfie").containsMatchIn(t)
        val C = MediaStore.Files.FileColumns.DISPLAY_NAME; val P = MediaStore.Files.FileColumns.RELATIVE_PATH
        val where = mutableListOf("${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (${if (video) "3" else if (photo || shot) "1" else "1,3"})"); val args = mutableListOf<String>()
        fun like(vararg pat: String) { where += "(" + pat.joinToString(" OR ") { "$P LIKE ? OR $C LIKE ?" } + ")"; pat.forEach { args += "%$it%"; args += "%$it%" } }
        if (shot) like("screenshot"); if (rec) like("screen_record", "screen record", "screenrecord"); if (dash) like("dash cam", "dash_")
        q.app?.let { like(it.label) }; q.topic.filter { it.length > 2 }.forEach { like(it) }
        q.time?.let { where += "${MediaStore.Files.FileColumns.DATE_ADDED} BETWEEN ? AND ?"; args += (it.from / 1000).toString(); args += (it.to / 1000 - 1).toString() }
        val found = ArrayList<AskThumb>(); var count = 0; var newest = 0L
        query(where.joinToString(" AND "), args, MediaStore.Files.FileColumns.DATE_ADDED, 500) { id, name, mime, _, at, _ ->
            count++; if (newest == 0L) newest = at
            if (found.size < 12) { val v = mime.startsWith("video"); val u = ContentUris.withAppendedId(if (v) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id); found += AskThumb(u, v, name) { view(u, mime) } }
        }
        val what = when { shot -> "screenshot"; rec -> "screen recording"; dash -> "dash cam clip"; video -> "video"; photo -> "photo"; else -> "photo or video" }
        val need = if (part && mediaPerms.none(::allowed)) AskNeed("Only some photos are allowed", mediaPerms) else null
        if (count == 0) return AskAnswer("No ${if (what == "photo or video") "photos or videos" else what + "s"}${q.time?.let { " ${it.label}" }.orEmpty()}", q.topic.takeIf { it.isNotEmpty() }?.let { "None with \"${it.joinToString(" ")}\" in the name" }.orEmpty(), need = need)
        val num = if (count >= 500) "500+" else "$count"
        return AskAnswer("$num ${if (what == "photo or video") "photos and videos" else what + if (count == 1) "" else "s"}${q.time?.let { " ${it.label}" }.orEmpty()}", "Newest ${ago(newest)}", thumbs = found, need = need)
    }

    private fun query(where: String, args: List<String>, order: String, limit: Int, row: (id: Long, name: String, mime: String, path: String, at: Long, size: Long) -> Unit) {
        val F = MediaStore.Files.FileColumns._ID
        val b = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, where); putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args.toTypedArray())
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, arrayOf(order)); putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING); putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
        }
        app.contentResolver.query(MediaStore.Files.getContentUri("external"), arrayOf(F, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.MIME_TYPE, MediaStore.Files.FileColumns.RELATIVE_PATH, MediaStore.Files.FileColumns.DATE_ADDED, MediaStore.Files.FileColumns.SIZE), b, null)?.use { c ->
            var n = 0; while (c.moveToNext() && n++ < limit) row(c.getLong(0), c.getString(1).orEmpty(), c.getString(2) ?: "*/*", c.getString(3).orEmpty(), c.getLong(4) * 1000, c.getLong(5))
        }
    }

    private fun files(q: AskQuery): AskAnswer? {
        val full = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
        val need = if (full || Build.VERSION.SDK_INT < 30) null else AskNeed("Let it see all files", open = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${app.packageName}")))
        val t = q.text.lowercase(Locale.ROOT); val C = MediaStore.Files.FileColumns.DISPLAY_NAME
        val ext = when { "pdf" in t -> listOf("pdf"); "zip" in t -> listOf("zip", "rar", "7z"); "apk" in t -> listOf("apk"); Regex("spreadsheet|excel|csv").containsMatchIn(t) -> listOf("xlsx", "xls", "csv", "ods")
            Regex("word doc|document|resume|\\bcv\\b").containsMatchIn(t) -> listOf("docx", "doc", "pdf", "odt", "txt", "rtf"); Regex("presentation|powerpoint|slides").containsMatchIn(t) -> listOf("pptx", "ppt"); else -> emptyList() }
        val big = Regex("\\b(largest|biggest|big|huge)\\b").containsMatchIn(t)
        val where = mutableListOf("${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL"); val args = mutableListOf<String>()
        if (ext.isNotEmpty()) { where += "(" + ext.joinToString(" OR ") { "$C LIKE ?" } + ")"; ext.forEach { args += "%.$it" } }
        if ("download" in t) { where += "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ?"; args += "Download%" }
        (q.topic + listOfNotNull(q.app?.label)).filter { it.length > 1 }.forEach { where += "$C LIKE ?"; args += "%$it%" }
        q.time?.let { where += "${MediaStore.Files.FileColumns.DATE_ADDED} BETWEEN ? AND ?"; args += (it.from / 1000).toString(); args += (it.to / 1000 - 1).toString() }
        val rows = ArrayList<AskRow>()
        query(where.joinToString(" AND "), args, if (big) MediaStore.Files.FileColumns.SIZE else MediaStore.Files.FileColumns.DATE_ADDED, 6) { id, name, mime, path, at, size ->
            rows += AskRow(name, "${formatBytes(size)} · ${path.trimEnd('/').substringAfterLast('/').ifBlank { "Phone" }} · ${ago(at)}") { view(ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id), mime) }
        }
        val more = if (has("files")) AskRow("Open Files") { tool("files") } else null
        val said = q.topic.joinToString(" ")
        return if (rows.isEmpty()) AskAnswer("No file${if (said.isNotEmpty()) " called \"$said\"" else ""} found", if (full) "" else "It can only see some of your files", need = need, more = more)
        else AskAnswer(if (rows.size == 1) rows[0].title else if (big) "Your biggest files" else if (said.isNotEmpty()) "Files called \"$said\"" else "Your newest ${if (ext.size == 1) ext[0].uppercase() else "download".takeIf { "download" in t } ?: "file"}s", if (big || rows.size == 1) "" else "Newest first", rows, need = need, more = more)
    }

    private fun storage(): AskAnswer {
        val s = StatFs(Environment.getDataDirectory().path); val free = s.availableBytes; val all = s.totalBytes
        return AskAnswer("${formatBytes(free)} free", "of ${formatBytes(all)} · ${if (all > 0) (100 - free * 100 / all) else 0}% full",
            listOfNotNull(if (has("cleanup")) AskRow("Clean up", "Screenshots, duplicates and big files to go through") { tool("cleanup") } else null, if (has("squeeze")) AskRow("Shrink videos", "Smaller copies that look the same") { tool("squeeze") } else null),
            more = if (has("storage")) AskRow("See what's using it") { tool("storage") } else AskRow("Open storage settings") { start(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) })
    }

    private fun battery(q: AskQuery): AskAnswer? {
        val b = BatterySampler.read(app) ?: return null
        val temp = b.tempDeciC?.let { "%.0f°C (%.0f°F)".format(Locale.US, it / 10.0, it / 10.0 * 9 / 5 + 32) }
        val last = ChargeLog.sessions(app).maxByOrNull { it.end }
        val usage = AskRow("See what's using it", "Android's own list") { start(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
        if (q("charge", "charged", "charger", t = q.text) && q("when", "last", t = q.text) && !b.charging && last != null) return AskAnswer("Last charged ${ago(last.end)}", "${day(last.end)} at ${if (last.inferred) "about " else ""}${clock(last.end)} · from ${last.from}% to ${last.to}%", more = usage)
        if (q("hot", "warm", "temperature", t = q.text) && temp != null) return AskAnswer(temp, if (b.tempDeciC!! >= 420) "Hot. Give it a rest, out of the sun" else "Normal for a battery", more = usage)
        return AskAnswer("${b.levelPct}%" + if (b.charging) ", charging" else "", listOfNotNull(temp, last?.takeIf { !b.charging }?.let { "last charged ${ago(it.end)}" }).joinToString(" · "),
            if (has("tune")) listOf(AskRow("Find what drains it", "Check background apps and settings") { tool("tune") }) else emptyList(), more = usage)
    }

    private fun apps(q: AskQuery): AskAnswer? {
        val t = q.text.lowercase(Locale.ROOT); val pm = app.packageManager
        fun page(p: String) = start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$p")))
        q.app?.let { a ->
            val i = runCatching { pm.getPackageInfo(a.id, 0) }.getOrNull() ?: return null
            return AskAnswer("Installed ${day(i.firstInstallTime)}", "${a.label} ${i.versionName.orEmpty()} · updated ${ago(i.lastUpdateTime)}", more = AskRow("App info") { page(a.id) })
        }
        if (Regex("never|not|dont|don't|haven|unused|uninstall|remove|delete|get rid").containsMatchIn(t)) {
            val (list, known) = loadInstalledApps(app, app, emptyMap())
            if (!known) return AskAnswer("I can't see app use yet", "Android asks you to allow it once", need = AskNeed("Allow usage access", open = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
            val drop = UnusedApps.candidates(list, now(), true).filter { it.app.pkg !in hidden }
            return if (drop.isEmpty()) AskAnswer("You use them all", "Nothing has gone unopened for a month") else
                AskAnswer(n(drop.size, "app") + " you could drop", "Tap one to see it. Nothing is removed by itself", drop.take(6).map { d -> AskRow(d.app.label, "${d.reason} · ${formatBytes(d.app.sizeBytes)}", d.app.pkg) { page(d.app.pkg) } }, more = if (has("storage")) AskRow("Go through them all") { tool("storage") } else null)
        }
        val all = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.distinct().filter { it !in hidden }.mapNotNull { runCatching { pm.getPackageInfo(it, 0) }.getOrNull() }
        if (Regex("how many").containsMatchIn(t)) return AskAnswer(n(all.size, "app"), "that you can open")
        val updated = "updat" in t
        val biggest = Regex("big|larg").containsMatchIn(t)
        fun size(p: android.content.pm.PackageInfo) = runCatching { java.io.File(p.applicationInfo!!.sourceDir).length() }.getOrDefault(0L)
        val list = when { biggest -> all.sortedByDescending(::size); updated -> all.sortedByDescending { it.lastUpdateTime }.filter { inTime(q.time, it.lastUpdateTime) }; else -> all.sortedByDescending { it.firstInstallTime }.filter { inTime(q.time, it.firstInstallTime) } }.take(6)
        if (list.isEmpty()) return AskAnswer("No apps ${if (updated) "updated" else "installed"} ${q.time?.label.orEmpty()}".trim())
        return AskAnswer(if (biggest) "Your biggest apps" else if (updated) "Latest updates" else "Your newest apps", if (biggest) "Size of the app itself, without its data" else "Newest first",
            list.map { p -> AskRow(label(p.packageName) ?: p.packageName, if (biggest) formatBytes(size(p)) else day(if (updated) p.lastUpdateTime else p.firstInstallTime), p.packageName) { pm.getLaunchIntentForPackage(p.packageName)?.let(::start) } })
    }

    private fun played(q: AskQuery): AskAnswer? {
        if (!BuildConfig.HAS_FOOTPRINT) return null
        val log = MediaLog(app); val more = if (has("footprint")) AskRow("Open what you played") { tool("footprint") } else null
        val list = runCatching { log.since(q.time?.from ?: (now() - 30 * AskTime.DAY), 2_000) }.getOrDefault(emptyList()).also { log.close() }
            .filter { p -> p.pkg !in hidden && inTime(q.time, p.startedAt) && (q.app == null || p.pkg == q.app.id) && q.topic.all { w -> AskText.plain("${p.title} ${p.artist}").contains(w) } }.distinctBy { it.title to it.artist }
        if (list.isEmpty()) return if (!log.enabled) AskAnswer("What you play isn't being kept", "Turn it on and it remembers titles from then on, only on this phone", more = more)
            else AskAnswer("Nothing played${q.time?.let { " ${it.label}" }.orEmpty()}", more = more)
        fun line(p: app.ultimate.footprint.Played) = listOf(p.artist, label(p.pkg).orEmpty(), ago(p.startedAt)).filter { it.isNotBlank() }.joinToString(" · ")
        return AskAnswer(list[0].title, line(list[0]), list.drop(1).take(5).map { p -> AskRow(p.title, line(p), p.pkg) { app.packageManager.getLaunchIntentForPackage(p.pkg)?.let(::start) } }, more = more)
    }

    private suspend fun health(q: AskQuery): AskAnswer? {
        if (!has(YouTarget.TOOL_ID)) return null
        val more = AskRow("Open You") { tool(YouTarget.TOOL_ID) }
        // You is locked with your fingerprint: a question must not be a way around it.
        if (app.youLock.locked) return AskAnswer("Your health is locked", "Open You to unlock it", more = more)
        if (!HealthReader.available(app)) return null
        val kinds = HealthReader.readable(app)
        if (kinds.isEmpty()) return AskAnswer("I can't see your health yet", "Choose what to share in You", more = more)
        val today = Instant.ofEpochMilli(now()).atZone(zone).toLocalDate().toEpochDay()
        val t = q.text.lowercase(Locale.ROOT); val sleep = Regex("sleep|slept|bed|rest\\b").containsMatchIn(t)
        fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()
        // Sleep belongs to the day you woke up, so "last night" is today's.
        val range = q.time?.let { w -> if (w.label == "last night") today..today else day(w.from)..minOf(day(w.to - 1), today) } ?: today..today
        val days = HealthReader.days(app, kinds, (today - range.first + 1).toInt().coerceIn(1, 60), HealthReader.allowed(app)).filter { it.day in range }
        val label = q.time?.label ?: if (sleep) "last night" else "today"
        val many = range.last > range.first
        fun hm(m: Long) = "${m / 60} h ${m % 60} min"
        fun total(vals: List<Double>, unit: (Double) -> String): Pair<String, String>? = if (vals.isEmpty()) null else if (many) unit(vals.average()) + " a day $label" to "${unit(vals.sum())} in all, over ${n(vals.size, "day")}" else unit(vals.last()) + " $label" to ""
        val got = when {
            sleep -> days.mapNotNull { it.sleepMin }.let { l -> if (l.isEmpty()) null else if (many) "${hm(l.average().toLong())} a night $label" to n(l.size, "night") + " recorded" else "${hm(l.last())} of sleep $label" to days.last { it.sleepMin != null }.let { d -> listOfNotNull(d.deepMin?.let { "deep ${hm(it)}" }, d.remMin?.let { "REM ${hm(it)}" }).joinToString(" · ") } }
            Regex("heart|pulse|bpm").containsMatchIn(t) -> days.filter { it.avgHr != null }.let { l -> l.lastOrNull()?.let { d -> (d.restingHr?.let { "Resting $it bpm" } ?: "${d.avgHr} bpm on average") to "Average ${d.avgHr}${d.maxHr?.let { ", highest $it" }.orEmpty()} · $label" } }
            Regex("calor|burn").containsMatchIn(t) -> total(days.mapNotNull { it.activeKcal }) { "%,.0f active calories".format(it) }
            Regex("weigh").containsMatchIn(t) -> HealthReader.days(app, kinds, 60, HealthReader.allowed(app)).lastOrNull { it.weightKg != null }?.let { d -> "%.1f kg (%.0f lb)".format(d.weightKg, d.weightKg!! * 2.20462) to "Last weighed ${day(java.time.LocalDate.ofEpochDay(d.day).atStartOfDay(zone).toInstant().toEpochMilli() + 1).let { if (it == today) "today" else java.time.LocalDate.ofEpochDay(it).toString() }}" }
            Regex("work ?out|exercis|\\bgym").containsMatchIn(t) -> days.sumOf { it.workouts }.let { w -> n(w, "workout") + " $label" to if (w > 0) "${days.sumOf { it.workoutMin }} min" else "" }
            Regex("far|distance|mile|kilomet|\\bkm\\b").containsMatchIn(t) -> total(days.mapNotNull { it.distanceM }) { TripText.distance(it, RoadStore.mph(app)) }
            else -> total(days.mapNotNull { it.steps?.toDouble() }) { "%,.0f steps".format(it) }
        } ?: return AskAnswer("Nothing recorded $label", "In the health data you allowed", more = more)
        // One day's steps say more next to your other days.
        val plain = !sleep && !many && got.first.contains(" steps ")
        val beside = if (!plain) null else runCatching { val all = HealthReader.days(app, kinds, (today - range.first + 15).toInt().coerceIn(1, 60), HealthReader.allowed(app)); all.firstOrNull { it.day == range.first }?.steps?.let { s -> Usual.steps(s.toLong(), all.filter { it.day < range.first && it.day >= range.first - 14 }.mapNotNull { it.steps?.toLong() }, range.first == today) } }.getOrNull()
        return AskAnswer(got.first, beside ?: got.second, more = more)
    }

    private fun calendar(q: AskQuery): AskAnswer? {
        if (!ScheduleReader.allowed(app)) return AskAnswer("I can't see your calendar yet", "Android asks you once", need = AskNeed("Allow calendar", listOf(Manifest.permission.READ_CALENDAR)))
        val topic = q.topic + listOfNotNull(q.person?.let { AskText.plain(it) })
        val from = q.time?.from ?: now(); val to = q.time?.to ?: (now() + (if (topic.isEmpty()) 14 else 120) * AskTime.DAY)
        val list = ScheduleReader.between(app, from, to).orEmpty().filter { e -> (q.time != null || e.endMs > now()) && topic.all { AskText.plain(e.title).contains(it) } }
        fun time(e: app.ultimate.schedule.CalEvent) = if (e.allDay) day(e.startMs + java.util.TimeZone.getDefault().getOffset(e.startMs).let { -it.toLong() }) + ", all day" else "${day(e.startMs)}, ${clock(e.startMs)}–${clock(e.endMs)}"
        fun row(e: app.ultimate.schedule.CalEvent) = AskRow(e.title.ifBlank { "Busy" }, listOf(time(e), e.location).filter { it.isNotBlank() }.joinToString(" · ")) { start(Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(android.provider.CalendarContract.Events.CONTENT_URI, e.id)).putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.startMs).putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, e.endMs)) }
        val work = Regex("\\bwork(ing)?\\b|shift").containsMatchIn(q.text.lowercase(Locale.ROOT))
        val shown = if (work && topic.isEmpty()) list.filter { Regex("work|shift", RegexOption.IGNORE_CASE).containsMatchIn(it.title) }.ifEmpty { list } else list
        if (shown.isEmpty()) return AskAnswer(if (topic.isNotEmpty()) "Nothing called \"${topic.joinToString(" ")}\" coming up" else if (q.time != null) "Nothing on ${q.time.label.removePrefix("on ")}" else "Nothing coming up", "In the calendars on this phone")
        return AskAnswer(shown[0].title.ifBlank { "Busy" }, time(shown[0]) + if (shown.size > 1) " · ${shown.size - 1} more" else "", (if (shown.size == 1) shown else shown.take(6)).map(::row))
    }

    private fun recordings(q: AskQuery): AskAnswer? {
        if (!has("recorder")) return null
        val words = q.topic + listOfNotNull(q.person); val texts = app.transcripts.all.value
        val list = RecorderMath.search(app.recorder.recordings.value, words.joinToString(" "), false, texts).filter { inTime(q.time, it.createdAt) }
        val more = AskRow("Open the recorder") { tool("recorder") }
        if (list.isEmpty()) return AskAnswer("No recording fits that", if (words.isNotEmpty()) "Looked in names, tags and transcripts" else "", more = more)
        fun said(t: String?): String? { val w = words.firstOrNull() ?: return null; val i = t?.indexOf(w, ignoreCase = true)?.takeIf { it >= 0 } ?: return null; return "…" + t.substring((i - 30).coerceAtLeast(0), (i + 60).coerceAtMost(t.length)).replace('\n', ' ').trim() + "…" }
        return AskAnswer(if (list.size == 1) list[0].name else n(list.size, "recording") + (q.time?.let { " ${it.label}" }.orEmpty()), if (list.size == 1) said(texts[list[0].uri]).orEmpty() else "Newest first",
            list.take(6).map { r -> AskRow(r.name, listOfNotNull(TripText.duration(r.durationMs).takeIf { r.durationMs >= 60_000 } ?: "${r.durationMs / 1000} s", ago(r.createdAt), said(texts[r.uri])).joinToString(" · ")) { tool("recorder", item = r.id) } }, more = more)
    }

    private fun contact(q: AskQuery): AskAnswer? {
        val who = q.person ?: q.topic.joinToString(" ").ifBlank { return null }
        if (!allowed(Manifest.permission.READ_CONTACTS)) return AskAnswer("I can't see your contacts yet", "Android asks you once", need = AskNeed("Allow contacts", listOf(Manifest.permission.READ_CONTACTS)))
        val P = ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI
        val rows = ArrayList<Triple<String, String, String>>()
        app.contentResolver.query(Uri.withAppendedPath(P, Uri.encode(who)), arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY, ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.TYPE), null, null, null)?.use { c ->
            while (c.moveToNext() && rows.size < 8) rows += Triple(c.getString(0).orEmpty(), c.getString(1).orEmpty(), ContactsContract.CommonDataKinds.Phone.getTypeLabel(app.resources, c.getInt(2), "").toString())
        }
        val list = rows.distinctBy { it.first to it.second.filter(Char::isDigit) }
        val first = list.firstOrNull() ?: return AskAnswer("No number for ${who.replaceFirstChar { it.uppercase() }}", "In your contacts")
        val text = Regex("^(text|message|sms)\\b").containsMatchIn(q.text.lowercase(Locale.ROOT))
        // Opens the dialler or a new text with the number in it. You press call or send.
        fun dial(n: String) = start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)))
        fun sms(n: String) = start(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null)))
        return AskAnswer(first.second, "${first.first} · ${first.third}", list.take(3).flatMap { (name, num, _) -> val a = AskRow("Call $name", num) { dial(num) }; val b = AskRow("Text $name", num) { sms(num) }; if (text) listOf(b, a) else listOf(a, b) })
    }

    /** Out of the rooms you scanned: where it was, and one tap to see it there. */
    private fun inRooms(q: AskQuery): AskAnswer? {
        if (!has("roomscan")) return null
        val what = WhereIs.asked(app, q.text).ifEmpty { return null }
        val seen = WhereIs.find(what, WhereIs.rooms(app))
        val s = seen.firstOrNull() ?: return null
        val at = s.thing.lastAt.takeIf { it > 0 } ?: s.room.updatedAt
        val when_ = "${day(at).lowercase()} at ${clock(at)}"
        fun show(x: Seen) = AskRow("Show it in ${x.room.name}", if (x === s) "" else WhereIs.place(x)) { tool("roomscan", source = WhereIs.link(x)) }
        val lead = AskRow("Take me to it", "In ${s.room.name}, through the camera") { tool("roomscan", source = WhereIs.lead(s)) }
        val rows = (if (s.thing.state == "here") listOf(lead, show(s)) else listOf(show(s))) + seen.drop(1).filter { it.thing.state == "here" }.take(3).map(::show)
        return if (s.thing.state == "here") AskAnswer(WhereIs.place(s), (if (s.thing.pin) "You showed me $when_" else "That's where your scan saw ${if (seen.size > 1) "one" else "it"} $when_") + ". It may have moved since" + WhereIs.habit(s.thing)?.let { ". $it" }.orEmpty(), rows)
        else AskAnswer("Not where it was", "It was ${WhereIs.place(s).replaceFirstChar { it.lowercase() }}, last seen $when_, and gone when you scanned again", rows)
    }

    private fun things(q: AskQuery): AskAnswer? {
        // What you showed the camera on purpose comes first.
        val shown = Spots.let { it.find(q.text, it.all(app)) }
        shown.firstOrNull()?.let { x -> fun see(y: Shown) = AskRow(if (y === x) "Show me" else y.what, if (y === x) "" else "${day(y.at)} at ${clock(y.at)}") { start(Lens.page(app, y.at)) }
            return AskAnswer(x.what.replaceFirstChar { it.uppercase() }, "You showed me ${day(x.at).lowercase()} at ${clock(x.at)}. It may have moved since", shown.take(3).map(::see)) }
        val room = inRooms(q)
        if (!LeftStore.here) return room
        val store = LeftStore.get(app); val page = Intent(app, LeftThingsActivity::class.java)
        // A laptop can be both. What connected to the phone knows about today; a scan knows about the day you scanned.
        if (room != null && (!store.on || LeftThings.find(q.text, store.now(), q.topic).isNullOrEmpty())) return room
        if (!store.on) return AskAnswer("I'm not keeping track of that yet", "Turn it on, and when your earbuds, watch or car disconnect, your phone notes where it was. Only the latest place, only on this phone", need = AskNeed("Set it up", open = page))
        val need = if (!LeftAndroid.location(app) || !LeftAndroid.always(app)) AskNeed("Make it work in your pocket", open = page) else null
        val more = AskRow("See all your things") { start(page) }
        val all = store.now()
        if (has("roomscan") && WhereIs.asked(app, q.text).isNotEmpty() && LeftThings.find(q.text, all, q.topic).isNullOrEmpty())
            return AskAnswer("I haven't seen it yet", "Scan a room once, and I'll remember what's in it and where", more = AskRow("Scan a room") { tool("roomscan") })
        val found = LeftThings.find(q.text, all, q.topic) ?: return AskAnswer("I haven't seen that connect", "It only knows things that connect to this phone by Bluetooth, since you turned this on", need = need, more = more)
        if (found.isEmpty()) return AskAnswer("Nothing has disconnected yet", "It starts from when you turned it on", need = need, more = more)
        return LeftAnswers(RoadStore.mph(app), ::day, ::clock, ::ago).answer(found, LeftAndroid.known(app), now(), { s, l -> map(s.lat, s.lon, l) }, more, need)
    }

    private fun drives(q: AskQuery): AskAnswer? {
        if (!has("drive")) return null
        val t = q.text.lowercase(Locale.ROOT); val open = AskRow("Open Drive mode") { tool("drive") }
        if (Regex("\\bpark(ed)?\\b|my car|the car\\b").containsMatchIn(t) && !Regex("bump|pothole|curious|bluetooth").containsMatchIn(t)) {
            val saved = runCatching { ParkingPin.read(app.noBackupFilesDir) }.getOrNull()
            // Your car letting go of Bluetooth is a parking spot too, when it's the newer one.
            val store = LeftStore.get(app)
            val car = if (store.on) store.now().filter { it.kind == ThingKind.Car && it.spot != null && !it.on }.maxByOrNull { it.leftAt } else null
            if (car != null && car.leftAt > (saved?.savedAt ?: 0L)) return LeftAnswers(RoadStore.mph(app), ::day, ::clock, ::ago).answer(listOf(car), LeftAndroid.known(app), now(), { s, l -> map(s.lat, s.lon, l) }, null)
            val pin = saved ?: return AskAnswer("No parking spot saved", "Save one in Drive mode when you park", more = open)
            return AskAnswer("Parked ${ago(pin.savedAt)}", "${day(pin.savedAt)} at ${clock(pin.savedAt)} · good to about ${pin.accuracy} m", listOf(AskRow("Show it on the map") { map(pin.latitude, pin.longitude, "Car") }))
        }
        val trips = RoadStore.trips(app); val all = RoadStore.events(app)
        val usual = Regex("worst|always|keep hitting|every (day|time)|\\ball\\b").containsMatchIn(t)
        val asked = q.time
        val mine = if (asked == null) trips.take(1) else trips.filter { it.endMs > asked.from && it.startMs < asked.to }
        if (trips.isEmpty()) return AskAnswer("No drives kept yet", "Start the dash cam in Drive mode, with location allowed. It keeps the drive, bumps and hard stops from then on, only on this phone", more = open)
        if (mine.isEmpty()) return AskAnswer("No drives kept ${asked!!.label}", "Only drives with the dash cam on are kept. The last was ${ago(trips[0].startMs)}", more = open)
        return RoadAnswers(RoadStore.mph(app), ::day, ::clock).answer(t, mine, trips, all, RoadStore.signals(app), RoadStore.clips(app), if (asked == null) "on your last drive" else asked.label, usual,
            onMap = { la, lo, l -> map(la, lo, l) }, onClip = { view(Uri.parse(it), "video/mp4") }, onShare = { start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it), null)) }, more = open,
            wifi = WifiLog.kept(app).let { k -> { at -> if (at in k) ({ tool("drive", source = RoadStore.WIFI_LINK + at) }) else null } })
    }
}

/** Says where things were when they disconnected. Never more than the phone knows: it was near them then, and they may have moved since. */
class LeftAnswers(private val mph: Boolean, private val day: (Long) -> String, private val clock: (Long) -> String, private val ago: (Long) -> String) {
    fun answer(found: List<Thing>, me: Spot?, now: Long, onMap: (Spot, String) -> Unit, more: AskRow?, need: AskNeed? = null): AskAnswer {
        val t = found.first(); val spot = t.spot; val here = me?.takeIf { now - it.at < 10 * 60_000L }
        fun far(s: Spot) = when { here == null -> null; LeftThings.here(here, s) -> "about where you are now"; else -> "${LeftThings.distance(LeftThings.metres(here, s), mph)} ${LeftThings.way(here, s)} of you" }
        val rows = found.drop(1).take(4).map { o -> AskRow(o.name, if (o.on) "Connected now" else if (o.leftAt == 0L) "Hasn't disconnected yet" else "Disconnected ${ago(o.leftAt)}" + (o.spot?.let { s -> far(s)?.let { ", $it" } }.orEmpty())) { o.spot?.takeIf { !o.on }?.let { onMap(it, o.name) } ?: more?.run?.invoke() } }
        if (t.on) return AskAnswer("Connected right now", "${t.name} has been since ${day(t.since).lowercase()} at ${clock(t.since)}, so it's within Bluetooth range", rows, more = more, need = need)
        if (t.leftAt == 0L) return AskAnswer("I haven't seen it disconnect yet", t.name, rows, more = more, need = need)
        val at = "${t.name} disconnected ${day(t.leftAt).lowercase()} at ${clock(t.leftAt)}"
        if (spot == null) return AskAnswer("Disconnected ${ago(t.leftAt)}", "$at. Your phone couldn't get the place", rows, more = more, need = need)
        return AskAnswer(far(spot)?.replaceFirstChar { it.uppercase() } ?: "Last connected ${ago(t.leftAt)}", "$at. That's where your phone was, to within about ${LeftThings.distance(maxOf(spot.accuracy, if (mph) 16 else 10).toDouble(), mph)}",
            listOf(AskRow("Show it on the map") { onMap(spot, t.name) }) + rows, more = more, need = need)
    }
}

/** Puts what drives left behind into words. Apart from the reading, so it is tested with made-up drives. */
class RoadAnswers(private val mph: Boolean, private val day: (Long) -> String, private val clock: (Long) -> String) {
    fun answer(t: String, mine: List<Trip>, trips: List<Trip>, all: List<RoadEvent>, signals: List<app.ultimate.drive.RoadSignals>, clips: List<Pair<Long, String>>, label: String, everywhere: Boolean,
        onMap: (Double, Double, String) -> Unit, onClip: (String) -> Unit, onShare: (String) -> Unit, more: AskRow, wifi: (Long) -> (() -> Unit)? = { null }): AskAnswer {
        val last = mine.maxBy { it.startMs }
        val felt = mine.flatMap { RoadMath.during(all, it) }.distinct()
        val whenText = "${day(last.startMs)}, ${clock(last.startMs)}–${clock(last.endMs)}"
        fun go(e: RoadEvent?, title: String): () -> Unit { val clip = e?.let { RoadMath.clipAt(clips, it.atMs) }; return { if (clip != null) onClip(clip) else if (e != null) onMap(e.lat, e.lon, title) else more.run() } }
        fun hint(e: RoadEvent?) = if (e == null) "" else if (RoadMath.clipAt(clips, e.atMs) != null) "Tap for the dash cam clip" else "Tap for the map"
        if (Regex("bump|pothole|rough|smooth").containsMatchIn(t)) {
            val spots = if (everywhere) RoadMath.spots(all, trips) else RoadMath.spots(felt.filter { it.kind == RoadEventKind.Bump }, trips).let { here ->
                // How often each has been felt counts every drive, not just this one.
                val ever = RoadMath.spots(all, trips); here.map { s -> ever.firstOrNull { app.ultimate.drive.TripLog.metres(it.lat, it.lon, s.lat, s.lon) <= RoadMath.SAME_SPOT_M }?.let { e -> s.copy(drives = maxOf(s.drives, e.drives)) } ?: s } }.sortedByDescending { it.strongest }
            if (spots.isEmpty()) return AskAnswer("No bumps ${if (everywhere) "kept yet" else label}", if (everywhere) "" else "$whenText. Drives from before this update have no bumps kept", more = more)
            return AskAnswer("${spots.size} ${if (spots.size == 1) "bump" else "bumps"} ${if (everywhere) "on your roads" else label}", if (everywhere) "The ones you hit most often first" else "$whenText · hardest first",
                spots.take(6).map { s -> val e = all.filter { it.kind == RoadEventKind.Bump && app.ultimate.drive.TripLog.metres(it.lat, it.lon, s.lat, s.lon) <= RoadMath.SAME_SPOT_M }.maxByOrNull { it.strength }; val clip = e?.let { RoadMath.clipAt(clips, it.atMs) }
                    AskRow(RoadMath.size(s.strongest) + (if (s.drives > 1) ", hit on ${s.drives} drives" else ""), "${day(s.lastAt)} at ${clock(s.lastAt)} · Tap for the map" + if (clip != null) ", clip saved" else "") { onMap(s.lat, s.lon, RoadMath.size(s.strongest)) } },
                more = AskRow("Share as a report") { onShare(RoadMath.report(spots.take(10))) })
        }
        if (Regex("brak|sudden|hard stop").containsMatchIn(t)) {
            val b = felt.filter { it.kind == RoadEventKind.HardBrake || it.kind == RoadEventKind.SuddenStop || it.kind == RoadEventKind.BrakeWarning }
            val n = maxOf(b.size, mine.sumOf { it.hardBrakes })
            return AskAnswer(if (n == 0) "No hard braking $label" else "$n hard brake${if (n == 1) "" else "s"} $label", whenText, b.take(6).map { e -> AskRow("${e.kind.word.replaceFirstChar { it.uppercase() }} from ${TripText.speed(e.mps, mph)}", "${day(e.atMs)} at ${clock(e.atMs)} · ${hint(e)}", run = go(e, "Hard brake")) }, more = more)
        }
        val miles = mine.sumOf { it.distanceM }; val time = mine.sumOf { it.durationMs }
        val sum = "${TripText.distance(miles, mph)} in ${TripText.duration(time)}"
        val drives = if (mine.size == 1) whenText else "${mine.size} drives"
        if (Regex("curious|interest|notice|weird|strange|odd|unusual|pick(ed)? up|sens|happen|see\\b|find out|learn").containsMatchIn(t)) {
            val c = RoadMath.curious(last, all, trips, signals.firstOrNull { it.tripStart == last.startMs }, mph)
            return if (c.isEmpty()) AskAnswer("Nothing out of the ordinary", "$sum · $drives", more = more)
            else AskAnswer("${c.size} thing${if (c.size == 1) "" else "s"} stood out", "$sum · $whenText", c.take(7).map { (w, e) -> val list = if (e == null && "Wi-Fi networks" in w) wifi(last.startMs) else null; if (list != null) AskRow(w, "Tap for the list and map", run = list) else AskRow(w, hint(e), run = go(e, w.substringBefore(" at"))) }, more = more)
        }
        if (Regex("fast|speed").containsMatchIn(t)) return AskAnswer("Top speed ${TripText.speed(mine.maxOf { it.maxMps }, mph)} $label", "${TripText.speed(last.avgMovingMps, mph)} on average while moving · $drives", more = more)
        if (Regex("how long|time|when").containsMatchIn(t)) return AskAnswer(TripText.duration(time) + " $label", "${TripText.distance(miles, mph)} · $drives", more = more)
        if (Regex("far|mile|distance|kilomet|how much").containsMatchIn(t)) return AskAnswer("${TripText.distance(miles, mph)} $label", "${TripText.duration(time)} · $drives", more = more)
        val b = felt.count { it.kind == RoadEventKind.Bump }
        return AskAnswer(sum, "$drives · ${TripText.feel(last)}" + if (b > 0) " · $b bump${if (b == 1) "" else "s"}" else "", mine.takeIf { it.size > 1 }.orEmpty().take(6).map { x -> AskRow("${TripText.distance(x.distanceM, mph)} in ${TripText.duration(x.durationMs)}", "${day(x.startMs)} at ${clock(x.startMs)} · ${TripText.feel(x)}", run = more.run) }, more = more)
    }
}

/** Words about how many, not about what to look for. */
private val COUNTING = "why who what which how many much most so lot lots all keep keeps noisy noisiest spam spamming blowing behind get getting got send sends sending sent give giving".split(" ").toSet()
