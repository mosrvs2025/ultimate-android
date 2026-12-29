package app.ultimate.wear

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope

/** For asking the phone again and again: only while this page is in front of you. Back on the watch face it stops, or both batteries pay for a page nobody sees. */
@Composable
internal fun WhileHere(block: suspend CoroutineScope.() -> Unit) { val owner = LocalLifecycleOwner.current; LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED, block) } }
