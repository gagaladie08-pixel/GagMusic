package com.gagmusic.app.ambient

private const val MORNING_START = 6
private const val DAY_START = 12
private const val EVENING_START = 18
private const val NIGHT_START = 22

/** Screen brightness of the night screen for an hour of the day (0-23), from 0 to 1. */
fun ambientBrightness(hour: Int): Float = when (hour) {
    in MORNING_START until DAY_START -> .30f
    in DAY_START until EVENING_START -> .40f
    in EVENING_START until NIGHT_START -> .20f
    else -> .15f
}
