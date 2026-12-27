package app.ultimate.orb

/** What just happened to it while you played. */
enum class Play { /** You waved. */ Waved, Threw, Wild, Splat, Peeled, Slipped, Caught, /** Thrown right through the edge of the screen. */ Broke, /** The phone was jerked. */ Jolted, /** Shaken off a wall. */ ShookOff, /** The screen turned under it. */ Turned, /** Held upside down or on its side. */ Tipped, /** The phone fell. */ Fell, Peekaboo, Petted, Dark, Lit, Sun, Up, Down, Arrived, Opened, Pinched, /** Sitting on the fold. */ Perched, /** Two phones tapped together. */ HighFive, /** The phone wasn't used for hours. */ Missed, Morning }

/** What it says about that. Only when you are playing with it, and never the same line twice in a row. Pure. */
object PlayTalk {
    private val lines = mapOf(
        Play.Waved to listOf("Hey you!", "Hi! Hi hi hi!", "Hello up there!", "I see you!", "Oh hey, it's you!", "Right back at you!", "Well hello!", "Aww, hi!"),
        Play.Threw to listOf("Whoa, that was fun! Do it again!", "Wheee!", "Again, again!", "I can see my house from up there!", "Okay, that was crazy", "Is that all you've got?", "Did you see that bounce?", "Smooth landing. Ten out of ten.", "Higher this time!", "I meant to do that"),
        Play.Wild to listOf("Whoa... everything's spinning", "Which way is up?", "I counted every wall. Twice.", "That was crazy! Give me a second", "Ooooh, the stars are pretty", "My eyes are still bouncing"),
        Play.Splat to listOf("Splat! A little help?", "Ow. Worth it.", "I'm stuck! Tap me off?", "So this is what a bug feels like", "I am one with the wall now", "Mmmf. Peel me off?", "Tell my pixels I love them"),
        Play.Peeled to listOf("Pop! Thanks. Do it again!", "Free! That was amazing", "I left a bit of me up there", "Phew. Harder next time?", "Back in shape!"),
        Play.Slipped to listOf("Fine, I'll do it myself", "And... I'm down", "Gravity: one. Me: zero.", "I was getting comfy up there"),
        Play.Jolted to listOf("Hey! I live in here!", "Whoa, earthquake!", "Easy, easy!", "Do I look like a snow globe?", "What did I do?!", "Seat belt. I need a seat belt.", "Okay, that one I felt"),
        Play.ShookOff to listOf("You shook me off! Rude. Again!", "Wheee, and I'm loose", "That's one way to do it", "Unstuck! My turn to shake you"),
        Play.Turned to listOf("Whoa! Who turned the world?", "Whoa... warn me next time!", "Wait. That wasn't the floor?", "I was standing there!", "Okay. New floor. Got it."),
        Play.Tipped to listOf("Uh, which way is up?", "The floor moved!", "I'm fine. This is fine.", "All my blood is going to my pixels"),
        Play.Fell to listOf("I was FLYING!", "Did you just drop us?!", "Zero gravity! ...please don't do that again", "My life flashed before my eyes. All of it."),
        Play.Broke to listOf("I took a shortcut", "You threw me THROUGH THE SCREEN!", "Your screen is fine. I checked. Mostly", "There's a whole world back there. It's mostly wires", "Knock knock. It's me", "I met your battery. Lovely fella", "Don't tell your warranty about this", "That was a wall? I didn't see a wall"),
        Play.Peekaboo to listOf("Peekaboo!", "Boo! Got you!", "There you are!", "I knew you were there", "You disappeared! And came back!", "Again! Again!"),
        Play.Petted to listOf("Mmm, right there", "Purrrr", "Okay, you can keep doing that", "I'm melting", "Best human ever", "Don't stop now"),
        Play.Dark to listOf("Who turned off the lights? I've got us", "Don't worry, I glow", "Night light, at your service", "Ooh, cozy"),
        Play.Lit to listOf("Ah! Bright! Bright!", "Oh, there's the room", "Lights on. Who wants breakfast?"),
        Play.Sun to listOf("Sun! Shades on", "I look good in these, right?", "Don't forget your sunscreen", "Ahh, fresh air"),
        Play.Up to listOf("Going up!", "Whoa, my tummy is still downstairs", "Up, up and away!"),
        Play.Down to listOf("Going down!", "Whee, down we go", "My tummy is still upstairs"),
        Play.Arrived to listOf("Ding! We're here", "Ding! Everybody out", "And... we've landed"),
        Play.Opened to listOf("Ahh, so much room!", "Big screen time!", "Finally, I can stretch my legs", "Ta-da!"),
        Play.Pinched to listOf("Hey, watch the fingers!", "It's getting tight in here!", "Uh, you know I'm in here, right?"),
        Play.Perched to listOf("Nice, a bench", "I'll sit right here", "Best seat in the house"),
        Play.HighFive to listOf("High five!", "Up top!", "Nailed it!", "Boom! Teamwork"),
        Play.Missed to listOf("You're back! I counted the pixels. Twice", "There you are! I had a whole nap", "Huh? What? I wasn't sleeping!", "I missed you! Did you bring snacks?", "Oh hey! I was just dreaming about you"),
        Play.Morning to listOf("Good morning! Did you sleep well?", "Mmm, five more minutes... oh, it's you!", "Morning! What are we doing today?", "Rise and shine! You first"),
        Play.Caught to listOf("Nice catch!", "Got me!", "Good hands!", "Whoa, reflexes!"),
    )
    /** What each temper says instead; for the rest it falls back on the lines above. */
    private val tempers = mapOf(
        Temper.Sweet to mapOf(Play.Waved to listOf("Hi, you! I was hoping you would", "Aww, hello hello!"), Play.Threw to listOf("Wheee! Thank you!", "That was lovely, one more?"), Play.Wild to listOf("Everything is spinning, and I still like you"), Play.Splat to listOf("Oof! I am okay! Are you okay?", "A little help, please and thank you"), Play.Peeled to listOf("My hero!"), Play.Caught to listOf("Safe with you"), Play.Petted to listOf("This is my favourite part of the day", "You are very good at this"), Play.Jolted to listOf("Oh! Everything all right up there?"), Play.Morning to listOf("Good morning, sunshine!"), Play.Missed to listOf("You came back! I saved your spot")),
        Temper.Chill to mapOf(Play.Waved to listOf("Hey", "Sup"), Play.Threw to listOf("Nice breeze up here", "Smooth"), Play.Wild to listOf("Whoa. Slow it down a bit"), Play.Splat to listOf("Eh. I live here now", "Comfy, actually"), Play.Peeled to listOf("Cool, thanks"), Play.Caught to listOf("Clean"), Play.Petted to listOf("Yeah, that is the spot"), Play.Jolted to listOf("Easy, easy"), Play.Morning to listOf("Morning. No rush"), Play.Missed to listOf("Oh hey. Been napping")),
        Temper.Hype to mapOf(Play.Waved to listOf("HEYYY! There you are!", "YOOO!"), Play.Threw to listOf("LET'S GOOO!", "AGAIN! HARDER!"), Play.Wild to listOf("THAT WAS INSANE!"), Play.Splat to listOf("BOOM! Did you SEE that?!", "WORTH IT!"), Play.Peeled to listOf("BACK IN THE GAME!"), Play.Caught to listOf("WHAT A CATCH!"), Play.Petted to listOf("BEST. HUMAN. EVER!"), Play.Jolted to listOf("WHOA! Do it again!"), Play.Morning to listOf("NEW DAY! Let's get it!"), Play.Missed to listOf("YOU'RE BACK! Finally!")),
        Temper.Grumpy to mapOf(Play.Waved to listOf("Oh. You again.", "Yes, yes, hello"), Play.Threw to listOf("I did not agree to this", "Put me down. Gently."), Play.Wild to listOf("I am going to be sick on your icons"), Play.Splat to listOf("Great. Just great.", "I am filing a complaint"), Play.Peeled to listOf("Took you long enough"), Play.Caught to listOf("Hmph. Not bad"), Play.Petted to listOf("...fine. Keep going", "Tell nobody I like this"), Play.Jolted to listOf("Do you MIND?"), Play.Morning to listOf("It is too early for this"), Play.Missed to listOf("You left. I noticed.")),
        Temper.Fancy to mapOf(Play.Waved to listOf("Good day to you!", "Ah, my favourite person"), Play.Threw to listOf("How frightfully airborne!", "Most invigorating!"), Play.Wild to listOf("I believe I have seen every wall, twice"), Play.Splat to listOf("How undignified", "I shall need a moment, and a napkin"), Play.Peeled to listOf("Much obliged"), Play.Caught to listOf("Exquisitely done"), Play.Petted to listOf("Oh, how delightful"), Play.Jolted to listOf("I beg your pardon!"), Play.Morning to listOf("Good morning. Tea?"), Play.Missed to listOf("You return! Splendid")),
    )
    private val streaks = mapOf(5 to "Five in a row! You're having a day, huh?", 10 to "Ten throws. My stomach is filing a complaint.", 25 to "Twenty-five! We should go pro")

    /** Thrown three times in a row. */
    val wants = listOf("Oh, you want to play, huh?", "Three in a row! You want to play?", "Okay, okay. Let's play for real!")
    fun all(p: Play, temper: Temper = Temper.Cheeky) = tempers[temper]?.get(p) ?: lines.getValue(p)
    /** [streak] counts throws close together; [last] is what it said lately, newest at the end. */
    fun line(p: Play, streak: Int, last: List<String>, random: kotlin.random.Random = kotlin.random.Random, temper: Temper = Temper.Cheeky): String {
        if (p == Play.Threw || p == Play.Wild) streaks[streak]?.let { return it }
        val all = all(p, temper); return (all.filter { it !in last.takeLast(all.size - 1) }.ifEmpty { all }).random(random)
    }
    /** A plain throw gets a word every other time; the rest always do. */
    fun speaks(p: Play, streak: Int) = p != Play.Threw || streak % 2 == 1 || streak in streaks
    fun mood(p: Play) = when (p) { Play.Waved, Play.HighFive -> Mood.Waving; Play.Wild -> Mood.Dizzy; Play.Splat, Play.Jolted, Play.Tipped, Play.Pinched, Play.Lit -> Mood.Puzzled; else -> Mood.Happy }
}
