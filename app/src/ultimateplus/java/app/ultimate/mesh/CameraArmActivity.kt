package app.ultimate.mesh

import android.app.Activity
import android.os.Bundle

/**
 * An invisible screen that starts camera mode for one of the owner's own phones (see [Cmd.CAM_START]) and closes at once.
 *
 * Android only lets a camera service start while the app is in front, so the start request opens this for a moment. It is not exported:
 * only this app can open it, and only [MeshHost] does, after [CameraNode.mayStart] said yes. The camera's notification is shown as soon
 * as the service starts, so the camera never runs unseen.
 */
class CameraArmActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        val node = CameraNode.get(this)
        val asker = intent.getStringExtra(EXTRA_VIEWER).orEmpty()
        if (asker.isNotEmpty() && node.mayStart(asker) && !node.armed.value) node.arm()
        finish()
        overridePendingTransition(0, 0)
    }

    companion object { const val EXTRA_VIEWER = "viewer" }
}
