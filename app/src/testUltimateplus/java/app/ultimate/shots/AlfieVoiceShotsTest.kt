package app.ultimate.shots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.ultimate.UltimateApp
import app.ultimate.core.UltimateTheme
import app.ultimate.core.alive.Scaffold
import app.ultimate.inbox.Cheers
import app.ultimate.inbox.CheersCard
import app.ultimate.inbox.Rec
import app.ultimate.orb.Play
import app.ultimate.orb.PlayTalk
import app.ultimate.voice.say.AlfieVoice
import app.ultimate.voice.say.ModelRow
import app.ultimate.voice.say.Spoken
import app.ultimate.voice.say.VoiceModel
import app.ultimate.voice.say.VoiceTiles
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Choosing the helper's voice, and who likes your stuff. Pictures only when asked for. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AlfieVoiceShotsTest {
    @get:Rule val compose = createComposeRule()
    private fun save(name: String) { val dir = System.getProperty("screenshots.dir") ?: return; compose.onRoot().captureRoboImage(File(dir, "$name.png"), RoborazziOptions(taskType = RoborazziTaskType.Record)) }

    @Test fun picking() {
        val picked = mutableListOf<AlfieVoice>()
        compose.setContent { UltimateTheme { Scaffold { pad -> Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { MaterialTheme.colorScheme.let { c ->
            @androidx.compose.runtime.Composable fun row(s: VoiceModel.State, all: Boolean = true) = ModelRow(s, all, AlfieVoice.LittlePuck, c.onSurface, c.onSurfaceVariant, c.primary, c.onPrimary, c.surfaceContainerHighest.copy(alpha = 0.6f), {}, {}, {})
            VoiceTiles(AlfieVoice.LittlePuck, true, c.onSurface, c.onSurfaceVariant, c.primary, c.onPrimary, c.surfaceContainerHighest.copy(alpha = 0.6f), onPick = { picked += it }) { row(VoiceModel.State.Missing); row(VoiceModel.State.Getting(0.42f)); row(VoiceModel.State.Ready(0.7f)) }
        } } } } }
        compose.onNodeWithContentDescription("Bella. Warm and lively").performClick(); compose.onNodeWithText("Get it").assertExists(); assertEquals(listOf(AlfieVoice.Bella), picked); save("alfie-voices")
    }

    @Test fun cheers() {
        val now = System.currentTimeMillis(); fun r(t: String, pkg: String, app: String) = Rec(pkg, app, now, app, t)
        val l = listOf(r("anna_k, ben and 11 others liked your reel.", "com.instagram.android", "Instagram"), r("anna_k commented on your reel: \"no way\"", "com.instagram.android", "Instagram"), r("5 people liked your video", "com.zhiliaoapp.musically", "TikTok"), r("cleo started following you.", "com.instagram.android", "Instagram"), r("Your video has 1.2K likes", "com.google.android.youtube", "YouTube")).mapNotNull(Cheers::of)
        compose.setContent { UltimateTheme { Scaffold { pad -> Column(Modifier.padding(pad).padding(16.dp)) { CheersCard(l) } } } }
        compose.onNodeWithText("18").assertExists(); save("cheers-card")
    }

    /** Every recording is where the list says, is a sound file, and every voice has them all. */
    @Test fun recordings() {
        val app = ApplicationProvider.getApplicationContext<UltimateApp>(); val all = app.assets.open("voice/lines.json").bufferedReader().use { Spoken.parse(it.readText()) }; val pack = app.assets.open("voice/lines.pack").use { it.readBytes() }
        assertEquals(AlfieVoice.entries.filter { it != AlfieVoice.Phone }.map { it.id }.toSet(), all.keys)
        all.forEach { (v, clips) -> clips.forEach { (line, c) -> assertTrue("$v: $line", c.size > 1_000 && c.at + c.size <= pack.size && String(pack, c.at.toInt(), 4) == "OggS") } }
        AlfieVoice.entries.filter { it != AlfieVoice.Phone }.forEach { v -> assertNotNull(Spoken.find(app, v, Spoken.HELLO)); assertNotNull(Spoken.find(app, v, PlayTalk.all(Play.Splat)[0])); assertEquals(300 * 256 * 2, app.assets.open("voice/${v.id}.voice").use { it.readBytes().size }) }
        val o = org.json.JSONArray(app.assets.open("voice/voices.json").bufferedReader().use { it.readText() }); for (i in 0 until o.length()) o.getJSONObject(i).let { j -> val v = AlfieVoice.of(j.getString("id")); assertEquals(v.speed, j.getDouble("speed").toFloat(), 1e-4f); assertEquals(v.pitch, j.getDouble("pitch").toFloat(), 1e-4f) }
    }
}
