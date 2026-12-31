@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.shinjikai.dictionary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import com.shinjikai.dictionary.ui.Screen
import kotlinx.coroutines.launch
import kotlin.math.abs

private val tabs = listOf(Screen.Browse, Screen.History, Screen.Search, Screen.Bookmarks, Screen.Settings)

@Composable
internal fun PrimaryTabsPager(
    requestedTab: Screen?,
    onRequestedTabHandled: () -> Unit,
    isLocked: Boolean,
    onFocusSearchField: () -> Unit,
    content: @Composable (Screen) -> Unit
) {
    val home = tabs.indexOf(Screen.Search)
    val pager = rememberPagerState(initialPage = home) { tabs.size }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val current = tabs[pager.currentPage]

    LaunchedEffect(requestedTab) {
        val target = tabs.indexOf(requestedTab ?: return@LaunchedEffect)
        if (target >= 0) pager.scrollToPage(target)
        onRequestedTabHandled()
    }
    LaunchedEffect(current) {
        if (current != Screen.Search) focus.clearFocus()
    }
    BackHandler(enabled = !isLocked && current != Screen.Search) {
        scope.launch { pager.animateScrollToPage(home) }
    }

    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !isLocked,
            key = { tabs[it].name }
        ) { page -> content(tabs[page]) }

        if (!isLocked && !WindowInsets.isImeVisible) {
            PrimaryBottomBar(
                tabs = tabs,
                currentScreen = current,
                selectionOf = { index ->
                    (1f - abs(pager.currentPage - index + pager.currentPageOffsetFraction)).coerceIn(0f, 1f)
                },
                onTabClick = { screen ->
                    if (screen == Screen.Search && current == screen) {
                        onFocusSearchField()
                    } else {
                        focus.clearFocus()
                        scope.launch { pager.animateScrollToPage(tabs.indexOf(screen)) }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}
