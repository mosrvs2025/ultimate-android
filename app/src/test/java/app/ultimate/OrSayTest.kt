package app.ultimate

import android.app.Application
import android.content.ActivityNotFoundException
import androidx.test.core.app.ApplicationProvider
import app.ultimate.core.orSay
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import kotlin.coroutines.cancellation.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OrSayTest {
    private val c get() = ApplicationProvider.getApplicationContext<Application>()
    @Test fun `a tap that works says nothing`() { ShadowToast.reset(); runCatching { 1 }.orSay(c); assertNull(ShadowToast.getTextOfLatestToast()) }
    @Test fun `a tap that can't says why`() {
        runCatching { throw ActivityNotFoundException() }.orSay(c); assertEquals("Nothing on this phone can open that.", ShadowToast.getTextOfLatestToast())
        runCatching { throw SecurityException("secret detail") }.orSay(c); assertEquals("Android didn't let me open that.", ShadowToast.getTextOfLatestToast())
        runCatching { error("detail") }.orSay(c); assertEquals("That didn't open. Try again.", ShadowToast.getTextOfLatestToast())
    }
    @Test fun `it can be said from another thread`() {
        ShadowToast.reset(); Thread { runCatching { throw ActivityNotFoundException() }.orSay(c) }.apply { start(); join() }
        shadowOf(android.os.Looper.getMainLooper()).idle(); assertEquals("Nothing on this phone can open that.", ShadowToast.getTextOfLatestToast())
    }
    @Test(expected = CancellationException::class) fun `being called off is not a failure`() { runCatching { throw CancellationException() }.orSay(c) }
}
