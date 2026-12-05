package de.steppicrew.kladde.diary

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

/**
 * Scrolls the page so this part is in sight once it opens (a tile's inputs, the text field), as much
 * of it as fits; again whenever [key] changes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.shownWhenOpened(key: Any): Modifier {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(key) {
        // Once laid out, and after the keyboard has made room.
        delay(SHOW_AFTER_MS)
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester)
}

private const val SHOW_AFTER_MS = 250L
