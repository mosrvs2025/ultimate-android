package app.ultimate.watch

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.ultimate.orb.Fresh
import app.ultimate.UltimateApp
import app.ultimate.core.glassFill
import app.ultimate.orb.Buddy
import app.ultimate.orb.OrbService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Wave your watch hand and the helper waves back. The switch is on the watch. To spare its battery, the watch looks for a wave
 * only while this phone tells it to: every [AGAIN] while the screen is on and the helper is out. Nothing here controls the phone,
 * so it doesn't need "Watch controls the phone".
 */
object WatchWave {
    const val AGAIN = 30_000L
    val on = MutableStateFlow(false)
    private var started = false
    @Volatile private var hiAt = 0L

    fun start(app: UltimateApp, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default), send: (String) -> Unit = { WatchLink.sendToWatch(app, it) }) {
        if (started) return
        started = true; val prefs = app.getSharedPreferences("watch_link", Context.MODE_PRIVATE); on.value = prefs.getBoolean("wave", false)
        scope.launch { on.combine(Buddy.awake) { a, b -> a to b }.collectLatest { (wanted, awake) ->
            if (!wanted) return@collectLatest
            if (!awake) { send("wave:rest"); return@collectLatest }
            while (true) { if (OrbService.out(app)) send("wave:listen"); delay(AGAIN) }
        } }
        // He may be busy with something more important; the wrist only feels it when he really waved.
        scope.launch { Buddy.waved.collect { if (System.currentTimeMillis() - hiAt < 3_000) { hiAt = 0; send("wave:back") } } }
    }

    fun receive(app: UltimateApp, text: String): Boolean {
        when (text) {
            "wave:on", "wave:off" -> { on.value = text == "wave:on"; app.getSharedPreferences("watch_link", Context.MODE_PRIVATE).edit().putBoolean("wave", on.value).apply() }
            "wave:hi" -> { Fresh.did(app, "wave"); hiAt = System.currentTimeMillis(); OrbService.waved(app) }
            else -> return false
        }
        return true
    }
}

@Composable
internal fun WaveCard(on: Boolean) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).glassFill(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp)) {
        Text(if (on) "Wave at ${app.ultimate.orb.Called.now} is on" else "Wave at ${app.ultimate.orb.Called.now}", fontWeight = FontWeight.SemiBold)
        Text(if (on) "Lift your watch hand and wave. He waves back, and you feel it on your wrist. Your watch looks for it only while this screen is on and he is out."
        else "Lift your watch hand and wave, and he waves back. Turn it on on your watch: Ultimate+, Magic.", style = MaterialTheme.typography.bodySmall)
    }
}
