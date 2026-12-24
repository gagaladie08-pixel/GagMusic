package com.gagmusic.app.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.Modifier

/** Long titles scroll instead of being cut. */
@OptIn(ExperimentalFoundationApi::class)
internal fun Modifier.titleMarquee(): Modifier = basicMarquee(iterations = Int.MAX_VALUE)
