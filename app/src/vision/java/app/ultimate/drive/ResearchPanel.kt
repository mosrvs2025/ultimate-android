package app.ultimate.drive

import app.ultimate.core.alive.TextButton
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import app.ultimate.core.alive.Button
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*

@Composable
internal fun ResearchPanel(feed: BlueprintFeed, resumed: Boolean, available: Boolean) {
    val ctx=LocalContext.current
    val view=LocalView.current
    val scope=rememberCoroutineScope()
    val green=Color(0xff71f6d3)
    val soft=Color(0xffc2d6e9)
    var open by remember { mutableStateOf(false) }
    var gestures by remember { mutableStateOf(true) }
    var run by remember { mutableStateOf<BlindRun?>(null) }
    var model by remember { mutableStateOf<MotionModel?>(null) }
    var active by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var note by remember { mutableStateOf("") }
    var guess by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    val session=run
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri!=null && session!=null && !active) {
            exporting=true
            scope.launch {
                note=withContext(Dispatchers.IO) {
                    runCatching {
                        checkNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use { session.write(it) }
                        "Saved. Share only the ZIP first."
                    }.getOrDefault("Couldn’t save. Try another destination.")
                }
                exporting=false
            }
        }
    }
    DisposableEffect(active,feed) {
        // By the time this is put away, active is already false, so whether to undo is decided here and not then.
        if (!active || session==null) return@DisposableEffect onDispose {}
        val before=view.keepScreenOn
        view.keepScreenOn=true
        feed.experiment=session
        onDispose {
            feed.experiment=null
            view.keepScreenOn=before
        }
    }
    val original=remember(run) { feed }
    LaunchedEffect(active,resumed,available,feed) {
        if (!active || session==null) return@LaunchedEffect
        if (!resumed || !available || original!==feed) {
            active=false
            run=null
            note="Experiment interrupted. Keep Blueprint open and sources unchanged."
            return@LaunchedEffect
        }
        while (isActive) {
            elapsed=(SystemClock.elapsedRealtimeNanos()-session.start)/1000000
            if (elapsed>=48000) {
                active=false
                feed.experiment=null
                break
            }
            delay(100)
        }
    }
    Column(Modifier.fillMaxWidth().background(Color(0xff14243a),RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Research mode   ·   " + if (active) "LIVE" else if (open) "Close ↑" else "Blind test ↓",
            color=green,modifier=Modifier.fillMaxWidth().clickable(enabled=!active) { open=!open }.padding(vertical=6.dp))
        if (open) {
            if (session==null) {
                Text("Can the sensors tell what you did?",color=Color.White,fontSize=19.sp)
                Text("Optional: connect a watch on your moving wrist and leave a linked phone on the table. Stay seated. Keep this screen open.",color=soft)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("Air drawing","Motion").forEachIndexed { i,label ->
                        TextButton(onClick={gestures=i==0}) { Text(if (gestures==(i==0)) "✓ $label" else label,color=green) }
                    }
                }
                Text(if (gestures) "Pick this phone up and draw in the air with the phone itself: circles, lines or zigzags. This test measures the phone, not your watch. To move the cursor with your arm, open Wave on your watch." else "Follow the prompt with this phone. Keep your movements gentle.",color=soft)
                Button(enabled=resumed && available,onClick={
                    val options=if (gestures) listOf("Circle","Vertical line","Zigzag") else listOf("Hold still","Tilt side to side","Lift and lower")
                    model=null
                    run=BlindRun(SystemClock.elapsedRealtimeNanos(),options)
                    active=true
                    elapsed=0
                    guess=""
                    reveal=false
                    note=""
                }) { Text("Start 48-second test") }
                if (!available) Text("Finish other recordings first.",color=soft)
            } else if (active) {
                val index=(elapsed/8000).toInt().coerceIn(0,5)
                val within=elapsed%8000
                Text("Trial ${index+1} / 6   ·   " + if (within<2000) "Get ready" else "Repeat for ${8-within/1000} s",color=green)
                Text(session.prompts[index],fontSize=26.sp,color=Color.White)
                Box(Modifier.fillMaxWidth().height(5.dp).background(Color.DarkGray)) {
                    Box(Modifier.fillMaxWidth(within/8000f).fillMaxHeight().background(green))
                }
                Text("${session.samples} readings · ${session.counts.size} channels",color=soft)
                TextButton(onClick={feed.experiment=null;active=false;run=null}) { Text("Cancel test",color=green) }
            } else {
                Text("${session.samples} readings · ${session.counts.size} channels",color=Color.White)
                if (!session.complete) Text("Some trials have fewer than 10 readings. Repeat before relying on the result.",color=Color.Yellow)
                if (session.lay) Text("The phone hardly moved in this test, so there is nothing to tell the shapes apart by. Hold the phone and draw with it.",color=Color.Yellow)
                session.dropped()?.let { Text(it,color=Color.Yellow) }
                Text("ZIP includes motion, environment and available linked signals. No GPS, media or answer key. Unencrypted. This screen holds the key until you leave.",color=soft)
                Button(enabled=!exporting && session.samples>0,onClick={save.launch("Blueprint-blind.zip")}) { Text("Export blind ZIP") }
                Text(session.choices.mapIndexed { i,s -> "${i+1} $s" }.joinToString(" · "),color=green)
                Text("Enter six predicted digits before revealing the key. Random guessing averages 2 of 6.",color=soft)
                BasicTextField(value=guess,onValueChange={guess=it.filter { c -> c in '1'..'3' }.take(6)},
                    enabled=!reveal,singleLine=true,textStyle=androidx.compose.ui.text.TextStyle(color=Color.White,fontSize=20.sp),
                    cursorBrush=SolidColor(green),modifier=Modifier.fillMaxWidth().background(Color(0xff08111c)).padding(12.dp))
                if (!reveal) TextButton(onClick={reveal=true}) { Text(if (guess.length==6) "Score & reveal" else "Reveal key",color=green) }
                else Text("Key  "+session.prompts.joinToString("") { (session.choices.indexOf(it)+1).toString() }+
                    (session.score(guess)?.let { "   ·   $it / 6 correct" } ?: ""),color=green)
                val features=remember(session) { session.motion.freeze() }
                val result=remember(session,model) { model?.predict(features) }
                if (features.keys.none { it.startsWith("android.") }) {
                    Text("Not enough motion data in all six trials. Try again with the screen open.",color=soft)
                } else if (model==null) {
                    Text("Followed all six prompts? Use this run as training. Keep the phone grip and linked devices the same for a fresh test.",color=soft)
                    Button(enabled=!exporting && resumed && available,onClick={
                        model=MotionModel(features,session.labels())
                        run=BlindRun(SystemClock.elapsedRealtimeNanos(),session.choices)
                        elapsed=0
                        active=true
                        reveal=false
                        guess=""
                        note=""
                    }) { Text("Learn & test again · 48 s") }
                } else if (result!=null) {
                    if (!reveal) Text("Predictions locked. Reveal the key to compare.",color=green)
                    else {
                        val truth=session.labels()
                        fun hits(digits: String)=digits.indices.count { digits[it]-'0'==truth[it] }
                        Text("Phone alone   ${result.phone}   ·   ${hits(result.phone)}/6",color=green)
                        val combined=result.combined
                        if (combined==null) Text("No linked motion channel covered every trial in both runs.",color=soft)
                        else {
                            val delta=hits(combined)-hits(result.phone)
                            Text("Phone + ${result.devices} linked   $combined   ·   ${hits(combined)}/6",color=green)
                            Text(when {
                                delta>0 -> "$delta more correct with linked sensors."
                                delta<0 -> "${-delta} fewer correct with linked sensors."
                                else -> "Same number correct with linked sensors."
                            },color=soft)
                        }
                        Text("Compared motion variation and intensity. ? means a tie. Scores assume prompts were followed. Repeat before drawing conclusions.",color=soft)
                    }
                }
                TextButton(enabled=!exporting,onClick={run=null;model=null;note=""}) { Text("Clear & try again",color=soft) }
            }
            if (note.isNotEmpty()) Text(note,color=soft)
        }
    }
}
