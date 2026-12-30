package com.gagmusic.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignatureRenewalTest {
    @Test fun countsDownToTheNextPeriod() {
        assertNull(signatureRenewalDays(13))
        assertEquals(10L, signatureRenewalDays(14))
        assertEquals(1L, signatureRenewalDays(23))
        assertEquals(10L, signatureRenewalDays(24))
    }
}
