package app.ultimate

import org.robolectric.internal.ShadowProvider

/**
 * Between two tests Robolectric empties the main thread's queue. Compose has one messenger for the whole run that tells screens about changed state, and
 * it remembers that it has already asked to be called. When that call was in the queue that was emptied it never asks again, and every later screen
 * that waits for it hangs. So after each test what it was waiting to do is done here. Found by Robolectric through META-INF/services.
 */
class ComposeAfterEachTest : ShadowProvider {
    override fun reset() {
        runCatching {
            val type = Class.forName("androidx.compose.ui.platform.AndroidUiDispatcher"); fun field(n: String) = type.getDeclaredField(n).apply { isAccessible = true }
            val main = (field("Main\$delegate").get(null) as Lazy<*>).takeIf { it.isInitialized() }?.value as? kotlin.coroutines.CoroutineContext ?: return
            val it = main[kotlin.coroutines.ContinuationInterceptor]
            // What was still waiting belongs to a screen that is gone, so it may fail. It must be out of the way all the same.
            val deliver = type.getDeclaredMethod("performTrampolineDispatch").apply { isAccessible = true }; val waiting = field("toRunTrampolined").get(it) as Collection<*>
            var tries = 0; while (tries++ == 0 || (waiting.isNotEmpty() && tries < 50)) try { deliver.invoke(it) } catch (_: java.lang.reflect.InvocationTargetException) {}
            synchronized(field("lock").get(it)!!) { field("scheduledFrameDispatch").setBoolean(it, false) }
        }.onFailure { throw IllegalStateException("Compose changed inside: see ComposeAfterEachTest", it) }
    }
    override fun getProvidedPackageNames() = emptyArray<String>()
    override fun getShadows() = emptyList<Map.Entry<String, String>>()
}
