package app.ultimate

import app.ultimate.ask.AskName
import app.ultimate.ask.Quick
import app.ultimate.voice.DashDo
import app.ultimate.voice.MediaKey
import app.ultimate.voice.SavedPlace
import app.ultimate.voice.Say
import app.ultimate.voice.VoiceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Requests as speech recognition writes them down: no punctuation, fillers, names misheard. Written by the developer, so real use will differ. */
class VoiceParserTest {
    private val suno = AskName("com.suno.android", "Suno"); private val yt = AskName("com.google.android.youtube", "YouTube"); private val spotify = AskName("com.spotify.music", "Spotify")
    private val maps = AskName("com.google.android.apps.maps", "Maps"); private val discord = AskName("com.discord", "Discord"); private val gmail = AskName("gm", "Gmail")
    private val parser = VoiceParser(listOf(suno, yt, spotify, maps, discord, gmail, AskName("clock", "Clock"), AskName("cam", "Camera"), AskName("set", "Settings"), AskName("ph", "Photos"), AskName("chrome", "Chrome")))

    private fun kind(s: Say): String = when (s) {
        is Say.Play -> "play ${s.app?.label ?: "-"} ${s.what ?: "-"}"; is Say.Media -> s.key.name; is Say.Volume -> if (s.steps > 0) "up" else "down"; is Say.Go -> "go ${s.saved?.name ?: s.to}"
        Say.News -> "news"; Say.Report -> "report"; is Say.Space -> "space ${s.name}"; Say.Try -> "try"; Say.Rise -> "rise"; is Say.Episode -> "episode"; is Say.Journal -> "journal ${s.text}"; is Say.Steps -> "steps"; Say.Wardrobe -> "wardrobe"; Say.Night -> "night"; Say.Frame -> "frame"; Say.Look -> "look"; is Say.That -> "that ${s.to ?: s.make}"; is Say.Hop -> "hop ${s.to}"; is Say.Dress -> "dress ${s.what}"; is Say.Fact -> "fact ${s.text}"; is Say.Film -> "film ${s.what ?: "stop"}"; is Say.Do -> "make ${s.make.of} ${when (val d = s.make.what) { is app.ultimate.make.MakeDo.Fit -> "${d.mb} ${d.place ?: "-"}"; else -> d.toString() }}"; is Say.Keep -> if (s.show) "moments" else "keep ${s.note}".trim(); is Say.Work -> "work ${s.what} ${s.job}".trim(); is Say.Open -> "open ${s.app.label}"; is Say.Note -> "note ${s.text}"; is Say.Call -> "call ${s.who}"; is Say.Dash -> "dash ${s.what}"; is Say.Tell -> "tell ${s.what}"; is Say.Remind -> "remind ${s.text.lowercase()} ${if (s.at == null) "when" else s.again.name.lowercase()}"; Say.Reminders -> "reminders"; is Say.Buddy -> if (s.show) "stay" else "hide"; Say.Help -> "help"; Say.Stop -> "bye"; is Say.Question -> "?"
        is Say.Control -> when (val q = s.quick) { is Quick.Timer -> "timer ${q.seconds}"; is Quick.Alarm -> "alarm ${q.hour}:${q.minute}"; is Quick.Sum -> "sum ${q.answer}"; is Quick.Controls -> "set ${q.list[0].name} ${q.value ?: q.on}" }
    }

    private val known = """
run a report|report
go to my work space|space work
switch to the evening home screen|space evening
go to my next space|space 
switch to my home space|space home
give me the report for Claude|report
make me a report on yourself|report
goodnight alfie|night
What's new|news
hey alfie what's new?|news
what's new with you|news
What's new in this version|news
what can you do now|news
what version is this|news
where do I customize you|wardrobe
how do I change your outfit|wardrobe
open your wardrobe|wardrobe
can I dress you up|wardrobe
what's new in the war in ukraine|?
Good night!|night
okay I'm going to bed|night
make that last video fit discord|make Video 10 Discord
hey alfie can you make my last video fit discord|make Video 10 Discord
Alfie, play Suno|play Suno -
Hey, can you make my last video fit on Discord please?|make Video 10 Discord
get my last screen recording ready for discord|make Screen 10 Discord
make that video under 50 megs|make Video 50 -
compress my latest video to 25 mb|make Video 25 -
get my last video ready for email|make Video 25 email
shrink my last screen recording|make Screen Smaller
make my last photo smaller|make Photo Smaller
pull the sound out of my last video|make Video Sound
turn that video into an mp3|make Video Sound
write down what i said in my last recording|make Voice Words
transcribe my last voice memo|make Voice Words
save that video|dash Keep
save this moment|keep
hey can you save this moment please|keep
remember this moment|keep
remember this|keep
save this moment first snow|keep First snow
Keep this moment, because Dad laughed.|keep Dad laughed
show me my moments|moments
open my keepsakes|moments
keep that clip|dash Keep
play suno|play Suno -
play some music on suno|play Suno -
hey can you play sue no|play Suno -
put on suno please|play Suno -
play sooner|play Suno -
play drake on spotify|play Spotify drake
play lofi beats on youtube|play YouTube lofi beats
play some music|play - -
play something|play - -
play bohemian rhapsody|play - bohemian rhapsody
i want to listen to suno|play Suno -
um can you put on some tunes|play - -
start suno|play Suno -
pause|Pause
pause the music|Pause
stop the music|Pause
Stop playing music.|Pause
resume|Resume
keep playing|Resume
next song|Next
skip this song|Next
skip|Next
i don't like this song|Next
go back a song|Previous
play the last song|Previous
turn it up|up
turn up the music a little|up
turn the volume way up|up
it's too loud|down
turn it down a bit please|down
louder|up
volume 40|set Volume 40
set the volume to fifty percent|set Volume 50
mute|set Volume 0
take me home|go Home
let's go home|go Home
navigate to work|go Work
take me to the nearest gas station|go gas station
directions to costco|go costco
navigate to 123 main street|go 123 main street
okay take me to target on google maps|go target
find me some coffee nearby|go coffee nearby
how do i get to the airport|go the airport
start the dash cam|dash Start
start recording|dash Start
stop the dashcam|dash Stop
save that|dash Keep
keep the last minute|dash Keep
hey save that clip please|dash Keep
start drive mode|dash DriveMode
i'm driving|dash DriveMode
open discord|open Discord
open up gmail|open Gmail
go to settings|open Settings
launch the camera app|open Camera
call mom|call mom
can you call my dad|call dad
give sarah a call|call sarah
set a timer for ten minutes|timer 600
timer 5 minutes|timer 300
set a timer for half an hour|timer 1800
set an alarm for 7 am|alarm 7:0
wake me up at 6:30|alarm 6:30
turn on the flashlight|set Flashlight true
turn off the flashlight|set Flashlight false
turn on bluetooth|set Bluetooth true
dim the screen|set Brightness 20
make a note to buy milk|note buy milk
remind me to call the dentist|remind call the dentist when
remind me to call the dentist at five|remind call the dentist once
remind me in twenty minutes to check the oven|remind check the oven once
remind me every morning to stretch|remind stretch daily
set a reminder for tomorrow to pay rent|remind pay rent once
what are my reminders|reminders
remember that I parked on level 3|note I parked on level 3
note pick up Sam at 5|note pick up Sam at 5
what's 15 percent of 80|sum 12
what is 12 times 9|sum 108
where did i park|?
do you remember where i parked|?
how was my last drive|?
how many potholes did i hit today|?
did sarah text me|?
read my messages|?
what did i copy yesterday|?
how much battery do i have left|?
who won the game last night|?
what's the weather tomorrow|?
how long until my next meeting|?
what song is this|tell Playing
what song was that|tell Playing
what time is it|tell Time
what's the date today|tell Date
stop|bye
never mind|bye
what can you do|help
hide|hide
please go hide|hide
go to sleep|hide
come back|stay
stay on my screen|stay
""".trim().lines().map { it.substringBefore('|') to it.substringAfter('|') }

    @Test fun whatPeopleSay() {
        val known = known + since + second + third + fourth + fifth
        val wrong = known.mapNotNull { (say, want) -> val got = kind(parser.parse(say)); if (got == want) null else "\"$say\" wanted $want, got $got" }
        println("VOICE SCORE known ${known.size - wrong.size}/${known.size}"); assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /** Kept aside for the first measurement (35 of 39 right), and part of the rules since. */
    private val since = """
yo put suno on|play Suno -
i wanna hear some taylor swift|play - taylor swift
could you play my playlist on spotify|play Spotify -
play the new kendrick album on youtube|play YouTube new kendrick album
play my music|play - -
next|Next
skip to the next one|Next
hold the music|Pause
make it louder|up
crank it up|up
lower the volume|down
turn the brightness to 30|set Brightness 30
drive me home please|go Home
how do i get home|go Home
get me to the office|go Work
i need to go to walmart|go walmart
where's the closest starbucks|go starbucks
is there parking near me|go parking near me
turn the dash cam on|dash Start
record my drive|dash Start
clip that|dash Keep
save the last 30 seconds|dash Keep
switch to chrome|open Chrome
pull up my photos|open Photos
phone jessica|call jessica
ring my wife|call wife
set a twenty five minute timer|timer 1500
wake me at 5 45 am|alarm 5:45
set an alarm for eight thirty|alarm 8:30
turn off wifi|set Wifi false
don't let me forget to get gas|remind get gas when
take a note the red car cut me off|note the red car cut me off
what's my next appointment|?
when did i last charge my phone|?
how many steps did i do today|?
who texted me last|?
how far did i drive this week|?
is it going to rain|?
thanks|bye
""".trim().lines().map { it.substringBefore('|') to it.substringAfter('|') }

    /** The second measurement (41 of 50 right), and part of the rules since. */
    private val second = """
hey um could you play some suno for me|play Suno -
play that new drake song|play - that new drake song
put some music on|play - -
play relaxing piano on you tube|play YouTube relaxing piano
play me some jazz|play - jazz
open suno|open Suno
can you stop the song|Pause
okay pause it|Pause
play the next one|Next
i don't want this song|Next
go back to the last song|Previous
make it a little louder|up
bring the volume down|down
turn the sound down|down
max volume|set Volume 100
volume at 70|set Volume 70
get directions home|go Home
start navigation to the dentist|go the dentist
navigate me to mcdonald's|go mcdonald s
find a gas station|go gas station
i need gas|go gas
head to work|go Work
where is the nearest hospital|go hospital
start the camera recording|dash Start
turn off the dash cam|dash Stop
save that video|dash Keep
did you catch that|dash Keep
keep the last two minutes|dash Keep
go into drive mode|dash DriveMode
text mom i'm on my way|?
call the office|call the office
can you dial john smith|call john smith
start a ten minute timer|timer 600
set a timer for an hour and a half|timer 5400
wake me up at seven fifteen|alarm 7:15
flashlight on|set Flashlight true
turn the flashlight off please|set Flashlight false
make a note that the brakes are squeaking|note the brakes are squeaking
write this down license plate is dirty|note license plate is dirty
what's seven times eight|sum 56
do i have any messages|?
where are my earbuds|?
did i brake hard today|?
how long have i been on youtube today|?
what's on my calendar tomorrow|?
who is the president of france|?
how old is morgan freeman|?
tell me a joke|?
that's all|bye
what can i say|help
""".trim().lines().map { it.substringBefore('|') to it.substringAfter('|') }

    /** The third (39 of 50 right). */
    private val third = """
yeah just play suno|play Suno -
let's get some music going|play - -
i wanna hear my suno songs|play Suno -
throw on some old school hip hop|play - old school hip hop
play blinding lights by the weeknd|play - blinding lights by the weeknd
can we listen to something on spotify|play Spotify -
kill the music|Pause
stop playing|Pause
i'm sick of this song skip it|Next
give me a different song|Next
run that song back|Previous
turn it way down|down
i can barely hear it turn it up|up
bump the volume up a bit|up
put the volume at thirty|set Volume 30
set brightness to ten percent|set Brightness 10
what's the fastest way home|go Home
let's head home|go Home
i need directions to the airport|go the airport
take us to the closest mall|go mall
drive to 500 west madison street|go 500 west madison street
can you find a car wash near me|go car wash near me
get the dash cam going|dash Start
i want to record this drive|dash Start
quit recording|dash Stop
save what just happened|dash Keep
hold on to that clip|dash Keep
pull up youtube|open YouTube
take me to discord|open Discord
could you ring my sister|call sister
call the pizza place back|call the pizza place back
five minute timer please|timer 300
remind me in twenty minutes|timer 1200
get me up at six am|alarm 6:0
i need some light|?
turn my flashlight on|set Flashlight true
remember to pay the parking ticket|note pay the parking ticket
what's a hundred divided by four|sum 25
who called me today|?
what did my wife say|?
what was my top speed yesterday|?
is my phone charging|?
did i save that clip|?
who recorded this song|?
how do i turn the volume down on my tv|?
what's the capital of texas|?
when does target close|?
should i turn off my dash cam at night|?
why is my music so quiet|?
okay thank you|bye
""".trim().lines().map { it.substringBefore('|') to it.substringAfter('|') }

    /** The fourth (45 of 55 right). */
    private val fourth = """
gimme some suno|play Suno -
play the weeknd on spotify please|play Spotify weeknd
can you play country music|play - country music
start up my music|play - -
i want some music on|play - -
no more music for now|Pause
shut the music down|Pause
turn that music back on|Resume
this song is terrible next|Next
let me hear a different one|Next
i want to hear that song again|Previous
it's a little too loud|down
bring the music down a little|down
can you make that a bit louder|up
i can't really hear the music|up
volume to max|set Volume 100
set the volume to twenty|set Volume 20
quickest route home|go Home
okay i'm ready to go home|go Home
i'm heading to work|go Work
show me how to get to the airport|go the airport
directions to the nearest walgreens please|go walgreens
i need a gas station|go gas station
take me to 22 oak avenue|go 22 oak avenue
is there a starbucks close by|go starbucks close by
turn on my dash cam please|dash Start
can you start filming|dash Start
you can stop recording now|dash Stop
oh my god save that|dash Keep
save the last few minutes of video|dash Keep
that guy ran the red light keep that|dash Keep
switch into drive mode|dash DriveMode
open my messages app|?
open up youtube for me|open YouTube
call my brother please|call brother
i need to call the bank|call the bank
set a timer for forty five minutes|timer 2700
set my alarm for six thirty am|alarm 6:30
kill the flashlight|set Flashlight false
make a note call the insurance company tomorrow|note call the insurance company tomorrow
don't forget i lent sam twenty bucks|note i lent sam twenty bucks
remember to call mom at five|remind call mom once
what's twenty percent of sixty|sum 12
where's my car|?
how fast was i going|?
how long was my drive to work|?
did anyone message me about work|?
when did i get home last night|?
who plays drums in this song|?
is the music too loud for my ears|?
what's the best way to save gas|?
how do i record a song on my phone|?
what's the distance to the moon|?
how much sleep did i get|?
why did the song stop|?
alright that's it thanks|bye
""".trim().lines().map { it.substringBefore('|') to it.substringAfter('|') }

    /** The fifth: 52 of 57 right the first time, before the rest was fixed. A new measurement needs a new list. */
    private val fifth = """
turn suno on|play Suno -
get suno playing|play Suno -
play post malone|play - post malone
play something by adele on youtube|play YouTube something by adele
i'd like to hear some music|play - -
throw some music on please|play - -
okay stop the music|Pause
pause this|Pause
unpause the music|Resume
can you skip this|Next
nah skip that one|Next
i've heard this song too much|Next
go to the previous track|Previous
start this song from the beginning|Previous
volume up please|up
raise the volume a little bit|up
a little quieter please|down
whoa that's loud turn it down|down
turn the volume to sixty five|set Volume 65
get me home|go Home
i need to go home now|go Home
show me directions to work|go Work
navigate to 1600 amphitheatre parkway|go 1600 amphitheatre parkway
let's go to chipotle|go chipotle
where can i get gas|?
take me to the closest pharmacy|go pharmacy
drive to my mom's house|go my mom s house
begin the dash cam|dash Start
is the dash cam on|?
can you turn the dash cam on|dash Start
please stop recording|dash Stop
keep that video|dash Keep
save that i almost got hit|dash Keep
save the last minute please|dash Keep
start driving mode|dash DriveMode
open the maps app|open Maps
launch discord please|open Discord
call dad on speaker|call dad
i wanna call jessica|call jessica
start a timer for three minutes|timer 180
two hour timer|timer 7200
alarm for five am tomorrow|alarm 5:0
turn on my flashlight|set Flashlight true
brightness all the way up|set Brightness 100
note to self check tire pressure|note check tire pressure
remind me to get an oil change|remind get an oil change when
what's 45 plus 30|sum 75
how much did i drive this month|?
what's the last text i got|?
where did i leave my headphones|?
who's calling me|?
how loud is a jet engine|?
what's a good song to play at a wedding|?
tell me about the history of radio|?
is it safe to record while driving|?
when is the next full moon|?
i'm good thanks|bye
""".trim().lines().map { it.substringBefore('|') to it.substringAfter('|') }

    @Test fun theirOwnWordsAreKept() {
        assertEquals("Who won the Lakers game", VoiceParser.strip("Hey, can you, Who won the Lakers game"))
        assertEquals(Say.Note("Pick up Sam's cake, 5 pm"), parser.parse("Make a note Pick up Sam's cake, 5 pm"))
    }

    @Test fun recordingAndFilming() {
        val p = VoiceParser(emptyList()); fun k(t: String) = kind(p.parse(t))
        for (t in listOf("record my screen", "start recording the screen", "screen record", "start a screen recording", "Record this screen")) assertEquals(t, "film Screen", k(t))
        for (t in listOf("record a video", "start filming this", "record a video in the background", "film with the screen off", "start the background camera")) assertEquals(t, "film Camera", k(t))
        for (t in listOf("stop filming", "stop the screen recording", "stop recording my screen")) assertEquals(t, "film stop", k(t))
        assertEquals("the drive keeps its own words", "dash Start", k("start recording")); assertEquals("dash Stop", k("stop recording")); assertEquals("dash Start", k("record my drive"))
        for (t in listOf("when did I record that video", "play the film music")) assertTrue(t, p.parse(t) !is Say.Film)
    }

    @Test fun offToTheOtherPhone() {
        val p = VoiceParser(emptyList())
        for (t in listOf("go to my flip", "Jump over to my other phone", "hop to the Z Flip 6 please", "go to the other one", "visit my flip")) assertTrue(t, p.parse(t) is Say.Hop)
        for (t in listOf("go to work", "go to my mom's house", "jump to the next song", "go to the store", "fly to Boston", "go to my phone")) assertTrue(t, p.parse(t) !is Say.Hop)
    }

    @Test fun rewindByVoice() {
        val p = VoiceParser(emptyList())
        for (t in listOf("turn on rewind", "Start rewind", "turn the screen rewind on")) assertEquals(t, Say.Film(app.ultimate.capture.Mode.Screen, rewind = true), p.parse(t))
        for (t in listOf("turn off rewind", "stop rewind")) assertEquals(t, Say.Film(null, rewind = true), p.parse(t))
        for (t in listOf("save that", "save the last 30 seconds")) assertEquals(t, Say.Dash(DashDo.Keep), p.parse(t))
    }
}
