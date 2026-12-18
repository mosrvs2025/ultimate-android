package app.ultimate.studio

import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewErrorTest {
    @Test fun theInnermostCauseIsReportedWithTheCode() {
        val e = RuntimeException("Unexpected runtime error", IllegalStateException("wrap", IllegalArgumentException("Unsupported color format 21")))
        assertEquals("Preview couldn't play this clip (ERROR_CODE_UNSPECIFIED): IllegalArgumentException: Unsupported color format 21",
            PreviewError.describe("ERROR_CODE_UNSPECIFIED", e))
    }
    @Test fun withoutACauseTheMessageIsKept() {
        assertEquals("Preview couldn't play this clip (ERROR_CODE_IO_FILE_NOT_FOUND): gone",
            PreviewError.describe("ERROR_CODE_IO_FILE_NOT_FOUND", RuntimeException("gone")))
    }
}
