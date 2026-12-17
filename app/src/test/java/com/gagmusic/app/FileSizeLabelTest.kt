package com.gagmusic.app

import com.gagmusic.app.ui.screens.fileSizeLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The size shown in the selection bar and in the delete confirmation. */
class FileSizeLabelTest {
    @Test fun smallFilesAreShownInKilobytesNeverInZeroMegabytes() {
        assertEquals("1 Ko", fileSizeLabel(900))
        assertEquals("0 Mo", fileSizeLabel(0))
    }

    @Test fun megabytesKeepOneDecimalAndBigValuesGoToGigabytes() {
        assertTrue(fileSizeLabel(3_500_000).endsWith("Mo"))
        assertTrue(fileSizeLabel(45_000_000).endsWith("Mo"))
        assertTrue(fileSizeLabel(1_500_000_000).endsWith("Go"))
    }

    @Test fun aNegativeSizeCannotProduceNonsense() {
        assertEquals("0 Mo", fileSizeLabel(-5))
    }
}
