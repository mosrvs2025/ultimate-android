package app.ultimate.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import kotlin.coroutines.cancellation.CancellationException

/** Why something you tapped didn't open, in words. */
internal fun whyNot(e: Throwable): String = when (e) {
    is ActivityNotFoundException -> "Nothing on this phone can open that."
    is SecurityException -> "Android didn't let me open that."
    else -> "That didn't open. Try again."
}

/** For what sits behind a button: a tap that can't do its job says so, rather than nothing happening. */
fun Result<*>.orSay(c: Context) {
    val e = exceptionOrNull() ?: return
    if (e is CancellationException) throw e
    android.util.Log.w("Ultimate", "A tap couldn't open something", e)
    val say = { runCatching { Toast.makeText(c.applicationContext, whyNot(e), Toast.LENGTH_LONG).show() }; Unit }
    if (Looper.myLooper() == Looper.getMainLooper()) say() else Handler(Looper.getMainLooper()).post(say)
}
