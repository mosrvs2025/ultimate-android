package app.ultimate

import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** State changed by a test that ends at once must not make the next screen wait for ever. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class) @FixMethodOrder(MethodSorters.NAME_ASCENDING) @Config(sdk = [34], application = android.app.Application::class)
class ComposeAfterEachTestTest {
    private fun screen() = runComposeUiTest { val n = mutableIntStateOf(0); setContent { Text("n ${n.intValue}"); LaunchedEffect(Unit) { n.intValue++ } }; onNodeWithText("n 1").assertExists() }
    @Test fun a_aScreen() = screen()
    @Test fun b_aChangeAndTheEnd() { left.intValue++ }
    @Test fun c_theNextScreenStillWorks() = screen()
    companion object { val left = mutableIntStateOf(0) }
}
