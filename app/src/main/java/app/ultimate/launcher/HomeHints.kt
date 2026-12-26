package app.ultimate.launcher

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Things home can do that you can't see. Each is said once, one a day, and never again after you've done it or closed it. */
internal enum class HomeHint(val says: String) {
    Slide("Slide the clock sideways to travel through your day"),
    Month("Tap the clock to see your month"),
    Move("Hold the clock to move or resize it"),
    Dig("While you slide the clock, pull down for the days before"),
    Week("Hold any app and slide through its week"),
}

/** Pure: which hint is next. [done] ones are over; [lastDay] is when one last ended. */
internal data class HintMemory(val done: Set<HomeHint> = emptySet(), val lastDay: Long = 0) {
    fun next(today: Long): HomeHint? = if (today == lastDay) null else HomeHint.entries.firstOrNull { it !in done }
    fun finish(h: HomeHint, today: Long) = if (h in done) this else HintMemory(done + h, today)
    fun encode() = "$lastDay|" + done.joinToString(",") { it.name }
    companion object {
        fun decode(s: String?): HintMemory = s?.split('|')?.takeIf { it.size == 2 }?.let { (d, l) -> HintMemory(l.split(',').mapNotNull { n -> HomeHint.entries.firstOrNull { it.name == n } }.toSet(), d.toLongOrNull() ?: 0) } ?: HintMemory()
    }
}

internal class HomeHints(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(People.file(context, "launcher"), Context.MODE_PRIVATE)
    private val _memory = MutableStateFlow(HintMemory.decode(prefs.getString("hints", null)))
    val memory: StateFlow<HintMemory> = _memory
    fun finish(h: HomeHint) { val m = _memory.value.finish(h, today()); if (m != _memory.value) { _memory.value = m; prefs.edit().putString("hints", m.encode()).apply() } }
    companion object { fun today() = java.time.LocalDate.now().toEpochDay() }
}

@Composable
internal fun HintLine(hint: HomeHint, modifier: Modifier = Modifier, onClose: () -> Unit) {
    val look = LocalLook.current
    Row(modifier.widthIn(max = 420.dp).clip(RoundedCornerShape(50)).background(look.fg.copy(alpha = 0.07f)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(hint.says, Modifier.weight(1f, fill = false).padding(vertical = 8.dp), color = look.fg.copy(alpha = 0.85f), fontSize = 13.sp, lineHeight = 17.sp, fontFamily = look.face)
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClick = onClose), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, "Close this tip", tint = look.dim, modifier = Modifier.size(16.dp)) }
    }
}
