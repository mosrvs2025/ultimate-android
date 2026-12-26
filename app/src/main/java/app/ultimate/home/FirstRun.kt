package app.ultimate.home

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.Liquid
import app.ultimate.core.LiquidButton
import app.ultimate.launcher.HomeActivity
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Mood
import app.ultimate.orb.OrbService

/** The two things that make the phone feel like Ultimate, each something Android asks you to confirm. */
enum class FirstStep(val title: String, val why: String, val button: String) {
    Alfie("Keep me on screen", "I float at the edge, over any app. Tap me to ask for something, or throw me around.", "Turn Alfie on"),
    Home("Make this your home screen", "Your favourite apps in a list, with every app under your thumb. You can switch back any time.", "Use this home screen"),
}

/** What is done, what was passed over, and so what the one big button does next. Pure. */
data class FirstRunState(val done: Set<FirstStep> = emptySet(), val passed: Set<FirstStep> = emptySet()) {
    val next: FirstStep? get() = FirstStep.entries.firstOrNull { it !in done && it !in passed }
    val title: String get() = when {
        next == FirstStep.Alfie -> "Hi, I'm ${app.ultimate.orb.Called.now}."
        next == FirstStep.Home && FirstStep.Alfie in done -> "I'm here now!"
        next == FirstStep.Home -> "One more thing."
        done.isEmpty() -> "Whenever you like."
        else -> "All set."
    }
    val words: String get() = when {
        next == FirstStep.Alfie -> "I live in your phone. Two quick things and we're ready."
        next == FirstStep.Home -> "Want me to look after your home screen too?"
        done.isEmpty() -> "Both are in Settings if you change your mind."
        FirstStep.Home in done -> "Press Home any time and you'll find me there."
        else -> "Have a look around."
    }
    val button: String get() = next?.button ?: if (FirstStep.Home in done) "Take me home" else "Let's go"
    val mood: Mood get() = when { next == FirstStep.Alfie -> Mood.Waving; done.isNotEmpty() -> Mood.Happy; else -> Mood.Calm }
}

internal fun isHomeApp(c: Context): Boolean =
    c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.let { it.packageName == c.packageName && it.name == HomeActivity::class.java.name } == true

/** Android's own question about the home app: a sheet where the phone has one, its settings page otherwise. */
internal fun askForHome(c: Context): Intent {
    val roles = if (Build.VERSION.SDK_INT >= 29) c.getSystemService(RoleManager::class.java) else null
    return if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) roles.createRequestRoleIntent(RoleManager.ROLE_HOME) else Intent(Settings.ACTION_HOME_SETTINGS)
}

/** The first thing you see on a fresh install: Alfie waves, and one button walks you through turning him on and making this your home screen. */
@Composable
internal fun FirstRun(onDone: () -> Unit) {
    val c = LocalContext.current
    fun look() = buildSet { if (OrbService.on(c) && Settings.canDrawOverlays(c)) add(FirstStep.Alfie); if (isHomeApp(c)) add(FirstStep.Home) }
    var done by remember { mutableStateOf(look()) }
    var passed by rememberSaveable { mutableStateOf("") }
    // Came back from Android's page without switching it on: say what to look for.
    var missed by rememberSaveable { mutableStateOf(false) }
    val s = FirstRunState(done, passed.split(',').mapNotNull { n -> FirstStep.entries.firstOrNull { it.name == n } }.toSet())
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(c) && s.next == FirstStep.Alfie) OrbService.set(c, true)
        val was = s.next; done = look(); missed = was != null && was !in done
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { done = look() }
    fun pass() { s.next?.let { passed += ",${it.name}" }; missed = false }
    BackHandler { if (s.next != null) pass() else onDone() }
    FirstRunPage(s, missed, onNext = {
        when (s.next) {
            FirstStep.Alfie -> if (Settings.canDrawOverlays(c)) { OrbService.set(c, true); done = look() + FirstStep.Alfie }
                else ask.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.packageName)))
            FirstStep.Home -> ask.launch(askForHome(c))
            null -> { onDone(); if (FirstStep.Home in s.done) c.startActivity(Intent(c, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }, onPass = ::pass, onDetails = { c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.packageName))) })
}

@Composable
internal fun FirstRunPage(s: FirstRunState, missed: Boolean, onNext: () -> Unit, onPass: () -> Unit, onDetails: () -> Unit) {
    val title = MaterialTheme.typography.titleLarge.fontFamily
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1424), Color(0xFF05070D))))
        .background(Brush.radialGradient(listOf(Liquid.violet.copy(alpha = 0.28f), Color.Transparent), radius = 900f))
        // Nothing underneath can be pressed by accident.
        .clickable(remember { MutableInteractionSource() }, null) {}, contentAlignment = Alignment.TopCenter) {
        Column(Modifier.safeDrawingPadding().widthIn(max = 520.dp).fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Spacer(Modifier.height(24.dp))
                BuddyFace(BuddyLook.Dots, s.mood, Modifier.size(168.dp))
                Spacer(Modifier.height(22.dp))
                AnimatedContent(s.title to s.words, label = "words") { (t, w) ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, fontFamily = title, textAlign = TextAlign.Center)
                        Text(w, color = Color.White.copy(alpha = 0.72f), fontSize = 17.sp, lineHeight = 24.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                Spacer(Modifier.height(28.dp))
                for (step in FirstStep.entries) { StepRow(step, done = step in s.done, now = step == s.next); Spacer(Modifier.height(10.dp)) }
                if (missed && s.next == FirstStep.Alfie) {
                    Text("It's still off. On Android's page, find Ultimate and switch it on. If the switch is grey, open App info, tap the three dots, then Allow restricted settings.",
                        color = Liquid.teal, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
                    TextButton(onDetails) { Text("Open App info") }
                } else if (missed && s.next == FirstStep.Home) Text("It's still your old one. Pick Ultimate in Android's list.", color = Liquid.teal, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            }
            LiquidButton(s.button, onNext, Modifier.fillMaxWidth())
            // Its place is kept, so the big button never moves.
            Box(Modifier.height(56.dp), contentAlignment = Alignment.Center) { if (s.next != null) TextButton(onPass) { Text("Not now", color = Color.White.copy(alpha = 0.7f)) } }
        }
    }
}

@Composable
private fun StepRow(step: FirstStep, done: Boolean, now: Boolean) {
    val shape = RoundedCornerShape(22.dp)
    val tick by animateFloatAsState(if (done) 1f else 0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow), label = "tick")
    Row(Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = if (now) 0.10f else 0.045f))
        .border(1.dp, if (now) Brush.linearGradient(listOf(Liquid.teal, Liquid.violet)) else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.05f))), shape)
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(28.dp).clip(CircleShape).border(1.5.dp, if (done) Liquid.teal else Color.White.copy(alpha = 0.35f), CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().scale(tick).clip(CircleShape).background(Liquid.teal), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, if (done) "Done" else null, tint = Color(0xFF05202A), modifier = Modifier.size(18.dp)) }
        }
        Column(Modifier.weight(1f)) {
            Text(step.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            Text(step.why, color = Color.White.copy(alpha = 0.64f), fontSize = 14.sp, lineHeight = 19.sp)
        }
    }
}
