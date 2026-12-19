package app.ultimate.drive

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow

internal data class TraceSample(val time: Long, val lanes: FloatArray?, val cars: List<RoadTrace.Track>)

internal object TraceDisplay {
    val frame = MutableStateFlow<TraceSample?>(null)
    fun enabled(context: Context) = context.getSharedPreferences("drive_visuals", 0).getBoolean("trace", false)
    fun enable(context: Context, value: Boolean) {
        context.getSharedPreferences("drive_visuals", 0).edit().putBoolean("trace",value).apply()
    }
}

/** Called only on the detector worker. Never retain camera frames. */
internal class TraceReader {
    private val trace = RoadTrace()
    private val pixels = IntArray(RoadTrace.WIDTH * RoadTrace.HEIGHT)
    fun read(frame: Bitmap, time: Long, seen: List<Seen>, hood: Float, moving: Boolean): TraceSample {
        val boxes = seen.filter { it.kind.vehicle }.map { floatArrayOf(it.left,it.top,it.right,it.bottom) }
        val cars = trace.match(time, boxes)
        if (moving) {
            val small = Bitmap.createScaledBitmap(frame, RoadTrace.WIDTH, RoadTrace.HEIGHT, true)
            try {
                small.getPixels(pixels,0,RoadTrace.WIDTH,0,0,RoadTrace.WIDTH,RoadTrace.HEIGHT)
            } finally { if (small !== frame) small.recycle() }
        } else pixels.fill(0)
        val lines = trace.lanes(time,pixels,if (moving) hood else 0f)
        return TraceSample(time, lines, cars)
    }
}

@Composable
internal fun TracePanel(now: Long) {
    val latest by TraceDisplay.frame.collectAsState()
    val data = latest?.takeIf { now - it.time in 0L..850L } ?: return
    val mint = Color(0xFF56E3CE)
    val ice = Color(0xFF8EC9FF)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF09121D)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Experimental · ${data.cars.size} tracked · " +
            if (data.lanes == null) "Markings unclear" else "Possible lane lines",
            color = Color(0xFFCADCEB), fontSize = 13.sp)
        Canvas(Modifier.fillMaxWidth().height(98.dp)) {
            val w = size.width
            val h = size.height
            clipRect {
                for (i in 1..5) drawLine(Color(0xFF192C3E),Offset(0f,h*i/6),Offset(w,h*i/6))
                data.lanes?.let { p ->
                    for (i in 0..1) drawLine(mint,Offset(p[i]*w,p[2]*h),Offset(p[i+3]*w,p[5]*h),2.dp.toPx())
                }
                for (car in data.cars) {
                    val x = car.x*w
                    val y = car.y*h
                    val bw = (car.width*w).coerceAtLeast(10.dp.toPx())
                    val bh = (car.height*h).coerceAtLeast(7.dp.toPx())
                    drawRect(ice,Offset(x-bw/2,y-bh/2),Size(bw,bh),style=Stroke(1.5.dp.toPx()))
                }
            }
        }
        Text("Camera view · estimates only", color = Color(0xFF9AB1C5), fontSize = 12.sp)
    }
}
