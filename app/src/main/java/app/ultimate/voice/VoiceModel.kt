package app.ultimate.voice

import app.ultimate.ask.AskText
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * A second opinion for when the rules don't know a sentence: learned from the phrases below, on the phone, in a moment. It only picks among
 * things that need no name ("next song", "take me home"), and [Ask] is a class of its own, so a question isn't squeezed into an order.
 */
internal class VoiceModel private constructor(private val vocab: Map<String, Int>, private val w: Array<FloatArray>) {
    enum class Do { Pause, Resume, Next, Previous, Up, Down, Play, Home, Work, Start, Stop, Keep, Drive, Ask }

    /** The likeliest thing, and how sure it is. A sentence made mostly of words it never saw is not one it knows. */
    fun read(t: String): Pair<Do, Float> {
        val f = features(t); val known = words(t).count { "1:$it" in vocab }.toFloat() / words(t).size.coerceAtLeast(1)
        val p = softmax(FloatArray(ALL.size) { k -> f.fold(0f) { a, x -> a + (vocab[x]?.let { w[k][it] } ?: 0f) } })
        val best = p.indices.maxBy { p[it] }
        return ALL[best] to p[best] * if (known < 0.6f) 0.5f else 1f
    }

    companion object {
        private val ALL = Do.entries
        val one by lazy { train() }
        private fun words(t: String) = AskText.words(t)
        private fun features(t: String): List<String> { val s = words(t); return s.map { "1:$it" } + s.zipWithNext { a, b -> "2:$a $b" } + s.take(1).map { "0:$it" } }
        private fun softmax(s: FloatArray): FloatArray { val m = s.max(); val e = FloatArray(s.size) { exp(s[it] - m) }; val t = e.sum(); return FloatArray(s.size) { e[it] / t } }

        private fun train(): VoiceModel {
            val all = PHRASES.flatMap { (d, l) -> l.trim().split(Regex("\\s*/\\s*|\\s*\\n\\s*")).filter(String::isNotBlank).map { d to features(it) } }
            val vocab = HashMap<String, Int>(); all.forEach { (_, f) -> f.forEach { vocab.getOrPut(it) { vocab.size } } }
            val x = all.map { a -> a.second.map(vocab::getValue).toIntArray() }; val w = Array(ALL.size) { FloatArray(vocab.size) }
            val order = all.indices.toMutableList(); val r = java.util.Random(1)
            repeat(40) { order.shuffle(r); for (n in order) { val f = x[n]; val p = softmax(FloatArray(ALL.size) { k -> f.fold(0f) { a, i -> a + w[k][i] } }); val step = 0.5f / sqrt(f.size.toFloat())
                for (k in ALL.indices) { val g = (if (k == all[n].first.ordinal) 1f else 0f) - p[k]; for (i in f) w[k][i] = w[k][i] * 0.9998f + step * g } } }
            return VoiceModel(vocab, w)
        }

        private val PHRASES = listOf(
            Do.Pause to """pause the music / stop the music / kill the music / cut the music / shut the music off / turn the music off / no more music / that's enough music / stop playing that / stop that song / pause that for a second / hold the music a second
                quiet down for a minute / silence the music / shut this off / make it stop playing / stop the audio / stop the sound / stop this song / end the music / cut it off / kill the sound / pause this for a sec / i need quiet""",
            Do.Resume to """resume the music / start the music again / keep the music going / turn the music back on / put the music back on / continue the song / unpause that / bring the music back / play it again from where it was / carry on with the music / go on with the song
                start playing again / continue where i left off / pick up where i left off""",
            Do.Next to """next song / skip this song / skip this one / i hate this song / i don't like this one / i'm tired of this song / not this song / not this one / something else please / play something different / play a different song / change the song / change this
                give me another song / move on to the next one / next track please / get me a new song / switch the song / skip ahead to the next song / anything but this / this song sucks / go forward a song / pass on this song / try another one""",
            Do.Previous to """previous song / go back one song / play that last one again / run it back / run that back / play it again / play that again / one more time / start this song over / restart the song / go back to the one before / take it back a song / the song before this
                hear that one again / replay that song / play the one before / back one track""",
            Do.Up to """turn it up / louder please / make it louder / a little louder / turn the volume up / bring the volume up / volume higher / raise the sound / i can't hear it / i can barely hear this / it's too quiet / pump it up / blast it / crank the music / more volume / give me more sound / boost the volume / up the volume / turn that up some / increase the volume""",
            Do.Down to """turn it down / quieter please / make it quieter / a little quieter / turn the volume down / bring the volume down / volume lower / lower the sound / that's too loud / it's way too loud / my ears hurt / less volume / tone it down / keep it down a little / not so loud / drop the volume / soften the music / turn that down some / decrease the volume / bring it down a notch / take the volume down""",
            Do.Play to """put some music on / get some music going / let's get some music going / i want to hear some music / play me something / play a song / play some tunes / let's have some music / music please / start some music / i need some music / give me some music / put a song on / put something on to listen to
                can we get some tunes / start my music / let's hear some music / i feel like listening to music / turn some music on / hit me with some music / some tunes please / play whatever""",
            Do.Home to """take me home / directions home / get directions home / i want to go home / time to go home / drive home / head home / heading home / let's go home / route home / navigate home / fastest way home / what's the fastest way home / what's the quickest way home / how do i get home from here / get me back home / show me the way home / which way is home / find the way home / best way to get home / bring me back to my house / i need to get home / we're going home / home please""",
            Do.Work to """take me to work / directions to work / get directions to work / i need to go to work / time to go to work / drive to work / head to the office / route to work / navigate to the office / fastest way to work / what's the fastest way to work / how do i get to work from here / get me to the office / show me the way to work / i need to get to work / heading to work / heading into the office / best way to work""",
            Do.Start to """start the dash cam / turn the dash cam on / get the dash cam going / get the dash cam running / start the camera recording / start recording / start filming the road / begin recording my drive / record this drive / i want to record this drive / film the road / fire up the dash cam / dash cam on / roll the camera / make sure the dash cam is on
                put the dash cam on / record the road / start up the dash cam / record what's in front of me / start the car camera / recording on""",
            Do.Stop to """stop the dash cam / turn the dash cam off / stop recording / end the recording / stop filming / shut the dash cam off / dash cam off / quit recording / finish recording / turn off the camera / kill the dash cam / i don't need the dash cam anymore / stop the camera / cut the recording / shut off the car camera / end the dash cam""",
            Do.Keep to """keep that / save that / keep that clip / save the clip / save that video / save the last minute / keep the last two minutes / save what just happened / keep what just happened / did you see that save it / whoa save that / clip it / clip that / bookmark this moment / save this part / keep the footage / hold on to that clip / hang on to that video / don't lose that clip / save the last thirty seconds
                that guy just cut me off save it / save the recording of that / get that on video / keep a copy of that / that was crazy keep it / make a clip of that""",
            Do.Drive to """drive mode / open drive mode / start drive mode / go into drive mode / switch to driving mode / car mode please / i'm driving / i'm in the car / i'm about to drive / put it in drive mode / starting my drive / show me the driving screen / driving screen please / i'm getting on the road / i'm leaving now""",
            Do.Ask to """who won the game / what's the capital of france / how old is he / who is the president / tell me a joke / what's the weather / will it rain / how tall is it / where did i park / where are my keys / where are my earbuds / how was my last drive / how far did i drive / what was my top speed / who texted me / did anyone call / read my messages / what did she say / any new messages
                how much battery is left / is my phone charging / how long did i sleep / how many steps today / what's on my calendar / when is my meeting / what did i copy / which app uses the most battery / how much storage is left / who made this song / who recorded this song / when did this song come out / how do i turn down my tv / why is my music so quiet / why did the music stop / should i turn off my dash cam at night
                did i save that clip / how many clips did i keep / where are my dash cam videos / is the dash cam recording / how does the dash cam work / find my photos / show me pictures from yesterday / find the recording about the budget / when does the store close / how much is gas / what time does target open / translate good morning / what does this mean / how do you spell necessary / text mom i'm on my way / send a message to dad
                email my boss / book a table / order a pizza / what should i cook / define gravity / how many ounces in a cup / where is my phone / is traffic bad / how long until i get home / when will i get home / how far is home / how late was i to work / when do i work tomorrow / how long was i at work / did i leave my wallet at home / what's playing at the movies / remind me later / turn on the lights / lock the door / play a game with me
                how many potholes did i hit / did i brake hard / i lost my phone / my back hurts / i'm hungry / i'm bored / what do you think / thank god it's friday / that was funny / the next election / the last president / keep a secret / save money on gas / is there a way to save money / why is my phone hot / i need help with my homework / what is a good movie / what are the best songs of all time / who sings the best song""",
        )
    }
}
