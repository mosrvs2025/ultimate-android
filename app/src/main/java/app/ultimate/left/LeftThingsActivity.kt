package app.ultimate.left

import app.ultimate.core.nightFill
import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.ultimate.core.GlassCard
import app.ultimate.core.GooeySwitch
import app.ultimate.core.Liquid
import app.ultimate.core.LiquidButton
import app.ultimate.core.UltimateTheme
import java.util.Locale

/** Where did I leave it: the switch, what Android still has to allow, and each thing with where it last let go. */
class LeftThingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); enableEdgeToEdge(); setContent { UltimateTheme { LeftThingsScreen { finish() } } } }

    companion object {
        fun map(c: Context, s: Spot, label: String) {
            val at = String.format(Locale.US, "%.5f,%.5f", s.lat, s.lon)
            runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at(${Uri.encode(label)})")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Toast.makeText(c, "No map app on this phone", Toast.LENGTH_SHORT).show() }
        }
    }
}

private val ThingKind.icon get() = when (this) {
    ThingKind.Buds -> Icons.Rounded.Headphones; ThingKind.Watch -> Icons.Rounded.Watch; ThingKind.Car -> Icons.Rounded.DirectionsCar; ThingKind.Speaker -> Icons.Rounded.Speaker
    ThingKind.Computer -> Icons.Rounded.Computer; ThingKind.Phone -> Icons.Rounded.Smartphone; ThingKind.Other -> Icons.Rounded.Bluetooth
}

@Composable
private fun Say(t: String, size: Int = 14, dim: Boolean = true, modifier: Modifier = Modifier) = Text(t, modifier, color = if (dim) Liquid.dim else Color.White, fontSize = size.sp, lineHeight = (size * 1.4f).sp)

/** [paired] stands in for the phone's own list in tests. */
@Composable
internal fun LeftThingsScreen(paired: ((Context) -> List<Thing>) = LeftAndroid::paired, onClose: () -> Unit) {
    val c = LocalContext.current; val store = remember { LeftStore.get(c) }
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val kept by store.things.collectAsState()
    val on = remember(tick) { store.on }; val bluetooth = remember(tick) { LeftAndroid.bluetooth(c) }; val location = remember(tick) { LeftAndroid.location(c) }; val always = remember(tick) { LeftAndroid.always(c) }
    var refused by remember { mutableStateOf(false) }
    fun appPage() = c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null)))
    val first = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (LeftAndroid.bluetooth(c)) store.turn(true) else refused = true; tick++ }
    var askedAt by remember { mutableLongStateOf(0L) }
    // Back at once means Android showed nothing (it stops asking after two refusals), so open the page where it can be changed.
    val more = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok && SystemClock.elapsedRealtime() - askedAt < 600) appPage(); tick++ }
    Column(Modifier.fillMaxSize().nightFill(Liquid.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 620.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Where did I leave it?", Modifier.weight(1f), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClose).semantics { contentDescription = "Close" }, contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, tint = Liquid.dim) }
            }
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Say("Remember where things disconnect", 17, dim = false, modifier = Modifier.weight(1f).padding(end = 12.dp))
                    GooeySwitch(on, { v -> if (!v) { store.turn(false); tick++ } else if (LeftAndroid.bluetooth(c) && LeftAndroid.location(c)) { store.turn(true); tick++ } else first.launch(LeftAndroid.first.toTypedArray()) }, Modifier.semantics { contentDescription = "Remember where things disconnect" })
                }
                Say("When your earbuds, watch or car disconnect, your phone notes the time and where it was. Then ask in search: \"where are my earbuds?\"")
                Say("Only the latest place for each, only on this phone. It isn't a history of where you've been.")
            }
            if (refused && !bluetooth) GlassCard { Say("Android didn't allow Nearby devices, so it can't tell when something disconnects."); LiquidButton("Open Android's settings", ::appPage) }
            if (on && !location) GlassCard { Say("Location isn't allowed, so it can note the time but not the place."); LiquidButton("Allow location", ::appPage) }
            else if (on && !always) GlassCard(title = "One more step") {
                Say("Things mostly disconnect while your phone is in your pocket. For Android to share the place then, choose \"Allow all the time\" on the next page.")
                Say("Without it, places are only saved while Ultimate or your home screen is showing.")
                LiquidButton("Choose Allow all the time", { if (Build.VERSION.SDK_INT >= 29) { askedAt = SystemClock.elapsedRealtime(); more.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) } })
            }
            if (on) {
                val list = remember(tick, kept) { val now = store.now(); (paired(c).map { p -> now.firstOrNull { it.address == p.address } ?: p } + now).distinctBy { it.address }.sortedWith(compareByDescending<Thing> { maxOf(it.since, it.leftAt) }.thenBy { it.name.lowercase() }) }
                if (list.isEmpty()) Say("Nothing is paired with this phone by Bluetooth yet.")
                else GlassCard(title = "Your things") {
                    list.forEach { t -> val follow = remember(tick, t.address) { !store.skipped(t.address) }; Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
                        val spot = t.spot
                        Row(Modifier.weight(1f).then(if (spot != null) Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).clickable(onClickLabel = "Show on the map") { LeftThingsActivity.map(c, spot, t.name) } else Modifier).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(t.kind.icon, null, tint = if (t.on) Liquid.teal else Liquid.dim, modifier = Modifier.size(24.dp))
                            Column(Modifier.padding(horizontal = 14.dp)) {
                                Say(t.name, 16, dim = false)
                                Say(when {
                                    !follow -> "Not followed"
                                    t.on -> "Connected now"
                                    t.leftAt == 0L -> "Nothing noted yet"
                                    spot == null -> "Disconnected ${ago(t.leftAt)} · no place saved"
                                    else -> "Disconnected ${ago(t.leftAt)} · tap for the map"
                                }, 13)
                            }
                        }
                        GooeySwitch(follow, { v -> store.skip(t.address, !v); tick++ }, Modifier.semantics { contentDescription = "Follow ${t.name}" })
                    } }
                }
            }
            if (kept.any { it.spot != null }) Text("Forget every place", color = Liquid.red, fontSize = 15.sp, modifier = Modifier.clip(CircleShape).clickable { store.forget(); tick++ }.padding(14.dp))
        }
    }
}

private fun ago(at: Long): String = if (System.currentTimeMillis() - at < 60_000) "just now" else DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
