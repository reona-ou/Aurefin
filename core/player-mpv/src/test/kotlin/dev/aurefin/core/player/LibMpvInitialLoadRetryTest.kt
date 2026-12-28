package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibMpvInitialLoadRetryTest {
    @Test
    fun `shouldAutoRetryInitialLoad allows a single retry only on initial loading failure`() {
        assertTrue(
            LibMpvPlayerController.shouldAutoRetryInitialLoad(
                errorCode = MpvConstants.MPV_ERROR_LOADING_FAILED,
                fileLoaded = false,
                autoRetryUsed = false,
                hasLastLoadOptions = true,
            ),
        )
    }

    @Test
    fun `shouldAutoRetryInitialLoad rejects retry after retry was already used or file loaded`() {
        assertFalse(
            LibMpvPlayerController.shouldAutoRetryInitialLoad(
                errorCode = MpvConstants.MPV_ERROR_LOADING_FAILED,
                fileLoaded = false,
                autoRetryUsed = true,
                hasLastLoadOptions = true,
            ),
        )
        assertFalse(
            LibMpvPlayerController.shouldAutoRetryInitialLoad(
                errorCode = MpvConstants.MPV_ERROR_LOADING_FAILED,
                fileLoaded = true,
                autoRetryUsed = false,
                hasLastLoadOptions = true,
            ),
        )
        assertFalse(
            LibMpvPlayerController.shouldAutoRetryInitialLoad(
                errorCode = -1,
                fileLoaded = false,
                autoRetryUsed = false,
                hasLastLoadOptions = true,
            ),
        )
        assertFalse(
            LibMpvPlayerController.shouldAutoRetryInitialLoad(
                errorCode = MpvConstants.MPV_ERROR_LOADING_FAILED,
                fileLoaded = false,
                autoRetryUsed = false,
                hasLastLoadOptions = false,
            ),
        )
    }
}
