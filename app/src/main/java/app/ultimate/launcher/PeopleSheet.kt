package app.ultimate.launcher

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.nightFill
import app.ultimate.core.LiquidButton
import app.ultimate.core.LiquidInput
import app.ultimate.orb.BuddyFace
import app.ultimate.orb.BuddyLook
import app.ultimate.orb.Mood
import kotlinx.coroutines.delay
import java.util.Date

private val TINTS = listOf(0xFF3FE0CC to 0xFF4F8DFF, 0xFFFF8FB1 to 0xFF9A6BFF, 0xFFFFC46B to 0xFFFF7A59, 0xFF9BE36B to 0xFF2FB8A6, 0xFF7FB6FF to 0xFF6F5BFF, 0xFFFFA3E0 to 0xFFFF6B8B)

@Composable
internal fun Circle(p: Person, size: Dp) {
    val (a, b) = TINTS[Math.floorMod(p.tint, TINTS.size)]
    Box(Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Color(a), Color(b)))), contentAlignment = Alignment.Center) {
        Text(p.initial, color = Color(0xFF081018), fontSize = (size.value * 0.44f).sp, fontWeight = FontWeight.SemiBold)
    }
}

private enum class PeoplePage { List, New, Guest }

/** Who is using the phone: switch, add somebody, or hand it to a guest. */
@Composable
internal fun PeopleSheet(people: People, repo: LauncherRepo, apps: List<HomeApp>, onGo: (String) -> Unit, onClose: () -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    var page by remember { mutableStateOf(PeoplePage.List) }
    androidx.activity.compose.BackHandler { if (page == PeoplePage.List) onClose() else page = PeoplePage.List }
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.statusBarsPadding().navigationBarsPadding().imePadding().padding(12.dp).widthIn(max = 480.dp).fillMaxWidth().clip(shape).background(look.sheet)
            .border(1.dp, Brush.linearGradient(listOf(th.a.copy(alpha = 0.45f), look.fg.copy(alpha = 0.08f), th.b.copy(alpha = 0.35f))), shape)
            .clickable(remember { MutableInteractionSource() }, null) {}.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (page) {
                PeoplePage.List -> Everyone(people, onGo, { page = PeoplePage.New }, { page = PeoplePage.Guest })
                PeoplePage.New -> New(people, onGo)
                PeoplePage.Guest -> GuestApps(people, repo, apps, onGo)
            }
        }
    }
}

@Composable
private fun Title(t: String, sub: String) {
    val look = LocalLook.current
    Text(t, color = look.fg, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.face)
    Text(sub, color = look.dim, fontSize = 14.sp, lineHeight = 20.sp, fontFamily = look.face)
}

@Composable
private fun ColumnScope.Everyone(people: People, onGo: (String) -> Unit, onNew: () -> Unit, onGuest: () -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val all by people.all.collectAsState(); val now by people.now.collectAsState()
    var sure by remember { mutableStateOf<String?>(null) }
    Title("Who's using the phone?", "Everyone gets their own home screen: apps, dock and look. The apps themselves, and Android's notifications, are shared.")
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (p in all) {
            if (sure == p.id) Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Forget ${p.name} and their home screen?", color = look.fg, fontSize = 15.sp, fontFamily = look.face, modifier = Modifier.weight(1f))
                Say("Keep", look.dim) { sure = null }; Say("Forget", Color(0xFFFF8A8A)) { people.remove(p.id); sure = null }
            } else Line({ Circle(p, 40.dp) }, p.name, if (p.id == now) "On now" else null, onClick = { if (p.id != now) onGo(p.id) }) {
                if (p.id == now) Icon(Icons.Rounded.Check, null, tint = th.a, modifier = Modifier.size(24.dp))
                // Only you can take somebody away.
                else if (now == PeopleMath.OWNER) Icon(Icons.Rounded.Close, "Forget ${p.name}", tint = look.dim, modifier = Modifier.size(48.dp).clip(CircleShape).clickable { sure = p.id }.padding(14.dp))
                else if (p.id == PeopleMath.OWNER) Icon(Icons.Rounded.Lock, "Asks for the screen lock", tint = look.dim, modifier = Modifier.size(20.dp))
            }
        }
        if (now == PeopleMath.OWNER) {
            Line({ Sign(Icons.Rounded.PersonOutline) }, "Guest", "Only the apps you pick", onClick = onGuest) {}
            if (all.size < PeopleMath.MOST) Line({ Sign(Icons.Rounded.Add) }, "Add someone", null, onClick = onNew) {}
        }
    }
}

@Composable
private fun Say(t: String, c: Color, onClick: () -> Unit) = Text(t, color = c, fontSize = 15.sp, fontWeight = FontWeight.Medium, fontFamily = LocalLook.current.face, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 14.dp))

@Composable
private fun Sign(i: ImageVector) { val look = LocalLook.current; Box(Modifier.size(40.dp).clip(CircleShape).background(look.fg.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) { Icon(i, null, tint = look.fg.copy(alpha = 0.85f), modifier = Modifier.size(22.dp)) } }

@Composable
private fun Line(lead: @Composable () -> Unit, name: String, sub: String?, onClick: () -> Unit, end: @Composable () -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        lead()
        Column(Modifier.weight(1f)) {
            Text(name, color = look.fg, fontSize = 17.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = look.dim, fontSize = 13.sp, fontFamily = look.face)
        }
        end()
    }
}

@Composable
private fun New(people: People, onGo: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    fun make() { people.add(name)?.let { onGo(it.id) } }
    Title("Who is it?", "They start with a fresh home screen. Coming back to yours asks for your fingerprint or PIN.")
    LiquidInput(name, { name = it }, "Their name", ::make, Modifier.fillMaxWidth())
    LiquidButton("Make their home screen", ::make, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
}

@Composable
private fun ColumnScope.GuestApps(people: People, repo: LauncherRepo, apps: List<HomeApp>, onGo: (String) -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    val picked by people.guestApps.collectAsState()
    val mine = LocalContext.current.packageName
    val list = remember(apps) { apps.filter { it.pkg != mine } }
    val on = picked.filter { p -> list.any { it.pkg == p } }
    Title("What may a guest open?", "They see only these. Ultimate, ${app.ultimate.orb.Called.now} and your home stay shut until you unlock. Android's own notifications and recent apps still work, so it's for lending your phone, not for hiding things.")
    LazyVerticalGrid(GridCells.Adaptive(84.dp), Modifier.weight(1f, fill = false).heightIn(max = 420.dp)) {
        items(list, key = { it.pkg }) { a ->
            val yes = a.pkg in picked
            Box(contentAlignment = Alignment.TopEnd) {
                AppCell(repo, a, if (yes) 1f else 0.55f) { people.setGuestApps(if (yes) picked - a.pkg else picked + a.pkg) }
                if (yes) Box(Modifier.padding(6.dp).size(20.dp).clip(CircleShape).background(th.a), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, "Picked", tint = Color(0xFF05202A), modifier = Modifier.size(14.dp)) }
            }
        }
    }
    LiquidButton(if (on.isEmpty()) "Pick an app first" else "Hand it over with ${on.size} " + if (on.size == 1) "app" else "apps", { onGo(PeopleMath.GUEST) }, Modifier.fillMaxWidth(), enabled = on.isNotEmpty())
}

@Composable
private fun AppCell(repo: LauncherRepo, a: HomeApp, strong: Float, onClick: () -> Unit) {
    val look = LocalLook.current; val th = LocalLauncherTheme.current
    var icon by remember(a.pkg) { mutableStateOf(repo.icon(a.pkg)) }
    LaunchedEffect(a.pkg) { if (icon == null) icon = repo.loadIcon(a.pkg) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(icon, 52.dp, look.iconShape, a.label, th)
        Text(a.label, color = look.fg.copy(alpha = strong), fontSize = 12.sp, fontFamily = look.face, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

/** All a guest sees: the time, the apps they may open, and the way back for you. */
@Composable
internal fun GuestHome(repo: LauncherRepo, picked: List<String>, onBack: () -> Unit) {
    val c = LocalContext.current; val apps by repo.apps.collectAsState()
    val list = remember(apps, picked) { picked.mapNotNull { p -> apps.firstOrNull { it.pkg == p } } }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(60_000 - now % 60_000) } }
    val look = LocalLook.current
    Column(Modifier.fillMaxSize().nightFill(Color(0xFF0B1424)).safeDrawingPadding().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(28.dp))
        if (app.ultimate.BuildConfig.HAS_ORB) BuddyFace(BuddyLook.Dots, Mood.Happy, Modifier.size(76.dp))
        Text(DateFormat.getTimeFormat(c).format(Date(now)), color = Color.White, fontSize = 60.sp, fontWeight = FontWeight.Light, fontFamily = look.face, modifier = Modifier.padding(top = 10.dp))
        Text("Hi, guest. Make yourself at home.", color = Color.White.copy(alpha = 0.7f), fontSize = 16.sp, fontFamily = look.face, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        LazyVerticalGrid(GridCells.Adaptive(88.dp), Modifier.weight(1f).widthIn(max = 560.dp)) { items(list, key = { it.pkg }) { a -> AppCell(repo, a, 0.92f) { runCatching { c.packageManager.getLaunchIntentForPackage(a.pkg)?.let { c.startActivity(it) } } } } }
        Row(Modifier.padding(vertical = 14.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.09f)).clickable(onClick = onBack).padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(18.dp)); Spacer(Modifier.width(10.dp))
            Text("Not a guest", color = Color.White, fontSize = 15.sp, fontFamily = look.face)
        }
    }
}
