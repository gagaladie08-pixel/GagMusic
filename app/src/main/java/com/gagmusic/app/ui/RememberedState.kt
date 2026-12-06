package com.gagmusic.app.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * A [LazyListState] that survives leaving the screen.
 *
 * Compose only remembers a scroll position with `rememberSaveable`, and only while the
 * composable stays in the tree. Every list in GagMusic used a plain `remember`, so coming
 * back from another tab or another screen landed at the top: the list looked rebuilt from
 * scratch even though the data was intact.
 */
@Composable
fun rememberKeptListState(key: String = "list"): LazyListState = rememberSaveable(key, saver = LazyListState.Saver) { LazyListState() }
