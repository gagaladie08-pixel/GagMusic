package com.gagmusic.app

import com.gagmusic.app.data.WrappedCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WrappedCalendarTest {
    private fun day(text: String) = LocalDate.parse(text)

    @Test fun theFirstEditionOpensOnChristmasDay() {
        assertNull(WrappedCalendar.headerEdition(day("2026-12-24")))
        assertEquals(2026, WrappedCalendar.headerEdition(day("2026-12-25")))
    }

    @Test fun theIconStaysUntilTheEndOfJanuaryThenMovesToTheSettings() {
        assertEquals(2026, WrappedCalendar.headerEdition(day("2027-01-31")))
        assertEquals(emptyList<Int>(), WrappedCalendar.settingsEditions(day("2027-01-31")))
        assertNull(WrappedCalendar.headerEdition(day("2027-02-01")))
        assertEquals(listOf(2026), WrappedCalendar.settingsEditions(day("2027-02-01")))
    }

    @Test fun laterEditionsOpenOnTheFirstOfJanuary() {
        assertNull(WrappedCalendar.headerEdition(day("2027-12-31")))
        assertEquals(2027, WrappedCalendar.headerEdition(day("2028-01-01")))
        assertEquals(listOf(2026), WrappedCalendar.settingsEditions(day("2028-01-01")))
        assertEquals(listOf(2027, 2026), WrappedCalendar.settingsEditions(day("2028-02-01")))
    }
}
