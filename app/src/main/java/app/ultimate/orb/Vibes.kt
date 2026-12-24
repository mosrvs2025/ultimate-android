package app.ultimate.orb

import android.content.Context
import androidx.compose.ui.graphics.Color
import app.ultimate.glow.GlowColor
import app.ultimate.glow.Moment
import app.ultimate.glow.Net

/** How much life is in it: that is the phone's battery, nothing made up. */
data class Pep(val level: Int? = null, val charging: Boolean = false, val colors: List<Color> = GlowColor.Ocean.colors) {
    /** 1 from sixty percent up or on the charger, down to 0 when almost empty. */
    val vigor: Float get() = if (charging || level == null) 1f else ((level - 5) / 55f).coerceIn(0f, 1f)
}

/** What it says when something happens to the phone. Pure. */
object VibeTalk {
    enum class On(val mood: Mood, vararg val lines: String) {
        PlugLow(Mood.Happy, "Oh, thank you. I was running on fumes", "You came back for me!", "Oh, thanks! I wasn't sure you were gonna do that", "Sweet, sweet electricity", "I saw a light. Turns out it was the charger", "That was close. I was writing my will"),
        Plug(Mood.Happy, "Oh, thanks! I wasn't sure you were gonna do that", "Ahh, that's the good stuff", "Dinner time!", "Mmm, tastes like outlet", "I can feel it in my pixels!", "Now we're talking", "Plugged in and feeling fancy"),
        PlugHigh(Mood.Happy, "I'm nearly full, but I never say no to dessert", "Topping me up? You spoil me", "Just a snack, then", "I had plenty, but sure"),
        PlugNight(Mood.Sleepy, "Okay, I'll fill up while you sleep", "Bedtime snack. Goodnight!", "You rest, I'll charge. Deal?"),
        PlugWireless(Mood.Happy, "Ooh, no cable. Fancy.", "Look, no hands!", "Charging by lying down. My kind of workout"),
        PlugAgain(Mood.Puzzled, "In, out, in, out... make up your mind!", "Are we doing this or not?", "You're teasing me with that cable"),
        UnplugEarly(Mood.Puzzled, "Hey, I was eating!", "But I wasn't done...", "Fine. I'll make it last", "Leaving the table already?"),
        UnplugFull(Mood.Happy, "Full of energy. Where are we going?", "Unleashed!", "Okay, let's go!", "Free! And well fed"),
        Full(Mood.Happy, "I'm stuffed. Not one more electron", "One hundred percent! Look at me go", "Full! You can unplug me now"),
        Half(Mood.Calm, "Halfway there. Well, halfway gone", "I'm half the phone I was this morning", "Half a tank. No rush, just saying", "50%. I like to think of it as half full"),
        Low(Mood.Tired, "I'm getting sleepy. Got a charger?", "20%. I'm not worried. Are you worried?", "Is it dark in here, or is that just me?", "I could really go for an outlet"),
        VeryLow(Mood.Tired, "10%... tell the charger I love it", "I'm fading. Save yourself", "Everything's going a bit blurry", "This would be a great time for a cable"),
        Last(Mood.Tired, "5%. It's been an honor", "So... cold...", "If I go quiet, you know why", "Charger. Now. Please."),
        WifiOn(Mood.Happy, "Wi-Fi! I missed you", "And we're on Wi-Fi", "Ahh, the good internet"),
        WifiOff(Mood.Calm, "Wi-Fi's gone. We're on mobile data now", "Off the Wi-Fi. Easy on the videos", "Out into the wild, on mobile data"),
        Offline(Mood.Puzzled, "No internet. Just you and me now", "Um, the internet's gone. Was it something I said?", "We're off the grid"),
        Phones(Mood.Music, "Ooh, headphones. What are we listening to?", "DJ time!", "Just you, me and the bass"),
        Hot(Mood.Dizzy, "Is it hot in here, or is it me? It's me", "I'm sweating. Can we find some shade?", "I'm running hot. Give me a breather?"),
    }

    /** [again]: plugged in and out more than twice just now. Null is nothing to say. */
    fun of(m: Moment, level: Int, hour: Int, again: Boolean): On? = when (m) {
        is Moment.Plug -> when { again -> On.PlugAgain; level <= 20 -> On.PlugLow; hour >= 22 || hour < 5 -> On.PlugNight; level >= 85 -> On.PlugHigh; m.wireless -> On.PlugWireless; else -> On.Plug }
        Moment.Unplug -> when { again -> null; level >= 80 -> On.UnplugFull; else -> On.UnplugEarly }
        is Moment.Low -> when { m.mark >= 50 -> On.Half; m.mark >= 20 -> On.Low; m.mark >= 10 -> On.VeryLow; else -> On.Last }
        Moment.Full -> On.Full; Moment.Hot -> On.Hot; Moment.Phones -> On.Phones
        is Moment.Link -> when (m.now) { Net.Wifi -> On.WifiOn; Net.Mobile -> On.WifiOff; Net.None -> On.Offline }
    }
    /** Not one of the [last] things it said, as long as there are others. */
    fun line(o: On, last: List<String>, random: kotlin.random.Random = kotlin.random.Random): String = o.lines.toList().let { all -> all.filter { it !in last }.ifEmpty { all.filter { it != last.lastOrNull() } } }.random(random)

    fun wanted(c: Context) = OrbService.on(c) && Buddy.vibes(c) && Buddy.look(c) != BuddyLook.Plain && ThoughtStore.chatty(c) != Chatty.Quiet
}
