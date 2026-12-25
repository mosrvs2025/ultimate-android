package app.ultimate.inbox

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Somebody liked, followed, commented on or shared something of yours. */
enum class Cheer(val one: String, val many: String, val did: String) {
    Like("like", "likes", "liked"), Comment("comment", "comments", "commented on"), Follow("new follower", "new followers", "followed you"), Share("share", "shares", "shared")
}

/**
 * One notification about it. [who] are the names it gave; [count] is how many people it speaks of, names and "and 3 others" together. [total]: it told
 * a running total ("your video has 100 likes"), which is never added to anything.
 */
data class Cheered(val kind: Cheer, val pkg: String, val app: String, val at: Long, val who: List<String>, val count: Int, val what: String, val total: Boolean = false)

/** The people behind a stretch of time. [people] is at least how many: when two notifications may speak of the same person, they count once. */
data class CheerSum(val kind: Cheer, val pkg: String, val app: String, val what: String, val people: Int, val names: List<String>, val at: Long)

/**
 * Who likes your things, read from the notifications this phone already keeps. Only from the apps where people post, and only from what a
 * notification says word for word; a chat message that contains "liked" is not one. In English. Pure.
 */
object Cheers {
    /** The apps it reads, and what a thing of yours is called there when the notification doesn't say. */
    private val apps = mapOf(
        "com.instagram.android" to "post", "com.instagram.barcelona" to "thread", "com.facebook.katana" to "post", "com.facebook.lite" to "post", "com.zhiliaoapp.musically" to "video", "com.ss.android.ugc.trill" to "video",
        "com.google.android.youtube" to "video", "com.google.android.apps.youtube.creator" to "video", "com.twitter.android" to "post", "com.reddit.frontpage" to "post", "com.linkedin.android" to "post", "com.snapchat.android" to "story",
        "com.pinterest" to "pin", "com.tumblr" to "post", "tv.twitch.android.app" to "stream", "com.soundcloud.android" to "track", "com.suno.android" to "song", "xyz.blueskyweb.app" to "post", "com.bandlab.bandlab" to "track", "org.joinmastodon.android" to "post",
    )
    fun reads(pkg: String) = pkg in apps

    private const val THING = "(?:latest |new |recent )?(?:live |youtube |profile )?(short|video|reel|post|photo|picture|story|song|track|thread|tweet|reply|comment|pin|stream|clip|playlist|album|repost|update)s?"
    private const val WHO = "(.{1,90}?)"
    private val rules = listOf(
        Cheer.Like to Regex("^$WHO (?:has |have |just |also )?(?:liked?s?|loved?s?|reacted to|upvoted|favou?rited|hearted) (?:one of |(\\d+) of |to )?your $THING\\b"),
        Cheer.Comment to Regex("^$WHO (?:has |have |just |also )?(?:commented(?: on)?|replied to|left a comment on) (?:one of |(\\d+) of )?your $THING\\b"),
        Cheer.Share to Regex("^$WHO (?:has |have |just |also )?(?:shared|reposted|retweeted|remixed|quoted|stitched|dueted|covered) (?:one of |(\\d+) of )?your $THING\\b"),
        Cheer.Follow to Regex("^$WHO (?:has |have |is |are |just )?(?:now |also )?(?:started following you|following you|followed you|subscribed to you(?:r channel)?)\\b"),
    )
    private val got = Regex("^your $THING (?:just )?(?:has|got|received|reached|hit|passed|is at)(?: over| more than)? ([\\d,.]+)([km])? (?:new )?(like|heart|reaction|upvote|comment|share|repost)s?\\b")
    private val news = Regex("^(?:you have |you've got |you got |you gained )?([\\d,]+|a) new (like|heart|follower|subscriber|comment|reaction)s?\\b")
    /** In a chat: about a message, not about something you posted. */
    private val chat = Regex("\\byour (?:message|chat|dm|voice message)\\b")
    private val some = Regex("^(?:someone|somebody|a user)$")

    fun of(r: Rec): Cheered? {
        val thing = apps[r.pkg] ?: return null
        if (r.category == "msg" || r.category == "call") return null
        // Some put the sentence in the text, some across title and text ("Anna" / "liked your video").
        val tries = listOf(r.text, r.title, "${r.title} ${r.text}").map(::clean).filter { it.isNotEmpty() }.distinct()
        for (t in tries) {
            val low = t.lowercase(); if (chat.containsMatchIn(low)) return null
            got.find(low)?.let { m -> return Cheered(kindOf(m.groupValues[4]), r.pkg, r.app, r.at, emptyList(), number(m.groupValues[2], m.groupValues[3]), m.groupValues[1], total = true) }
            news.find(low)?.let { m -> val n = if (m.groupValues[1] == "a") 1 else number(m.groupValues[1], ""); return Cheered(kindOf(m.groupValues[2]), r.pkg, r.app, r.at, emptyList(), n, thing) }
            for ((kind, rule) in rules) {
                val m = rule.find(low) ?: continue; val (names, n) = people(t.substring(m.groups[1]!!.range)); if (n < 1) continue
                return Cheered(kind, r.pkg, r.app, r.at, names, n, if (kind == Cheer.Follow) "" else (if (Regex("your (latest|newest|new) ").containsMatchIn(low)) "latest " else "") + m.groupValues.getOrNull(3).orEmpty().ifEmpty { thing })
            }
        }
        return null
    }

    /** Without the account it was for ("[bemo]: ", "(bemo): "), line breaks and marks for the eye. */
    private fun clean(t: String) = t.replace(Regex("^\\s*[\\[(][^\\])]{1,40}[\\])]\\s*:?\\s*"), "").replace(Regex("[\\u200B-\\u200F\\u2066-\\u2069\\uFE0F]"), "").replace(Regex("[\\p{So}\\p{Cn}]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun number(s: String, big: String): Int = ((s.replace(",", "").trimEnd('.').toDoubleOrNull() ?: 0.0) * when (big) { "k" -> 1_000; "m" -> 1_000_000; else -> 1 }).toInt()
    private fun kindOf(w: String) = when (w) { "comment" -> Cheer.Comment; "share", "repost" -> Cheer.Share; "follower", "subscriber" -> Cheer.Follow; else -> Cheer.Like }

    /** "anna, ben and 3 others" is two names and five people. */
    internal fun people(s: String): Pair<List<String>, Int> {
        Regex("^(\\d[\\d,]*) (?:people|users|others|friends|accounts|followers|subscribers)$", RegexOption.IGNORE_CASE).find(s.trim())?.let { return emptyList<String>() to number(it.groupValues[1], "") }
        val more = Regex("(?:,| and| &)+ (\\d[\\d,]*|an?|one) (?:others?|other people|more|people)$", RegexOption.IGNORE_CASE).find(s)
        val extra = more?.let { it.groupValues[1].replace(",", "").toIntOrNull() ?: 1 } ?: 0
        val names = (if (more != null) s.substring(0, more.range.first) else s).split(Regex(", and |, | and | & ")).map { it.trim().trimStart('@').trim('"', '.', ':') }.filter { it.isNotEmpty() }
        // A name is short. A sentence that got here by chance is not one.
        if (names.any { it.length > 32 || it.count { c -> c == ' ' } > 4 }) return emptyList<String>() to 0
        return names.filterNot { some.matches(it.lowercase()) } to names.size + extra
    }

    /** Together, by app and thing, the most people first. A name counts once; a bigger count from one notification stands for the names in it. */
    fun sum(all: List<Cheered>): List<CheerSum> = all.filter { !it.total }.groupBy { Triple(it.kind, it.pkg, it.what) }.map { (k, l) ->
        val names = l.sortedByDescending { it.at }.flatMap { it.who }.distinctBy { it.lowercase() }
        CheerSum(k.first, k.second, l.first().app, k.third, maxOf(names.size, l.maxOf { it.count }), names, l.maxOf { it.at })
    }.sortedWith(compareByDescending<CheerSum> { it.people }.thenByDescending { it.at })

    fun count(all: List<Cheered>, kind: Cheer) = sum(all).filter { it.kind == kind }.sumOf { it.people }

    private fun words(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"
    /** "Anna and Ben liked your video on TikTok", "5 people liked your reel on Instagram". */
    fun line(s: CheerSum): String {
        val who = when { s.people <= 2 && s.names.size == s.people -> s.names.joinToString(" and "); s.people == 1 -> "Someone"; else -> "${s.people} people" }
        val did = if (s.kind == Cheer.Follow) s.kind.did else "${s.kind.did} your ${s.what}"
        return "$who $did on ${s.app}"
    }

    /** What the helper says about what is new, or null when it isn't worth a word. [best]: today is already the most in a month. */
    fun news(fresh: List<Cheered>, best: Boolean): String? {
        val s = sum(fresh); val top = s.firstOrNull() ?: return null
        val rest = s.filter { it !== top }; val people = rest.sumOf { it.people }
        val tail = when { best -> "Your best day in a month!"; rest.size == 1 -> "And ${line(rest[0]).replaceFirstChar { if (rest[0].names.isEmpty()) it.lowercase() else it.toString() }}."; people > 0 -> "And $people more did something nice."; else -> "" }
        return "${line(top)}. $tail".trim()
    }

    /** The likes of each day since [from], as far as the notifications told. */
    fun days(all: List<Cheered>, zone: ZoneId, kind: Cheer = Cheer.Like): Map<LocalDate, Int> = all.filter { it.kind == kind && !it.total }.groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }.mapValues { (_, l) -> count(l, kind) }
    /** Whether today beats every other of the last thirty days. Only said with something to compare with: three other days, and five likes. */
    fun best(all: List<Cheered>, today: LocalDate, zone: ZoneId): Boolean { val d = days(all, zone); val n = d[today] ?: 0; val other = d.filterKeys { it < today && it >= today.minusDays(30) }; return n >= 5 && other.size >= 3 && other.values.all { it < n } }

    /** Who shows up most: on how many days or things each name cheered. */
    fun fans(all: List<Cheered>): List<Pair<String, Int>> = all.filter { !it.total && it.kind != Cheer.Follow }.flatMap { c -> c.who.map { it to Triple(c.kind, c.what, c.at / 86_400_000L) } }
        .groupBy { it.first.lowercase() }.map { (_, l) -> l.first().first to l.map { it.second }.distinct().size }.filter { it.second >= 2 }.sortedByDescending { it.second }

    private val asked = Regex("\\b(how many|who|did|has|have|any|anyone|anybody|show|what)\\b.*\\b(likes?|liked|followers?|followed|follow|subscribers?|subscribed|comments?|commented|shared|reposted)\\b|how (is|are|s) my (latest |new |last )?(video|videos|post|posts|reel|song|stuff|short)s? doing")
    /** Whether you ask about this. "Play songs I liked" is not. */
    fun asks(text: String): Boolean { val t = text.lowercase().replace('’', '\'').replace("'s", " s"); return asked.containsMatchIn(t) && !Regex("^(play|put on|open|call|text|send|remind)\\b").containsMatchIn(t) && Regex("\\b(my|me|i|anyone|anybody|new|today|yesterday|week)\\b").containsMatchIn(t) }

    /** The answer: title, more under it, and a row for each thing. */
    class Told(val title: String, val detail: String, val sums: List<CheerSum>)
    fun tell(text: String, all: List<Cheered>, now: Long, zone: ZoneId): Told {
        val t = text.lowercase(); val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate(); fun at(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
        val kinds = when { Regex("comment").containsMatchIn(t) -> listOf(Cheer.Comment); Regex("follow|subscri").containsMatchIn(t) -> listOf(Cheer.Follow); Regex("shared|repost").containsMatchIn(t) -> listOf(Cheer.Share); Regex("\\blike").containsMatchIn(t) -> listOf(Cheer.Like); else -> Cheer.entries }
        val spans = listOf(Triple(at(today), now + 1, "today"), Triple(at(today.minusDays(1)), at(today), "yesterday"), Triple(at(today.minusDays(6)), now + 1, "in the last 7 days"), Triple(at(today.minusDays(29)), now + 1, "in the last 30 days"))
        val asked = when { "yesterday" in t -> 1; "week" in t -> 2; "month" in t -> 3; else -> 0 }
        fun inside(i: Int) = all.filter { it.kind in kinds && it.at >= spans[i].first && it.at < spans[i].second }
        // Nothing today, and no day was named: the week instead, and it says so.
        val i = if (asked == 0 && "today" !in t && sum(inside(0)).isEmpty()) 2 else asked
        val s = sum(inside(i)); val label = spans[i].third
        val name = if (kinds.size == 1) kinds[0] else null
        if (s.isEmpty()) return Told("No ${name?.many ?: "news about your posts"} $label that I saw", "I count them from the notifications this phone gets, so an app has to send them.", emptyList())
        val title = if (name != null) "${words(s.sumOf { it.people }, name.one, name.many)} $label" else Cheer.entries.mapNotNull { k -> s.filter { it.kind == k }.sumOf { it.people }.takeIf { it > 0 }?.let { words(it, k.one, k.many) } }.joinToString(", ") + " $label"
        return Told(title, s.take(2).joinToString(". ") { line(it) } + ".", s)
    }
}
