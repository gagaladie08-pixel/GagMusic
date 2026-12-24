package com.gagmusic.app.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.gagmusic.app.ui.theme.LocalUniverse
import kotlinx.coroutines.launch

/** Shown only while the playing row is out of sight; [item] is its position in the list. */
@Composable
fun CurrentTrackButton(list: LazyListState, item: Int, modifier: Modifier, tag: String) {
    if (item < 0) return
    val away by remember(list, item) {
        derivedStateOf {
            val rows = list.layoutInfo.visibleItemsInfo
            rows.isNotEmpty() && rows.none { it.index == item }
        }
    }
    if (!away) return
    val scope = rememberCoroutineScope()
    ExtendedFloatingActionButton(
        text = { Text("Titre en cours") },
        icon = { Icon(Icons.Outlined.NearMe, null) },
        onClick = { scope.launch { list.animateScrollToItem(item) } },
        modifier = modifier.testTag(tag),
        containerColor = LocalUniverse.current.primary,
    )
}
