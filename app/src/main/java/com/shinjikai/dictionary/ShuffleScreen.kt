package com.shinjikai.dictionary

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.shinjikai.dictionary.data.SearchItem
import com.shinjikai.dictionary.ui.ShinjikaiViewModel
import kotlin.math.abs

@Composable
internal fun ShuffleScreen(
    viewModel: ShinjikaiViewModel,
    onGoBack: () -> Unit,
    onOpenFullEntry: (SearchItem) -> Unit,
    onSpeak: (String) -> Unit
) {
    LaunchedEffect(Unit) { viewModel.ensureShuffleSession() }
    val item = viewModel.shuffleCurrent
    val loading = viewModel.isShuffleLoading
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ShinjikaiHeaderAction(R.drawable.ic_nav_back, stringResource(R.string.nav_back), onGoBack)
            Text(
                stringResource(R.string.shuffle_title),
                modifier = Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.titleLarge
            )
        }
        if (item == null) {
            if (loading) {
                CircularProgressIndicator()
            } else {
                ShinjikaiEmptyState(title = stringResource(R.string.shuffle_empty), iconRes = R.drawable.ic_browse_shuffle)
                TextButton(onClick = viewModel::startShuffleSession) { Text(stringResource(R.string.detail_retry)) }
            }
            return@Column
        }
        val saved = viewModel.isBookmarked(item.id)
        key(item.id) {
            var drag by remember { mutableFloatStateOf(0f) }
            val threshold = with(LocalDensity.current) { 72.dp.toPx() }
            DictionaryEntryCard(
                item = item,
                highlighted = true,
                onClick = { onOpenFullEntry(item) },
                modifier = Modifier
                    .graphicsLayer { translationX = drag }
                    .draggable(
                        state = rememberDraggableState { drag += it },
                        orientation = Orientation.Horizontal,
                        enabled = !loading,
                        onDragStopped = {
                            val advance = abs(drag) > threshold
                            drag = 0f
                            if (advance) viewModel.shuffleNext()
                        }
                    ),
                footer = {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShinjikaiHeaderAction(
                            if (saved) R.drawable.ic_nav_bookmarks_filled else R.drawable.ic_nav_bookmarks,
                            stringResource(if (saved) R.string.detail_saved else R.string.detail_save),
                            { viewModel.toggleBookmark(item) }
                        )
                        ShinjikaiHeaderAction(
                            R.drawable.ic_detail_speaker,
                            stringResource(R.string.detail_pronounce),
                            { onSpeak(item.kana.ifBlank { item.primaryWriting }) }
                        )
                        TextButton(onClick = { onOpenFullEntry(item) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.shuffle_open_full))
                        }
                    }
                }
            )
        }
        Text(stringResource(R.string.shuffle_hint), style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = viewModel::shufflePrevious,
                enabled = viewModel.canShufflePrevious && !loading,
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.shuffle_undo)) }
            Button(onClick = viewModel::shuffleNext, enabled = !loading, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.shuffle_next))
            }
        }
    }
}
