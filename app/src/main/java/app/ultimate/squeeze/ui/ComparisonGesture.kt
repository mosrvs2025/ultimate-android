package app.ultimate.squeeze.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress

/** Only claim horizontal movement. Vertical drags belong to the results list. */
internal fun Modifier.comparisonDivider(fraction: Float, move: (Float) -> Unit): Modifier =
    semantics {
        contentDescription = "Original video visible"
        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        setProgress { value ->
            val next = value.coerceIn(0f, 1f)
            if (next == fraction) false else {
                move(next)
                true
            }
        }
    }.pointerInput(Unit) {
        detectHorizontalDragGestures { change, _ ->
            change.consume()
            move((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f))
        }
    }
