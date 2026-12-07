package com.cosmasbio.mark1.ui.screens

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.cosmasbio.mark1.model.ExamHistoryPage
import com.cosmasbio.mark1.model.ExamHistoryQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

typealias ExamHistoryLoader = (ExamHistoryQuery, StateFlow<Int>) -> Flow<ExamHistoryPage>

@Composable
internal fun rememberExamHistory(
    query: ExamHistoryQuery,
    listState: LazyListState,
    loadHistory: ExamHistoryLoader,
): ExamHistoryPage? {
    var requestedPageCount by rememberSaveable(query) { mutableIntStateOf(1) }
    val requestedPages = remember(query) { MutableStateFlow(requestedPageCount) }
    val history = remember(query, loadHistory) { loadHistory(query, requestedPages) }
    val page by history.collectAsState(initial = null)
    val rowCount = page?.rows?.size ?: 0
    val hasMore = page?.hasMore == true

    LaunchedEffect(listState, rowCount, hasMore) {
        if (hasMore && rowCount > 0) {
            // Prefetch while there are still a few loaded cards to scroll through.
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .first { it >= (rowCount - 4).coerceAtLeast(0) }
            requestedPageCount++
            requestedPages.value = requestedPageCount
        }
    }
    return page
}
