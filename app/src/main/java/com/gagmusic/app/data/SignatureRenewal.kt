package com.gagmusic.app.data

/**
 * Days left before Signature Nova changes, from the age in days of the first listen.
 * Null before the first period opens. Mirrors the periods of the recipe itself.
 */
fun signatureRenewalDays(firstListenAge: Long): Long? {
    val opening = SIGNATURE_DAYS - 1
    if (firstListenAge < opening) return null
    return SIGNATURE_PERIOD - (firstListenAge - opening) % SIGNATURE_PERIOD
}
