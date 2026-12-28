package app.ultimate.drive

import app.ultimate.core.alive.OutlinedButton
import app.ultimate.core.alive.TextButton
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import app.ultimate.core.alive.Button
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal class WristSession {
    private val engine=WristEngine()
    private val examples=mutableStateMapOf<Int,List<FloatArray>>()
    val names=mutableStateListOf("Flick","Twist","Circle","Double tap","Wave")
    var training by mutableIntStateOf(-1)
    var live by mutableStateOf(false)
    var message by mutableStateOf("Choose a slot and teach it any short movement.")
    var seen by mutableLongStateOf(-1L)
    private var ignoreUntil=0L
    private var latest=""
    fun count(i:Int)=examples[i]?.size ?: 0
    fun stop() {
        live=false
        training=-1
        engine.reset()
        message="Paused"
    }
    fun prepare(slot:Int, now:Long) {
        stop()
        training=slot
        if (slot>=0) examples.remove(slot) else live=true
        ignoreUntil=now+700
        message=if (live) "Listening for trained gestures" else "Rest, move once, then rest."
    }
    fun packet(data:String?, now:Long, lag:Long, phone:SceneFrame, hit:(Int)->Unit) {
        if (data.isNullOrBlank() || lag !in 0..500 || data==latest) return
        latest=data
        seen=now
        val moving=phone.values.any { (it.key=="Rotation" && it.value>0.9f) ||
            (it.key=="Motion" && kotlin.math.abs(it.value-9.81f)>2f) }
        val blocked=now<ignoreUntil || (live && moving)
        if (blocked) engine.reset()
        engine.receive(data) { vector ->
            if (!blocked && now>=ignoreUntil) {
                val slot=training
                if (slot>=0) {
                    val next=examples[slot].orEmpty()+listOf(vector)
                    examples[slot]=next
                    ignoreUntil=now+600
                    message="Captured ${next.size} of 3 · ${names[slot]}"
                    if (next.size==3) training=-1
                } else if (live) {
                    val result=WristEngine.match(vector,examples)
                    if (result==null) message="Unclear movement · skipped"
                    else {
                        message="Recognized · ${names[result]}"
                        ignoreUntil=now+1500
                        hit(result)
                    }
                }
            }
        }
        if (blocked) engine.reset()
        if (live && moving) message="Phone moving · hold it steady"
    }
}

@Composable
internal fun WristControls(session: WristSession, now:Long) {
    val mint=Color(0xff71f6d3)
    val soft=Color(0xffc2d6e9)
    var open by remember(session) { mutableStateOf(false) }
    var selected by remember(session) { mutableIntStateOf(0) }
    val fresh=session.seen>=0 && now-session.seen in -500L..2000L
    LaunchedEffect(fresh) { if (!fresh) session.stop() }
    TextButton(onClick={open=!open; if (!open) session.stop()}) {
        Text(if (open) "Wrist gestures ↑" else "Teach wrist gestures ↓",color=mint)
    }
    if (!open) return
    if (!fresh) {
        Text("On your watch, open Blueprint and check Gesture mode before selecting this phone. Keep both screens open.",color=soft)
        return
    }
    Text("Hold still between gestures. Give three examples per slot. Training lasts until you disconnect or leave Blueprint.",color=soft,fontSize=13.sp)
    val idle=!session.live && session.training<0
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for (i in 0..4) TextButton(enabled=idle,onClick={selected=i}) {
            Text("${i+1} · ${session.count(i)}/3",color=if (selected==i) mint else soft)
        }
    }
    if (idle) {
        OutlinedTextField(value=session.names[selected],onValueChange={session.names[selected]=it.take(24)},
            label={Text("Gesture ${selected+1}",color=soft)},singleLine=true,
            colors=OutlinedTextFieldDefaults.colors(focusedTextColor=Color.White,unfocusedTextColor=Color.White))
        Button(enabled=session.names[selected].isNotBlank(),onClick={session.prepare(selected,now)}) {
            Text(if (session.count(selected)>0) "Retrain this slot" else "Train this slot")
        }
        OutlinedButton(enabled=(0..4).count { session.count(it)==3 }>=2,onClick={session.prepare(-1,now)}) {
            Text("Recognize live · 2+ slots",color=mint)
        }
    } else Button(onClick={session.stop()}) { Text("Pause") }
    Text(session.message,color=mint)
    Text("Matches request a watch buzz and mark the Blueprint timeline by slot. Keep the phone steady during recognition.",color=soft,fontSize=12.sp)
}
