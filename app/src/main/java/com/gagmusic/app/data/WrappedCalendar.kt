package com.gagmusic.app.data

import java.time.LocalDate

/**
 * When a Gag Wrapped can be opened, and from where.
 *
 * The edition of a year opens on 1 January of the next one and keeps its icon beside the GagMusic title
 * until 31 January. From February it is reached from the settings. The first edition, 2026, opened early,
 * on 25 December 2026.
 */
object WrappedCalendar {
    const val FIRST_EDITION = 2026
    private val FIRST_RELEASE = LocalDate.of(2026, 12, 25)

    fun releaseDate(edition: Int): LocalDate =
        if (edition == FIRST_EDITION) FIRST_RELEASE else LocalDate.of(edition + 1, 1, 1)

    /** The edition whose icon shows on [today], or null. */
    fun headerEdition(today: LocalDate): Int? =
        released(today).lastOrNull()?.takeIf { !today.isAfter(LocalDate.of(it + 1, 1, 31)) }

    /** The editions listed in the settings on [today], newest first. */
    fun settingsEditions(today: LocalDate): List<Int> {
        val inHeader = headerEdition(today)
        return released(today).filter { it != inHeader }.reversed()
    }

    private fun released(today: LocalDate): List<Int> =
        (FIRST_EDITION..today.year).filter { !today.isBefore(releaseDate(it)) }
}
