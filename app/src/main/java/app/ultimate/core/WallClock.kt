package app.ultimate.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

/**
 * The phone's real time and date for screens that stay open a long time (the launcher's home screen above all).
 *
 * A value remembered when a screen first appears goes stale: the home screen can stay composed for days, and a coroutine `delay` does not
 * count time the phone spends asleep. So the time is read again from the system clock whenever Android says it moved (every minute, when the
 * date changes, when the time or time zone is set) and whenever the screen comes back to the front, as well as at each minute boundary.
 */
object WallClock {
    /** The local day number (days since 1970-01-01) of [ms] in [zone]. */
    fun epochDay(ms: Long, zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toEpochDay()

    /** How long to wait from [ms] until just after the next minute starts. */
    fun untilNextMinute(ms: Long): Long = 60_000L - Math.floorMod(ms, 60_000L) + 50L

    internal val ACTIONS = listOf(Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED)
}

/** The current wall-clock time in milliseconds, kept up to date to the minute (see [WallClock]). */
@Composable
fun rememberWallClock(): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { now.longValue = System.currentTimeMillis() }
        }
        val filter = IntentFilter().apply { WallClock.ACTIONS.forEach(::addAction) }
        // These are protected system broadcasts, so NOT_EXPORTED still receives them.
        val registered = runCatching { ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED) }.isSuccess
        onDispose { if (registered) runCatching { context.unregisterReceiver(receiver) } }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_START || e == Lifecycle.Event.ON_RESUME) now.longValue = System.currentTimeMillis() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) { while (true) { delay(WallClock.untilNextMinute(System.currentTimeMillis())); now.longValue = System.currentTimeMillis() } }
    return now
}

/** Today's local day number, which moves on at midnight even while the screen stays open. */
@Composable
fun rememberToday(): Long {
    val now by rememberWallClock()
    val today by remember { derivedStateOf { WallClock.epochDay(now) } }
    return today
}
