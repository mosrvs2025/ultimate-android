package app.ultimate.drive

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BlueprintArchiveTest {
    @Test fun archiveHasOnlySessionFilesAndMatchingHashes() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val media = File.createTempFile("blueprint-test", ".jpg",ctx.cacheDir)
        media.writeText("abc")
        val dir = BlueprintFiles.save(ctx,Take(JSONObject(),listOf("""{"eventNs":1}""")),media)
        try {
            val bytes = ByteArrayOutputStream()
            BlueprintFiles.export(dir,bytes)
            val files = mutableMapOf<String,String>()
            ZipInputStream(bytes.toByteArray().inputStream()).use { z ->
                while (true) {
                    val entry = z.nextEntry ?: break
                    files[entry.name] = z.readBytes().decodeToString()
                }
            }
            assertEquals(setOf("manifest.json","timeline.jsonl","capture.jpg"),files.keys)
            val hashes = JSONObject(files.getValue("manifest.json")).getJSONObject("sha256")
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",hashes.getString("capture.jpg"))
            assertEquals(1,JSONObject(files.getValue("timeline.jsonl")).getInt("eventNs"))
        } finally { dir.deleteRecursively() }
    }
}
