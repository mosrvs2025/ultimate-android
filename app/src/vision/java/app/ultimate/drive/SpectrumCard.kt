package app.ultimate.drive

import app.ultimate.core.alive.OutlinedButton
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SpectrumCard(peers: List<ScenePeer>, reports: Map<String,SpectrumReport>) {
    val mint = Color(0xff71f6d3)
    val dim = Color(0xffb4c9da)
    val context = LocalContext.current
    val sources = listOf(ScenePeer("","This phone",false)) + peers
    val waiting = SpectrumReport(null,emptyList(),null)
    val summary = compareSpectrum(sources.filterNot { it.watch }.map { reports[it.id] ?: waiting },
        peers.filter { it.watch }.mapNotNull { reports[it.id] })
    Column(Modifier.fillMaxWidth().background(Color(0xff091521),RoundedCornerShape(15.dp)).padding(12.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(summary,color=Color.White,fontSize=15.sp)
        sources.forEach { peer ->
            val r = reports[peer.id] ?: waiting
            val tint = if (peer.watch) Color(0xffc9abff) else mint
            val movement = when (r.moving) { true -> "Movement"; false -> "Steady"; null -> "Waiting" }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(peer.name.take(20),color=tint,modifier=Modifier.weight(1f),maxLines=1)
                Text(movement,color=dim,fontSize=12.sp)
            }
            if (!peer.watch) {
                if (r.wifi.isEmpty()) Text("No connected Wi-Fi reading",color=dim,fontSize=12.sp)
                else {
                    Canvas(Modifier.fillMaxWidth().height(32.dp)) {
                        fun point(i:Int) = Offset(size.width*(16-r.wifi.lastIndex+i)/16f,
                            size.height*((-r.wifi[i]-30)/70f).coerceIn(.06f,.94f))
                        for (i in 1..r.wifi.lastIndex) drawLine(tint,point(i-1),point(i),2.dp.toPx())
                        drawCircle(tint,2.dp.toPx(),point(r.wifi.lastIndex))
                    }
                    Text("${r.wifi.last()} dBm  ·  " + (r.change?.let { "%+d dB over window".format(it) } ?: "Calibrating"),color=dim,fontSize=12.sp)
                }
            }
        }
        Text("Android may repeat signal readings. Radios can change networks. This measures signal strength only.",color=dim,fontSize=12.sp)
        var ready by remember { mutableStateOf<Boolean?>(null) }
        var speech by remember { mutableStateOf<TextToSpeech?>(null) }
        DisposableEffect(context) {
            val engine = TextToSpeech(context.applicationContext) { ready=it==TextToSpeech.SUCCESS }
            speech=engine
            onDispose { engine.stop(); engine.shutdown() }
        }
        OutlinedButton(enabled=ready==true,onClick={
            speech?.speak(summary,TextToSpeech.QUEUE_FLUSH,null,"spectrum")
        }) { Text(if (ready==false) "Speech unavailable" else "Read status aloud",color=mint) }
        Text("Uses phone audio. Select paired glasses or headphones as media output first, or it may play on speaker.",color=dim,fontSize=12.sp)
    }
}
