package app.ultimate.orb

import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow

/** Buttons Alfie must not sit on, in screen pixels. Only while their page is in front. */
object KeepClear { val taken = MutableStateFlow<Rect?>(null) }

/** Alfie steps aside for this, and goes back when it is gone. */
@Composable fun Modifier.keepClear(): Modifier {
    var here by remember { mutableStateOf<Rect?>(null) }; val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, here) {
        val mine = here ?: return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { KeepClear.taken.value = mine; try { awaitCancellation() } finally { if (KeepClear.taken.value === mine) KeepClear.taken.value = null } }
    }
    return onGloballyPositioned { val p = it.positionOnScreen(); here = Rect(p.x.toInt(), p.y.toInt(), p.x.toInt() + it.size.width, p.y.toInt() + it.size.height) }
}
