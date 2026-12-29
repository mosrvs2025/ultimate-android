package app.ultimate.voice

import app.ultimate.ask.AskName
import app.ultimate.ask.AskText
import app.ultimate.ask.PhoneControl
import app.ultimate.ask.Quick
import app.ultimate.ask.QuickAsk
import java.util.Locale

/** Something said, as what to do about it. */
enum class WorkDo { Begin, End, On, How, /** An hour of the shift is for this. */ Plan }
sealed interface Say {
    /** Play music: in [app] when one was named, and [what] when a song, artist or station was. */
    data class Play(val app: AskName? = null, val what: String? = null) : Say
    data class Media(val key: MediaKey) : Say
    /** Louder or quieter by a step, or two for "way up". */
    data class Volume(val steps: Int) : Say
    /** Drive there. [saved] is a place kept in Drive's settings. */
    data class Go(val to: String, val saved: SavedPlace? = null) : Say
    data class Open(val app: AskName) : Say
    data class Control(val quick: Quick) : Say
    data class Note(val text: String) : Say
    /** Bring it up again at [at]; with no time it asks when. */
    data class Remind(val text: String, val at: java.time.LocalDateTime?, val again: app.ultimate.orb.Again) : Say
    data object Reminders : Say
    data class Call(val who: String) : Say
    data class Dash(val what: DashDo) : Say
    data class Tell(val what: TellMe) : Say
    /** The helper itself: put it away, or have it stay on screen. */
    data class Buddy(val show: Boolean) : Say
    /** Something about you that he should know. */
    data class Fact(val text: String) : Say
    /** What he wears, how he talks and what he is called. */
    data class Dress(val what: app.ultimate.orb.Dress) : Say
    /** The helper goes over to your other phone, the one called [to]. */
    data class Hop(val to: String) : Say
    /** Record the screen or film with the camera; null stops it. */
    data class Film(val what: app.ultimate.capture.Mode?, /** Only the last while, kept in memory. */ val rewind: Boolean = false) : Say
    /** Look at something with his camera. */
    data object Look : Say
    /** Off to bed. */
    /** The picture frame, on this phone. */ data object Frame : Say
    data object Night : Say
    data object Help : Say
    /** What the newest version of this app can do. */
    /** The report about the app and him, to read and send yourself. */
    data object Report : Say
    /** Into the home screen called [name], or the next one when it is empty. */
    data class Space(val name: String) : Say
    data object News : Say
    /** The day as a short film: today's, or yesterday's. */
    data class Episode(val yesterday: Boolean = false) : Say
    /** The seven breaths through the centers. */
    data object Rise : Say
    /** A page for your journal, or the journal itself when there are no words. */
    data class Journal(val text: String = "") : Say
    /** Going through the new things together. */
    data object Try : Say
    /** Where he is dressed, named and given his manners. */
    data object Wardrobe : Say
    data object Stop : Say
    /** None of the above: a question. The phone's own records are tried first, then an AI app is offered. */
    data class Question(val text: String) : Say
    /** Your shift. [job] is what you said you are on, [text] all of it, for when that is no job. */
    /** Keep this moment, with what you said about it; or [show] the ones kept. */
    data class Keep(val note: String = "", val show: Boolean = false) : Say
    /** Do something to your newest video, recording or photo. */
    data class Do(val make: app.ultimate.make.Make) : Say
    /** Several things to one file, and where it goes then. */
    data class Steps(val chain: app.ultimate.make.Chain) : Say
    /** "That" is whatever you just took, made, recorded or copied: send it [to] somewhere, or do [make] to it. */
    data class That(val to: String? = null, val make: app.ultimate.make.MakeDo? = null) : Say
    data class Work(val what: WorkDo, val job: String = "", val text: String = "", val from: Int = 0, val to: Int = 0) : Say
}

enum class MediaKey { Pause, Resume, Next, Previous }
enum class TellMe { Time, Date, Playing }
enum class SavedPlace { Home, Work }
enum class DashDo { Start, Stop, Keep, DriveMode }

/**
 * Reads a spoken request. Pure and quick, on the phone. Speech arrives without punctuation, with the filler people say, and with app names
 * misheard, so it looks for what the sentence does first and only then for the name in it.
 */
class VoiceParser(apps: List<AskName>) {
    private val named = apps.filter { it.label.length >= 2 }.map { it to norm(it.label) }.filter { it.second.isNotBlank() }.sortedByDescending { it.second.length }

    fun parse(said: String): Say {
        // "Hey Alfie, can you…": his name in front is how you call him, not part of what you want.
        val name = app.ultimate.orb.Called.now.lowercase(Locale.ROOT); val whole = clean(said)
        val t = listOf(name, "alfie").firstOrNull { it.isNotBlank() && whole.startsWith("$it ") }?.let { clean(whole.removePrefix("$it ")) }?.takeIf { it.isNotBlank() } ?: whole
        if (t.isBlank() || t in BYE) return Say.Stop
        if (HELP.matches(t)) return Say.Help
        if (NIGHT.matches(t)) return Say.Night
        if (FRAME.matches(t)) return Say.Frame
        val bare = t.removePrefix("alfie ").removePrefix("$name ")
        if (TRY.matches(bare)) return Say.Try
        if (NEWS.matches(bare)) return Say.News
        if (REPORT.matches(bare)) return Say.Report
        SPACE.matchEntire(bare)?.let { m -> return Say.Space(m.groupValues[1].trim().takeIf { it !in setOf("next", "other", "another", "different") }.orEmpty()) }
        if (WARDROBE.matches(bare)) return Say.Wardrobe
        if (app.ultimate.lens.Lens.asked(t)) return Say.Look
        if (Regex("(?:start |begin )?(?:record|recording|capture|screen record) ?(?:my |the |this )?(?:phone )?screen(?: recording)?|(?:start |begin |open )?(?:a |the )?screen (?:recording|recorder|record|capture)").matches(t)) return Say.Film(app.ultimate.capture.Mode.Screen)
        if (Regex("(?:start |begin )?(?:record|recording|film|filming|take|shoot)(?: a| the| some)?(?: background)? video(?: in the background| with the screen off)?|(?:start |begin )?filming(?: this| in the background| with the screen off)|film (?:this|in the background|with the screen off)|(?:start |open )?(?:the |a )?background (?:video|camera)(?: recorder| recording)?").matches(t)) return Say.Film(app.ultimate.capture.Mode.Camera)
        if (Regex("(?:turn on|switch on|start|begin|use) (?:the )?(?:screen )?rewind|turn (?:the )?(?:screen )?rewind on|(?:screen )?rewind(?: mode)? on").matches(t)) return Say.Film(app.ultimate.capture.Mode.Screen, rewind = true)
        if (Regex("(?:turn off|switch off|stop|end) (?:the )?(?:screen )?rewind|turn (?:the )?(?:screen )?rewind off").matches(t)) return Say.Film(null, rewind = true)
        if (Regex("(?:stop|end|finish) (?:filming|(?:the |my )?(?:screen|video|background)(?: video)? ?(?:recording|recorder)?|recording (?:the |my )?(?:screen|video))").matches(t)) return Say.Film(null)
        if (Regex("(?:what are|show|show me|list|read|read me|do i have any) ?(?:all )?(?:my )?reminders|my reminders").matches(t)) return Say.Reminders
        if (Regex("(?:go |you can )?(?:hide|disappear)(?: yourself| now)?|go to sleep|leave me alone|get off (?:my|the) screen|(?:put|take) yourself away").matches(t)) return Say.Buddy(false)
        if (Regex("(?:come back|come here|stay(?: here| with me| on (?:my|the) screen)?|show yourself|come out|wake up|don t (?:go|hide))").matches(t)) return Say.Buddy(true)
        app.ultimate.orb.DressTalk.read(t)?.let { return Say.Dress(it) }
        HOP.find(t)?.let { m -> return Say.Hop(m.groupValues.drop(1).first { it.isNotEmpty() }) }
        val a = first(said, t)
        if (a !is Say.Question) return a
        // "I need to call the bank", "let's head home": what comes after is the request.
        val rest = t.replace(EASY, ""); if (rest == t || rest.isBlank()) return a
        return first(tail(said, rest), rest).takeIf { it !is Say.Question && it !is Say.Open } ?: a
    }

    private fun first(said: String, t: String): Say {
        work(said, t)?.let { return it }
        // Only when every part of it is about one of your files, so it takes nothing from the rest.
        (app.ultimate.make.Chain.parse(t) ?: if (',' !in said) null else app.ultimate.make.Chain.parse(listed(said, t)))?.let { return Say.Steps(it) }
        EPISODE.matchEntire(t)?.let { return Say.Episode("yesterday" in t) }
        if (RISE.matches(t)) return Say.Rise
        journal(said, t)?.let { return it }
        keep(said, t)?.let { return it }
        app.ultimate.make.Make.parse(t)?.let { return Say.Do(it) }
        ThatWords.send(t)?.let { return Say.That(to = it) }
        ThatWords.make(t)?.let { return Say.That(make = it) }
        if (asks(t)) return tell(t) ?: volume(t) ?: go(t) ?: control(t) ?: dash(t) ?: loose(t) ?: Say.Question(strip(said))
        return dash(t) ?: tell(t) ?: media(t) ?: volume(t) ?: note(said, t) ?: call(t) ?: go(t) ?: play(t) ?: control(t) ?: open(t) ?: loose(t) ?: Say.Question(strip(said))
    }

    /** "Clean it up, write it down and copy it": a comma between two things to do is an "and". Those before the request ("Alfie, …") don't count. */
    private fun listed(said: String, t: String): String {
        val s = said.lowercase(Locale.ROOT); val from = s.indexOf(t.substringBefore(' ')).coerceAtLeast(0)
        return clean(s.substring(from).replace(Regex(",\\s*(?:and |then |and then )?"), " and "))
    }

    private fun work(said: String, t: String): Say? {
        if (Regex("(?:start|begin) (?:my |a |the )?(?:shift|work|work day|workday)|clock (?:me )?in|i m clocking in|i (?:m|just got) (?:here )?(?:at|to) work(?: now)?|i m starting (?:my shift|work)").matches(t)) return Say.Work(WorkDo.Begin)
        if (Regex("(?:end|finish|stop) (?:my |the )?(?:shift|work|work day|workday)|clock (?:me )?out|i m clocking out|i m (?:off|done with|done at|leaving) work(?: now)?|i m off the clock|my shift(?: is| s) over|i m done for the day").matches(t)) return Say.Work(WorkDo.End)
        if (Regex("(?:how s|how is|how was|show me|show|open) (?:my )?(?:shift|day at work|work day)(?: going)?|how long have i been at work|how many steps (?:(?:have i done |did i do |did i take |have i taken )?(?:at work|this shift|on my shift))(?: today)?|my shift").matches(t)) return Say.Work(WorkDo.How)
        Regex("^(?:i have|i ve got|i got|i m on|i m doing|they gave me|they have me on|put me on) (.+?) (?:from |at )(\\d{1,2})(?: ?00)?(?: (?:to|till|until|through) (\\d{1,2})(?: ?00)?)?(?: (?:pm|am|tonight|today|o clock))*$").find(digits(t))?.let { x ->
            val (what, a, b) = x.destructured; val f = a.toInt(); val e = b.toIntOrNull() ?: (f % 12 + 1); if (f in 1..23 && e in 1..24 && what.split(' ').size <= 3) return Say.Work(WorkDo.Plan, what, strip(said), f, e) }
        val m = Regex("^(?:i m|i am|they (?:have|got|put) me|i got put|put me|i m back|i m now|now i m) (?:now |back )?(?:on|doing) (?:the )?(.+?)(?: now| today| again)?$|^(?:switch(?:ing)?|change|move) me to (.+)$").find(t) ?: return null
        val job = m.groupValues.drop(1).first { it.isNotEmpty() }
        return if (job.split(' ').size > 3 || Regex("^(?:my way|it|that|this|the way|fire|hold|time|speaker|mute|vacation|holiday|home|well|good|great|fine|okay|ok)\\b").containsMatchIn(job)) null else Say.Work(WorkDo.On, tail(said, job), strip(said))
    }

    private val EPISODE = Regex("(?:(?:play|make|show|watch|start|create|open)(?: me)? )?(?:(?:today|yesterday)(?: ?'?s)? |my |the |an )?(?:latest )?episode(?: (?:of|for|about) (?:my day|today|yesterday|the day))?(?: please)?|(?:make|turn) (?:a )?(?:film|movie|episode)? ?(?:of|out of )?(?:my day|today|yesterday)(?: into (?:a |an )?(?:film|movie|episode))")
    private val RISE = Regex("(?:breathe|let s breathe|help me breathe|breathing)(?: with me| exercise)?|(?:balance|align|clear|go through|breathe through) (?:all )?(?:my |the )?(?:seven )?(?:chakras?|centers)|(?:start |do )?(?:a |the |my )?(?:chakra|guided) (?:breathing|meditation)|(?:start |do )?(?:a )?breathing exercise")

    private fun journal(said: String, t: String): Say? {
        if (Regex("(?:show|open|see|view|read)(?: me)? (?:my |the )?(?:journal|diary)|my (?:journal|diary)|(?:start|write|make|new|let me write)(?: me)?(?: a)?(?: new)? (?:journal|diary)(?: entry| page)?|(?:journal|diary) entry|(?:i want to |let me )?(?:write|journal)(?: in my (?:journal|diary))?|dear (?:diary|journal)").matches(t)) return Say.Journal()
        val m = Regex("^dear (?:diary|journal) (.+)$|^(?:add|write|put|save|note)(?: this| that)?(?: down)? (?:in|to|into) (?:my |the )?(?:journal|diary)(?: that)? (.+)$|^(?:new )?(?:journal|diary) entry (.+)$|^journal (?:this|that) (.+)$|^(?:add|write|put|save|note)(?: down)? (.+) (?:in|to|into) (?:my |the )(?:journal|diary)$").find(t) ?: return null
        return Say.Journal(tail(said, m.groupValues.drop(1).first { it.isNotEmpty() }).replaceFirstChar { it.uppercase() })
    }

    private fun keep(said: String, t: String): Say? {
        if (Regex("(?:show|open|see|view)(?: me)? (?:all )?(?:my |the )?(?:keepsakes?|saved moments?|moments)|my (?:keepsakes|moments|saved moments)").matches(t)) return Say.Keep(show = true)
        val m = Regex("^(?:please |can you |could you |hey )*(?:save|keep|remember|hold on to|hold onto|treasure) (?:this|the|that) moment(?: (?:for me|please|right now|now))?(?: (?:as|called|with(?: the)? note|because|it s|this is))?(?: (.+))?$|^remember this$").find(t) ?: return null
        return Say.Keep(m.groupValues[1].takeIf { it.isNotBlank() }?.let { tail(said, it).replaceFirstChar { x -> x.uppercase() } }.orEmpty())
    }

    private fun dash(t: String): Say? {
        val cam = "(?:the |my )?(?:dash ?cam(?:era)?|dash camera|car camera)"
        return when {
            Regex("(?:keep|save|clip|bookmark) (?:(?:that|this)(?: (?:clip|video|moment|one))?|it|the (?:last )?(?:clip|video|minute|moment|part))|(?:keep|save|clip) (?:the |that )?(?:last|past) (?:\\d+ |\\w+ |few |couple of )?(?:seconds?|minutes?|clip)|did you (?:get|see|catch) that").matches(t) -> Say.Dash(DashDo.Keep)
            Regex("(?:start|open|turn on|switch on|begin|launch|run) $cam(?: recording)?|(?:start |begin )?record(?:ing)? (?:the |my )?(?:drive|road|trip)|turn $cam on|start recording(?: the road)?|$cam on").matches(t) -> Say.Dash(DashDo.Start)
            Regex("(?:stop|end|close|turn off|switch off|finish) $cam(?: recording)?|turn $cam off|stop recording(?: the (?:road|drive))?|$cam off").matches(t) -> Say.Dash(DashDo.Stop)
            Regex("(?:start |open |go to |go into |enter |switch to |turn on |back to )?(?:the )?(?:drive|driving|car) mode|start (?:a |the |my )?(?:drive|driving|trip)|i m driving").matches(t) -> Say.Dash(DashDo.DriveMode)
            else -> null
        }
    }

    private fun tell(t: String): Say? = when {
        Regex("(?:what s |what is |tell me |do you have )?the time(?: is it)?|what time is it(?: now)?").matches(t) -> Say.Tell(TellMe.Time)
        Regex("(?:what s |what is |tell me )?(?:the |today s )date(?: today)?|what day is (?:it|today)(?: today)?").matches(t) -> Say.Tell(TellMe.Date)
        Regex("what(?: s| is) (?:this|that|playing|the name of this)(?: (?:song|track|music))?|what(?: s| is) this song called|what song (?:is|was) (?:this|that|playing)|who (?:sings|is singing) (?:this|that)|what am i listening to|name (?:that|this) (?:song|tune)").matches(t) && t !in setOf("what s that", "what s this", "what is that", "what is this") -> Say.Tell(TellMe.Playing)
        else -> null
    }

    private fun media(t: String): Say? = when {
        Regex("(?:pause|stop|hold|kill|cut)(?: (?:it|that|this|playing|playback|everything))?(?: (?:the |this |my )?(?:music|song|track|video|podcast|audio|playback|player))?|(?:shut|turn) (?:it|the music|that|the radio) off|shut up|be quiet|turn off (?:the )?(?:music|song|radio)").matches(t) -> Say.Media(MediaKey.Pause)
        Regex("(?:resume|unpause|continue|keep playing|carry on|play again)(?: (?:it|that|playing|the |my )*(?:music|song|track|video|podcast|it|playing)?)?|play(?: it)?|(?:press|hit) play|keep going").matches(t) -> Say.Media(MediaKey.Resume)
        Regex("(?:play |go to |skip to )?(?:the )?next(?: (?:song|track|one|video))?|skip(?: (?:it|this|that|ahead|forward))?(?: (?:song|track|one))?|(?:i )?(?:don t|do not) like this (?:song|one)|change (?:the )?(?:song|track)|another (?:song|one)").matches(t) -> Say.Media(MediaKey.Next)
        Regex("(?:play |go to |go back to )?(?:the )?(?:previous|last) (?:song|track|one)|go back(?: (?:a|one) (?:song|track))?|previous|play (?:that|it|this)(?: (?:song|one))? again|(?:re)?start (?:the |this )?(?:song|it) (?:over|again|from the (?:beginning|start|top))|replay(?: (?:it|that|this))?(?: song)?").matches(t) -> Say.Media(MediaKey.Previous)
        else -> null
    }

    private fun volume(t: String): Say? {
        val it = "(?:it|this|that|the (?:music|sound|volume|song|audio|radio)|my music|music|volume|sound)"
        val lot = Regex("\\b(?:way|a lot|much|more|really)\\b").containsMatchIn(t); val n = if (lot) 4 else 2
        val s = t.replace(Regex("\\b(?:way|a lot|much|a (?:little|bit|tad)(?: bit)?|some more|more|really|little)\\b"), " ").replace(Regex("\\s+"), " ").trim()
        return when {
            Regex("turn $it up|turn up $it|(?:make $it )?louder|(?:raise|increase|crank(?: up)?|pump up|bump up) $it(?: up)?|(?:volume|sound|music) up|i can t hear(?: (?:it|this|that|anything|the music))?|it s too quiet|too quiet").matches(s) -> Say.Volume(n)
            Regex("turn $it down|turn down $it|(?:make $it )?(?:quieter|softer|lower)|(?:lower|decrease|reduce) $it|(?:volume|sound|music) down|(?:it s |that s )?too loud").matches(s) -> Say.Volume(-n)
            else -> null
        }
    }

    private fun remind(said: String, rest: String): Say? {
        val f = app.ultimate.orb.RemindWhen.read(digits(rest), java.time.LocalDateTime.now())
        if (f.text.isBlank()) return null
        // The words as you said them, with their capitals.
        val text = if (f.at == null) tail(said, rest) else tail(said, f.text).let { x -> if (x != f.text) x else { val was = said.split(Regex("[\\s,.]+")).associateBy { it.lowercase(Locale.ROOT) }; f.text.split(' ').joinToString(" ") { was[it] ?: it } } }
        return Say.Remind(text, f.at, f.again)
    }

    private fun note(said: String, t: String): Say? {
        Regex("^(?:set|make|add|create|give me) (?:me )?a reminder (?:to|for|about|that)? ?(.+)$").find(t)?.let { return remind(said, it.groupValues[1]) }
        val m = Regex("^(?:make |take |write |add |leave )?(?:me )?(?:a )?(?:note|notes)(?: (?:to self|that says|saying|that|to|about|of))? (.+)$|^(?:write|jot)(?: this| that)? down(?: that)? (.+)$|^(?:remember|remind me|don t (?:let me )?forget)(?: that| to| about)? (.+)$").find(t) ?: return null
        val rest = m.groupValues.drop(1).first { it.isNotEmpty() }
        // "Remember where I parked?" asks; it doesn't tell.
        if (Regex("^(?:where|when|what|who|how)\\b").containsMatchIn(rest)) return null
        Regex("^in (.+?(?:minutes?|hours?|seconds?))$").find(digits(rest))?.let { x -> (QuickAsk.of("timer " + x.groupValues[1]) as? Quick.Timer)?.let { return Say.Control(it) } }
        if (Regex("^(?:remind me|don t let me forget|don t forget to)\\b").containsMatchIn(t)) return remind(said, rest)
        // "Remember to" is a note, unless you said when.
        if (t.startsWith("remember to ")) (remind(said, rest) as? Say.Remind)?.takeIf { it.at != null }?.let { return it }
        return Say.Note(tail(said, rest))
    }

    private fun call(t: String): Say? {
        val m = Regex("^(?:call|phone|ring|dial|give)(?: up)? (?:my )?(.+?)(?: a (?:call|ring))?(?: (?:on speaker|on the phone|for me))?$").find(t) ?: return null
        val who = m.groupValues[1]
        return if (who.split(' ').size > 4 || t.startsWith("give") && " a call" !in t && " a ring" !in t || who in setOf("it", "that", "a", "me")) null else Say.Call(who)
    }

    private fun go(t: String): Say? {
        // "I have an easy way to turn that off", "there's no way to know", "I drive to school every day": talk, not a place to go.
        if (Regex("\\b(?:a|an|any|no|some|another|only|every)(?: \\w+){0,2} way to\\b|\\bway to (?:go|be|do|get(?! to)|turn|make|stop|fix|say|tell|use|have|see|find|keep|save|learn|put|take|start|open|close|send|watch|play|know|change|live|die|look|think)\\b|^(?:so |and |well )?(?:i|we|he|she|they|you)(?: usually| always| often| normally)? (?:drive|head) to\\b").containsMatchIn(t)) return null
        Regex("^.*\\b(?:directions|route|way|navigate|drive|head(?:ing)?) (?:to|towards) (?:the (?:nearest|closest) )?(.+)$").find(t)?.takeIf { !asks(t) || Regex("^(?:what s|what is|how do i|where s|which is) (?:get|the (?:best|fastest|quickest|way))").containsMatchIn(t) && Regex("^(?:the |a |my |\\d|get to )").containsMatchIn(it.groupValues[1]) }?.let { x ->
            val to = x.groupValues[1].removePrefix("get to ").removePrefix("the nearest ").removePrefix("the closest "); if (!Regex("^(?:my |the )?(?:home|house|work|office|bed|sleep)$").matches(to) && !Regex("^i\\b.*\\b(?:have|had|did)\\b").containsMatchIn(t)) return exact(to)?.let { Say.Open(it) } ?: Say.Go(to)
        }
        Regex("^(?:find|look for|search for|show me|i need|where s|where is|is there)(?: me| us)? (?:the |a |an |some )?(.+ (?:nearby|near me|close by|around here|near here))$").find(t)?.let { return Say.Go(it.groupValues[1]) }
        val m = Regex("^(?:navigate me|navigate us|navigate|directions?|route|get to|get directions|get me directions|give me directions|show me (?:directions|the way)|take me|take us|bring me|bring us|drive me|drive us|drive|get me|get us|let s go|go|head|how do i get|i (?:want|need) to go|start navigation|navigation|find (?:me )?(?:a |an |the )?(?:way|route))(?: back)?(?: (?:to|for|towards))? (.+)$").find(t)
            ?: Regex("^(?:find|where s|where is|show me|i need|is there)(?: me)? (?:the |a |an |some )?((?:nearest|closest) .+|(?:gas(?: station)?|coffee|food|parking|charger|charging station|ev charger|pharmacy|atm|restroom|bathroom)(?: (?:nearby|near me|close by|around here|near here))?)$").find(t) ?: return null
        val to = m.groupValues[1].replace(Regex("^(?:the )?(?:to|for) "), "").replace(Regex(" (?:on|in|with|using) (?:google )?maps$| (?:on|with) waze$| please$| now$"), "").trim()
        if (to.isBlank() || Regex("^(?:up|out|down|off|a|an|some|something|another|more|help)\\b").containsMatchIn(to) || to in setOf("back", "it", "that", "there", "mode", "mode on", "away")) return null
        if (Regex("^(?:my )?(?:home|house|place|my home|my house|my place)$").matches(to)) return Say.Go("home", SavedPlace.Home)
        if (Regex("^(?:my |the )?(?:work|office|job)$").matches(to)) return Say.Go("work", SavedPlace.Work)
        // "Go to Spotify", "take me to settings": an app, not a place.
        if (Regex("^(?:go|take me|get me|head)\\b").containsMatchIn(t)) exact(to)?.let { return Say.Open(it) }
        return Say.Go(to.replace(Regex("^(?:the )?(?:nearest|closest) "), ""))
    }

    private fun play(t: String): Say? {
        Regex("^(?:put|throw|turn) (?:the |some |my )?(.+) on$").find(t)?.let { x -> music(x.groupValues[1])?.let { return Say.Play(it) } }
        val m = Regex("^(?:play|put on|throw on|listen to|i (?:want|wanna|would like) (?:to )?(?:listen to|hear|play)|start(?: playing)?|let me hear|let s (?:listen to|hear|play)|queue(?: up)?|turn on)(?: me)?(?: (?:some|a|my|the))? (.+)$").find(t) ?: return null
        if (Regex("^(?:that|this|the|a|another|the same)? ?(?:different|other|same|new|next|last)? ?(?:one|song|track)(?: again)?$").matches(m.groupValues[1])) return loose(t)
        val verb = t.substringBefore(m.groupValues[1]); val loose = Regex("^(?:start|turn on) ").containsMatchIn(verb) && "playing" !in verb
        val body = m.groupValues[1].replace(Regex(" (?:for me|please|now)$"), "").trim()
        Regex("^(?:(.+?) )?(?:on|in|from|with|using|through|via) (?:the |my )?(.+?)(?: app)?$").find(body)?.let { x ->
            music(x.groupValues[2])?.let { a -> return Say.Play(a, x.groupValues[1].takeIf { w -> w.isNotBlank() && !generic(w) }?.removePrefix("some ")) }
        }
        Regex("^(.+?) (?:songs?|music|playlist)$").find(body)?.let { x -> music(x.groupValues[1])?.let { return Say.Play(it) } }
        val whole = body.removeSuffix(" app").removeSuffix(" music")
        music(whole)?.let { return Say.Play(it) }
        if (generic(body)) return Say.Play()
        if (loose) return null
        return Say.Play(null, body)
    }

    private fun control(t: String): Say? {
        if (Regex("(?:dim|darken) (?:the |my )?(?:screen|display|phone)").matches(t)) return Say.Control(Quick.Controls(listOf(PhoneControl.Brightness), 20, exact = true))
        if (Regex("(?:brighten) (?:the |my )?(?:screen|display|phone)").matches(t)) return Say.Control(Quick.Controls(listOf(PhoneControl.Brightness), 80, exact = true))
        val said = digits(t).replace(Regex("^(?:kill|cut|shut off|shut) (?:the |my )?(?=flashlight|torch|light)"), "turn off ").replace(" my alarm", " an alarm").replace(Regex("^((?:set )?(?:an )?alarm.*\\d ?[ap]m) (?:tomorrow|today|tonight)(?: morning| evening)?$"), "$1").replace(Regex("^(?:what s|what is|how much is|calculate|work out) "), "").let { d -> if (Regex("\\b(?:alarm|wake|get me up)\\b").containsMatchIn(d)) d.replace("get me up", "wake me up").replace(Regex("\\b(\\d{1,2}) ([0-5]\\d)\\b"), "$1:$2") else d }
        val q = QuickAsk.of(said) ?: return null
        // A sum needs a sum; a name on its own ("light") is not something to switch by voice.
        return when (q) {
            is Quick.Controls -> if (q.exact && (q.value != null || q.on != null || Regex("^(?:open|show|toggle|dim|mute)\\b").containsMatchIn(t) || t in setOf("silent", "vibrate", "do not disturb", "brighter", "flashlight", "torch"))) Say.Control(q.copy(value = q.value ?: when { t.startsWith("dim") -> 20; t == "brighter" -> 80; else -> null })) else null
            else -> Say.Control(q)
        }
    }

    private fun open(t: String): Say? {
        val m = Regex("^(?:open|launch|show me|show|go to|switch to|bring up|pull up|start|run|use)(?: up)?(?: (?:the|my))? (.+?)(?: app)?$").find(t)
        val name = m?.groupValues?.get(1) ?: return exact(t)?.let { Say.Open(it) }
        return exact(name)?.let { Say.Open(it) } ?: if (Regex("^(?:open|launch|switch to|pull up|bring up)\\b").containsMatchIn(t)) near(name, named)?.let { Say.Open(it) } else null
    }

    /** Starts like a question, so it's never taken for an order by a word or two in it. */
    private fun asks(t: String) = Regex("^(?:who|what|whats|when|where|why|how|which|whose|is|are|am|was|were|does|do|did|has|have|had|should|tell me)\\b").containsMatchIn(t) && !Regex("^(?:do not|do a|have a)\\b").containsMatchIn(t)

    /** Said some other way: what it most looks like, and only when that is clear. */
    private fun loose(t: String): Say? {
        val n = Regex("\\b(\\d{1,3})\\b").find(digits(t))?.groupValues?.get(1)?.toInt()?.takeIf { it in 0..100 }
        if (n != null && !asks(t)) for ((word, c) in listOf("volume" to PhoneControl.Volume, "sound" to PhoneControl.Volume, "brightness" to PhoneControl.Brightness)) if (" $word" in " $t") return Say.Control(Quick.Controls(listOf(c), n, exact = true))
        val app = named.firstOrNull { (a, l) -> a.id in app.ultimate.drive.MusicApp.KNOWN && " $l " in " $t " }?.first
        if (app != null && !asks(t) && Regex("\\b(?:play|put|start|hear|listen|music|want|songs?|gimme|give|get|playing)\\b").containsMatchIn(t)) return Say.Play(app)
        if (Regex("(?:save|keep|clip) (?:that|this|it)$").containsMatchIn(t) && !asks(t)) return Say.Dash(DashDo.Keep)
        // About something else altogether, whatever the rest sounds like.
        if (t.split(' ').size > 10 || Regex("\\b(?:flashlight|lights?|torch|timer|alarm|wifi|bluetooth|tv|game|movie|photos?|messages?|text|email|phone|heat|ac|window|windows|door)\\b").containsMatchIn(t)) return null
        val (what, sure) = VoiceModel.one.read(t)
        val needs = when (what) { VoiceModel.Do.Home -> "home|house"; VoiceModel.Do.Work -> "work|office|job"; VoiceModel.Do.Start, VoiceModel.Do.Stop -> "dash|dashcam|camera|cam|record|recording|film|filming|roll"
            VoiceModel.Do.Play -> "music|song|songs|tunes?|playlist|something|anything|whatever|beats"; VoiceModel.Do.Drive -> "drive|driving|car|road|leaving"; else -> null }
        if (sure < (if (asks(t)) 0.8f else 0.6f) || needs != null && !Regex("\\b(?:$needs)\\b").containsMatchIn(t)) return null
        return when (what) {
            VoiceModel.Do.Pause -> Say.Media(MediaKey.Pause); VoiceModel.Do.Resume -> Say.Media(MediaKey.Resume); VoiceModel.Do.Next -> Say.Media(MediaKey.Next); VoiceModel.Do.Previous -> Say.Media(MediaKey.Previous)
            VoiceModel.Do.Up -> Say.Volume(2); VoiceModel.Do.Down -> Say.Volume(-2); VoiceModel.Do.Play -> Say.Play()
            VoiceModel.Do.Home -> Say.Go("home", SavedPlace.Home); VoiceModel.Do.Work -> Say.Go("work", SavedPlace.Work)
            VoiceModel.Do.Start -> Say.Dash(DashDo.Start); VoiceModel.Do.Stop -> Say.Dash(DashDo.Stop); VoiceModel.Do.Keep -> Say.Dash(DashDo.Keep); VoiceModel.Do.Drive -> Say.Dash(DashDo.DriveMode)
            VoiceModel.Do.Ask -> null
        }
    }

    private fun exact(name: String): AskName? { val n = norm(name); return named.firstOrNull { it.second == n }?.first ?: heard(n) }
    /** An app after "play" or "on": close is good enough there, so a misheard name still works. */
    private fun music(name: String): AskName? = exact(name) ?: near(name, named.filter { it.first.id in app.ultimate.drive.MusicApp.KNOWN })
    /** Names speech turns into other words. */
    private fun heard(n: String): AskName? = HEARD.entries.firstOrNull { n in it.value }?.let { h -> named.firstOrNull { it.first.id == h.key }?.first }
    private fun near(name: String, from: List<Pair<AskName, String>>): AskName? {
        val n = norm(name).replace(" ", ""); if (n.length < 4) return null
        return from.map { it.first to edits(n, it.second.replace(" ", "")) }.filter { (a, d) -> d <= if (minOf(n.length, a.label.length) >= 7) 2 else 1 }.minByOrNull { it.second }?.first
    }

    companion object {
        private val BYE = setOf("stop", "cancel", "never mind", "nevermind", "nothing", "forget it", "close", "go away", "that s all", "that s it", "i m good", "all good", "all set", "we re good", "thanks", "thank you", "no thanks", "bye", "goodbye", "no")
        private val EASY = Regex("^(?:(?:i|we) (?:really )?(?:need|want|have|got|wanna|gotta|would like|d like)(?: to)?|i m gonna|let s|lets|let me|show me how to|you can|you should|it s time to|time to|(?:can|could) (?:we|you)|how about(?: we)?|why don t (?:we|you)|oh|oh my god|omg|whoa|wow|yeah|yes|sure|gimme|give me)(?: |$)")
        private val HOP = Regex("^(?:go|jump|hop|fly|run|travel|teleport|move|pop|head)(?: over)? (?:to|onto|on) ((?:my |the )?(?:other |spare |old |second )(?:phone|one|device|flip|fold|tablet)|(?:my |the )?(?:galaxy )?(?:z )?(?:flip|fold|tablet)(?: ?\\d)?)(?: now| please)?$|^visit (my .+|the .+)$")
        private val FRAME = Regex("(?:start|open|show|show me|turn on|be|become|turn into|make this(?: phone)?) (?:a |the |my )?(?:living |photo |picture )?frame|(?:show me |show |play )(?:my |the )?(?:photo|picture)s? ?(?:frame|slide ?show)|living frame|(?:photo|picture) frame")
        private val NIGHT = Regex("(?:say )?(?:good ?night|night night|nighty night|sleep well|sweet dreams)(?: (?:alfie|alfy|alphie|alfred|buddy|everyone))?|(?:i m |i am )?(?:going|heading|off|about to go) (?:off )?to (?:bed|sleep)|(?:it s )?(?:time for bed|bed ?time)")
        private val SPACE = Regex("(?:please )?(?:go|switch|change|turn|move|jump|swap)(?: me)?(?: back)?(?: over)? (?:to |into )?(?:(?:my|the|a|an) )?(.{1,24}?)(?: home)? (?:space|home ?screen|home page)")
        private val REPORT = Regex("(?:run|make|give me|show me|create|open|write|get me|i want|build)(?: me)? (?:a |the |my |your |another )?(?:usage |app |alfie |feedback )?report(?: (?:on|about|for) (?:you|yourself|alfie|the app|this app|claude))?")
        private val NEWS = Regex("(?:so )?(?:what s|what is|whats|anything|tell me what s|show me what s) new(?: (?:with you|in (?:here|the app|this app|this version|this update|the (?:new|latest|last) (?:version|update)|ultimate)|with (?:the app|this app|ultimate|this update)|today|now))?|what (?:changed|did you (?:learn|get)|can you do now)(?: in (?:the|this)(?: new| latest| last)? (?:update|version))?|what s in (?:the|this)(?: new| latest| last)? (?:update|version)|(?:what are|show me|tell me about) (?:the |your )?(?:new|latest) (?:features|things|stuff|updates?)|what version (?:are you|is this|am i on)|release notes")
        private val TRY = Regex("(?:try|test) (?:it|things|stuff|everything|(?:the |some )?new (?:things|stuff|features|ones?))(?: out)?(?: with (?:me|you))?|what (?:should|can|could) i (?:try|test)(?: out)?(?: (?:next|first|now|today))?|what (?:haven t i|have i not) (?:tried|tested)(?: yet)?|what s (?:left|next) to (?:try|test)")
        private val WARDROBE = Regex("(?:(?:where|how) (?:can|do|could|would) i|(?:can|could|let me|let s|i want to|i wanna|i d like to)(?: i)?) (?:customi[sz]e|dress(?: up)?|style|redesign|change) (?:you|him|alfie|(?:your|his|alfie s) (?:look|looks|outfit|outfits|clothes|style|hat|color|colour|face|personality|appearance))(?: up)?|(?:open |show me |show |go to |where is |where s )?(?:your|his|the|alfie s) (?:wardrobe|closet|outfits|clothes)|customi[sz]e (?:you|yourself|him|alfie)|(?:dress|style) (?:you|him|alfie)(?: up)?|(?:open )?wardrobe")
        private val HELP = Regex("help(?: me)?|what can (?:you|i) (?:do|say|ask)(?: (?:you|for me))?|what do you do|how do you work")
        private val HEARD = mapOf("com.suno.android" to setOf("suno", "sue no", "soon oh", "su no", "sunoh", "sono", "suna", "soono", "sue know", "soon o", "sooner", "suno ai", "uno", "sudo", "sumo", "tsuno", "juno", "sue now"),
            "com.google.android.youtube" to setOf("you tube", "u tube", "youtube", "yt"), "com.google.android.apps.youtube.music" to setOf("you tube music", "youtube music", "yt music"),
            "com.spotify.music" to setOf("spot if i", "spotty fi", "spotify"), "com.google.android.apps.maps" to setOf("google maps", "maps"))
        private fun generic(w: String) = Regex("(?:some |my |the |a )?(?:music|song|songs|tunes|something|anything|a song|audio|playlist|something (?:good|nice|chill))(?: (?:please|now|for me))?").matches(w)

        fun norm(t: String) = AskText.plain(t).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        /** The words, without the politeness and hesitation around them. */
        fun clean(said: String): String {
            var t = said.lowercase(Locale.ROOT).replace(Regex("['’]"), " ").replace(Regex("[^\\p{L}\\p{N}%.:+*/-]+"), " ").replace(Regex("[.:](?!\\d)"), " ").replace(Regex("\\s+"), " ").trim()
            var before: String
            do { before = t; t = t.replace(LEAD, "").replace(TAIL, "").trim() } while (t != before)
            return t
        }
        private val LEAD = Regex("^(?:hey|hi|hello|ok|okay|yo|um|uh|uhm|so|and|well|alright|all right|now|just|please|ultimate|can you|could you|would you|will you|can we|can i|could i|i want you to|i need you to|i d like you to|i would like you to|go ahead and|try to|help me|quickly|actually|nah|nope|yeah|like|bro|dude|man)(?: |$)")
        private val TAIL = Regex("(?:^| )(?:please|for me|thanks|thank you|right now|real quick|dude|bro|man|okay|ok|you know)$")
        /** What was said without the lead-in, in its own spelling, for passing on. */
        fun strip(said: String): String { val c = clean(said); return if (c.isBlank()) said.trim() else tail(said, c) }
        /** The last words of [said] that [rest] is made of, with their capitals and commas kept. */
        internal fun tail(said: String, rest: String): String {
            val n = rest.split(' ').size; val w = said.trim().split(Regex("\\s+"))
            for (k in n downTo 1) for (end in w.size downTo (w.size - 3).coerceAtLeast(k)) { val part = w.subList(end - k, end).joinToString(" "); if (clean(part) == rest || bare(part) == rest) return part.trim(',', '.', ' ') }
            return rest
        }
        private fun bare(t: String) = t.lowercase(Locale.ROOT).replace(Regex("['’]"), " ").replace(Regex("[^\\p{L}\\p{N}%.:+*/-]+"), " ").replace(Regex("[.:](?!\\d)"), " ").replace(Regex("\\s+"), " ").trim()

        private val ONES = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
        private val TENS = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90)
        /** "twenty five minutes" as "25 minutes", "half an hour" as "30 minutes". */
        fun digits(t: String): String {
            var s = t.replace(Regex("\\bhalf an hour\\b|\\ba half hour\\b"), "30 minutes").replace(Regex("\\ban hour and a half\\b"), "90 minutes").replace(Regex("\\b(?:an|one) hour\\b"), "1 hour").replace(Regex("\\ba minute\\b"), "1 minute").replace(Regex("\\ba hundred\\b|\\bone hundred\\b"), "100")
                .replace(Regex("\\bmax(?:imum)?$"), "100").replace(Regex("\\bhalf(?: ?way)?$"), "50").replace(Regex("\\b([ap])\\.? m\\.?(?= |$)"), "$1m").replace(Regex("\\b([ap])\\.m\\.?"), "$1m")
            s = s.replace(Regex("\\b(${TENS.keys.joinToString("|")})(?: (${ONES.subList(1, 10).joinToString("|")}))?\\b")) { m -> (TENS.getValue(m.groupValues[1]) + (m.groupValues[2].takeIf { it.isNotEmpty() }?.let(ONES::indexOf) ?: 0)).toString() }
            s = s.replace(Regex("\\b(${ONES.drop(1).joinToString("|")})\\b")) { ONES.indexOf(it.value).toString() }
            return s.replace(Regex("(\\d+) times (\\d+)"), "$1*$2").replace(Regex("(\\d+) plus (\\d+)"), "$1+$2").replace(Regex("(\\d+) minus (\\d+)"), "$1-$2").replace(Regex("(\\d+) divided by (\\d+)"), "$1/$2").replace(Regex("(\\d+) percent"), "$1%")
        }

        fun edits(a: String, b: String): Int {
            var p = IntArray(b.length + 1) { it }
            for (i in 1..a.length) { val c = IntArray(b.length + 1); c[0] = i; for (j in 1..b.length) c[j] = minOf(c[j - 1] + 1, p[j] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); p = c }
            return p[b.length]
        }
    }
}
