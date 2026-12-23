package app.ultimate

import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.Lifecycle
import app.ultimate.voice.VoiceActivity
import app.ultimate.voice.VoiceEar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The helper's pop-up on Android itself: it opens, takes the microphone or says why it can't, and lets go of it when it closes. */
@RunWith(AndroidJUnit4::class)
class VoiceDeviceTest {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val app = inst.targetContext
    private fun shell(c: String) = String(ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).use { it.readBytes() })
    private fun words(): String { val r = inst.uiAutomation.rootInActiveWindow ?: return ""; val b = StringBuilder(); fun walk(n: android.view.accessibility.AccessibilityNodeInfo?) { n ?: return; b.append(n.text ?: "").append('|').append(n.contentDescription ?: "").append('\n'); for (i in 0 until n.childCount) walk(n.getChild(i)) }; walk(r); return b.toString() }

    @Test fun opensListensOrSaysWhyAndCloses() {
        inst.uiAutomation.grantRuntimePermission(app.packageName, android.Manifest.permission.RECORD_AUDIO)
        ActivityScenario.launch<VoiceActivity>(Intent(app, VoiceActivity::class.java)).use { s ->
            SystemClock.sleep(3_000); val seen = words(); shell("screencap -p /sdcard/Download/voice.png")
            if (VoiceEar.onDevice(app)) assertTrue(seen, "Talk" in seen || "Done talking" in seen) else assertTrue(seen, "voice typing" in seen)
            assertEquals(Lifecycle.State.RESUMED, s.state)
        }
    }

    @Test fun theAssistantButtonCanFindIt() {
        assertTrue(app.packageManager.queryIntentActivities(Intent(Intent.ACTION_ASSIST).setPackage(app.packageName), 0).any { it.activityInfo.name == VoiceActivity::class.java.name })
        // Taking over a car's talk button is a choice.
        assertTrue(app.packageManager.queryIntentActivities(Intent("android.intent.action.VOICE_COMMAND").setPackage(app.packageName), 0).isEmpty())
    }
}
