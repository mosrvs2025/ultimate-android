package app.ultimate.retouch

import android.graphics.Bitmap
import androidx.compose.runtime.Composable

/** Walking into a photo needs the depth model, which only Ultimate+ can run. */
internal object WalkIn {
    const val CAN = false
    @Composable fun Screen(photo: Bitmap, onClose: () -> Unit) = Unit
}
