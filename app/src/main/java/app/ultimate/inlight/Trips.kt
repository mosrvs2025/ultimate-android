package app.ultimate.inlight

/** What is painted on its card, and with what. */
enum class Motif { Stars, Veils, Waves, Petals, Rings, Embers, Drops, Breath, Dial }

/** One thing to choose: a way for the light to go, and its own music. */
enum class Trip(val title: String, val line: String, val motif: Motif, val hues: List<Long>, val score: Score, val minutes: Int, private val make: (Double) -> LightPlan) {
    Space("Deep space", "The strongest patterns", Motif.Stars, listOf(0xFF7C5CFF, 0xFF34D6FF, 0xFFFF7AC6), Score.Space, 8, { b -> LightPlan("Deep space", listOf(LightPart(25, 0.0, 0.0, 0.5, "Close your eyes. Let your jaw go."), LightPart(95, b - 1.5, b, 0.6, "Here it comes."), LightPart(20, 0.0, 0.0, 0.3), LightPart(130, b, b, 0.8), LightPart(20, 0.0, 0.0, 0.3), LightPart(130, b, b + 1.5, 0.8), LightPart(60, 0.0, 0.0, 0.4, "Slowly back. Keep your eyes closed for a bit."))) }),
    Aurora("Aurora", "Soft light, bells far away", Motif.Veils, listOf(0xFF38F0B0, 0xFF3C8DFF, 0xFFB07CFF), Score.Aurora, 6, { b -> LightPlan("Aurora", listOf(LightPart(35, 0.0, 0.0, 0.5, "Close your eyes. Breathe with the light."), LightPart(110, 9.0, 8.0, 0.4), LightPart(25, 0.0, 0.0, 0.4), LightPart(130, 8.0, b, 0.45), LightPart(60, 0.0, 0.0, 0.4, "Slowly back."))) }),
    Ocean("Under the sea", "Waves that breathe, slower and slower", Motif.Waves, listOf(0xFF23C4E8, 0xFF2563EB, 0xFF7CF5E6), Score.Ocean, 8, { _ -> LightPlan("Under the sea", listOf(LightPart(40, 0.0, 0.0, 0.5, "Close your eyes. In with the wave, out with the wave."), LightPart(140, 10.0, 8.0, 0.5, "Let yourself sink."), LightPart(30, 0.0, 0.0, 0.3), LightPart(200, 8.0, 7.0, 0.45), LightPart(70, 0.0, 0.0, 0.4, "Back up to the surface. Slowly."))) }),
    Temple("Temple", "Singing bowls, one steady light", Motif.Petals, listOf(0xFFFFB347, 0xFFFF6B8A, 0xFFFFE29A), Score.Temple, 7, { b -> LightPlan("Temple", listOf(LightPart(30, 0.0, 0.0, 0.5, "Close your eyes. Listen to the bowl until it is gone."), LightPart(150, b, b, 0.55), LightPart(30, 0.0, 0.0, 0.35), LightPart(150, b, b, 0.65), LightPart(60, 0.0, 0.0, 0.4, "Slowly back."))) }),
    Pulse("Pulse", "A slow beat to fall into", Motif.Rings, listOf(0xFFFF4D8D, 0xFF8B5CF6, 0xFF22D3EE), Score.Pulse, 6, { _ -> LightPlan("Pulse", listOf(LightPart(24, 0.0, 0.0, 0.5, "Close your eyes. Wait for the beat."), LightPart(90, 8.0, 8.0, 0.55), LightPart(90, 10.0, 10.0, 0.7), LightPart(20, 0.0, 0.0, 0.3), LightPart(90, 9.0, 9.0, 0.7), LightPart(46, 0.0, 0.0, 0.4, "Slowly back."))) }),
    Slow("Breathing light", "It never flashes. It breathes, you follow", Motif.Breath, listOf(0xFF8FB8FF, 0xFFC4B5FD, 0xFFFFFFFF), Score.Aurora, 5, { _ -> LightPlan("Breathing light", listOf(LightPart(300, 0.0, 0.0, 0.6, "Breathe in as it gets brighter."))) }),
    Ember("Ember", "A fire going out. For falling asleep", Motif.Embers, listOf(0xFFFF8A3D, 0xFFFF4D4D, 0xFFFFD166), Score.Fire, 10, { _ -> LightPlan("Ember", listOf(LightPart(150, 0.0, 0.0, 0.5, "Get comfortable. There is nothing else to do."), LightPart(150, 0.0, 0.0, 0.3), LightPart(120, 0.0, 0.0, 0.12), LightPart(180, 0.0, 0.0, 0.0))) }),
    Rain("Rain", "Only rain. The light stays off", Motif.Drops, listOf(0xFF6BA8C9, 0xFF3B5B7A, 0xFFBFE3F5), Score.Rain, 10, { _ -> LightPlan("Rain", listOf(LightPart(600, 0.0, 0.0, 0.0, "Listen to the rain."))) }),
    Speed("Find my speed", "Tap when it gets strong, and it learns yours", Motif.Dial, listOf(0xFFFFC978, 0xFF7C5CFF, 0xFF34D6FF), Score.Air, 5, { _ -> LightPlan.finder() });

    fun plan(best: Double, minutes: Int = this.minutes): LightPlan = make(best).let { if (this == Speed) it else it.lasting(minutes * 60) }
    val flashes get() = this in setOf(Space, Aurora, Ocean, Temple, Pulse, Speed)
    val lengths get() = if (this == Speed) emptyList() else listOf(3, 6, 10)
}
