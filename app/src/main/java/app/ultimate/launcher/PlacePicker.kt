package app.ultimate.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ultimate.core.alive.TextButton
import app.ultimate.weather.Town
import app.ultimate.weather.Towns
import app.ultimate.weather.WeatherStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the weather should be of: this phone, a place from before, or any town you type. [onPick] with null is "where I am". */
@Composable
internal fun PlacePicker(back: Brush, dim: Color, onBack: () -> Unit, onPick: (Town?) -> Unit) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); var typed by remember { mutableStateOf("") }; var lately by remember { mutableStateOf(WeatherStore.lately(c)) }
    var found by remember { mutableStateOf<List<Town>?>(null) }; var asking by remember { mutableStateOf(false) }; var said by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(typed) { said = null; if (typed.trim().length < 2) { found = null; return@LaunchedEffect }; delay(180); found = withContext(Dispatchers.IO) { Towns.each(c) { Towns.like(it, typed) } } }
    Column(Modifier.padding(16.dp).imePadding().widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(back).verticalScroll(rememberScrollState()).padding(22.dp), Arrangement.spacedBy(6.dp)) {
        Text("Weather for", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.padding(top = 6.dp, bottom = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), tint = dim); Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) { if (typed.isEmpty()) Text("Type a town", color = dim, fontSize = 16.sp)
                BasicTextField(typed, { typed = it.take(60) }, Modifier.fillMaxWidth().semantics { contentDescription = "Type a town" }, singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)) } }
        val l = found
        if (l == null) {
            Place(Icons.Rounded.MyLocation, "Where I am", "Follows this phone", dim) { onPick(null) }
            lately.forEach { t -> Place(Icons.Rounded.Place, t.label(), null, dim, { WeatherStore.forget(c, t); lately = lately - t }) { onPick(t) } }
        } else {
            l.forEach { t -> Place(Icons.Rounded.Place, t.name, t.label().removePrefix(t.name).removePrefix(", "), dim) { onPick(t) } }
            if (l.isEmpty() && said == null) Text("Not in the list on this phone.", color = dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 6.dp))
            said?.let { Text(it, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(vertical = 6.dp)) }
            if (WeatherStore.can) TextButton({ if (!asking) { val q = typed; asking = true; scope.launch { val r = WeatherStore.search(q); asking = false; if (q == typed) { if (r.isNullOrEmpty()) said = if (r == null) "No answer. Are you online?" else "Nothing called that." else found = r } } } }) { Text(if (asking) "Searching\u2026" else "Search online, also postal codes") }
        }
        TextButton(onBack, Modifier.align(Alignment.End)) { Text("Back") }
        Text("Towns from GeoNames, kept on this phone." + if (WeatherStore.can) " Only a search online sends what you typed, to Open-Meteo." else "", color = dim.copy(alpha = 0.8f), fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun Place(icon: ImageVector, name: String, more: String?, dim: Color, onForget: (() -> Unit)? = null, onTap: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onTap).heightIn(min = 50.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(20.dp), tint = dim); Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) { Text(name, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); if (!more.isNullOrBlank()) Text(more, color = dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    if (onForget != null) Box(Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable(onClick = onForget), Alignment.Center) { Icon(Icons.Rounded.Close, "Forget $name", Modifier.size(16.dp), tint = dim) }
}
