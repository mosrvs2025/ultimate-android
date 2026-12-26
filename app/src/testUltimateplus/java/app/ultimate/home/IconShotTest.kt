package app.ultimate.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The app's icon is Alfie: white eyes on his dark face, in his glow. Draws it as a launcher would, big and small, plain and themed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconShotTest {
    @Test fun theIconIsAlfie() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val icon = c.getDrawable(app.ultimate.R.mipmap.ic_launcher) as AdaptiveIconDrawable
        assertNotNull(icon.monochrome)
        val sheet = Bitmap.createBitmap(1000, 420, Bitmap.Config.ARGB_8888); val k = Canvas(sheet); k.drawColor(Color.rgb(24, 32, 48))
        fun put(x: Int, y: Int, s: Int) { icon.setBounds(x, y, x + s, y + s); icon.draw(k) }
        put(10, 10, 400); put(430, 10, 192); put(430, 220, 96); put(540, 220, 48)
        icon.monochrome!!.apply { setTint(Color.WHITE); setBounds(600, 10, 1000, 410); draw(k) }
        // The left eye, then the face under it, then the glow at the edge. The icon shows the middle 72 of its 108.
        fun at(x: Float, y: Float) = sheet.getPixel((10 + (x - 18) / 72 * 400).toInt(), (10 + (y - 18) / 72 * 400).toInt())
        assertTrue(Color.luminance(at(48f, 48f)) > 0.95f); assertTrue(Color.luminance(at(40f, 66f)) < 0.05f); assertTrue(Color.luminance(at(54f, 21f)) > 0.15f)
        System.getProperty("screenshots.dir")?.let { d -> File(d, "app-icon.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
