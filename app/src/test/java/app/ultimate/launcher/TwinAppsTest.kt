package app.ultimate.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwinAppsTest {
    @Test fun aCopyIsNamedAfterItsProfile() {
        assertEquals("com.chat@95", TwinMath.key("com.chat", 95)); assertEquals("com.chat" to 95, TwinMath.parse("com.chat@95"))
        assertNull(TwinMath.parse("com.chat")); assertNull(TwinMath.parse("@95")); assertNull(TwinMath.parse("com.chat@x"))
    }
    @Test fun secureFolderIsNeverShown() { assertFalse(TwinMath.mayShow(150)); assertFalse(TwinMath.mayShow(151)); assertTrue(TwinMath.mayShow(95)); assertTrue(TwinMath.mayShow(10)) }
    @Test fun aSecondCopyAndAWorkAppReadDifferently() {
        assertTrue(TwinMath.isCopy(95, null)); assertTrue(TwinMath.isCopy(11, "android.os.usertype.profile.CLONE")); assertFalse(TwinMath.isCopy(10, "android.os.usertype.profile.MANAGED"))
        assertEquals("Chat 2", TwinMath.name("Chat", true)); assertEquals("Chat (work)", TwinMath.name("Chat", false))
    }
}
