package com.gagmusic.app.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * What the reader left on a screen survives other tabs, other screens and closing the app.
 */

@Composable
fun rememberUiStore(): SharedPreferences {
    val context = LocalContext.current
    return remember(context) { context.getSharedPreferences("gagmusic_ui", Context.MODE_PRIVATE) }
}

@Composable
fun rememberKeptText(key: String, start: String = ""): MutableState<String> {
    val store = rememberUiStore()
    val state = rememberSaveable(key) { mutableStateOf(store.getString(key, start) ?: start) }
    LaunchedEffect(key, state.value) { store.edit().putString(key, state.value).apply() }
    return state
}

@Composable
fun rememberKeptFlag(key: String): MutableState<Boolean> {
    val store = rememberUiStore()
    val state = rememberSaveable(key) { mutableStateOf(store.getBoolean(key, false)) }
    LaunchedEffect(key, state.value) { store.edit().putBoolean(key, state.value).apply() }
    return state
}

@Composable
fun rememberKeptListState(key: String = "list"): LazyListState {
    val state = rememberSaveable(key, saver = LazyListState.Saver) { LazyListState() }
    KeptPosition(key, state, { state.layoutInfo.totalItemsCount },
        { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }, { i, o -> state.scrollToItem(i, o) })
    return state
}

@Composable
fun rememberKeptGridState(key: String): LazyGridState {
    val state = rememberSaveable(key, saver = LazyGridState.Saver) { LazyGridState() }
    KeptPosition(key, state, { state.layoutInfo.totalItemsCount },
        { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }, { i, o -> state.scrollToItem(i, o) })
    return state
}

@Composable
private fun KeptPosition(key: String, state: Any, count: () -> Int, position: () -> Pair<Int, Int>, scroll: suspend (Int, Int) -> Unit) {
    val store = rememberUiStore()
    LaunchedEffect(state) {
        val index = store.getInt("$key:index", 0)
        val offset = store.getInt("$key:offset", 0)
        if (position() == 0 to 0 && (index > 0 || offset > 0)) {
            // Rows may still be loading: an empty list would swallow the position.
            if (withTimeoutOrNull(10_000) { snapshotFlow(count).first { it > index } } != null) scroll(index, offset)
        }
        snapshotFlow(position).distinctUntilChanged().drop(1).collect { (i, o) ->
            store.edit().putInt("$key:index", i).putInt("$key:offset", o).apply()
        }
    }
}

/** An optional id stored as text, empty meaning none. */
fun optional(text: MutableState<String>) = object : kotlin.properties.ReadWriteProperty<Any?, String?> {
    override fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): String? = text.value.ifEmpty { null }
    override fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: String?) { text.value = value.orEmpty() }
}
