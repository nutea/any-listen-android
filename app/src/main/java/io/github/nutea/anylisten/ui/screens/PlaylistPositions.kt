package io.github.nutea.anylisten.ui.screens

import android.util.LruCache
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.nutea.anylisten.core.model.Track

/** Only retain small anchors, not list layouts or song collections, after a route is popped. */
internal class PlaylistPositions {
    private val recent = LruCache<String, Position>(32)

    private data class Position(val index: Int, val offset: Int, val song: String) {
        fun restore(tracks: List<Track>): LazyListState {
            // The heading and the pinned toolbar precede the tracks.
            val row = if (song.isEmpty()) -1 else tracks.indexOfFirst { it.cacheKey == song }
            return LazyListState(if (row >= 0) row + 2 else index, offset)
        }
    }

    private fun LazyListState.position(): Position {
        val index = firstVisibleItemIndex
        val key = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.key as? String
        return Position(index, firstVisibleItemScrollOffset, key.orEmpty())
    }

    @Composable
    fun stateFor(id: String, tracks: List<Track>): LazyListState {
        val state = rememberSaveable(id, saver = listSaver(
            save = { list: LazyListState -> list.position().let { listOf(it.index, it.offset, it.song) } },
            restore = { Position(it[0] as Int, it[1] as Int, it[2] as String).restore(tracks) },
        )) { recent.get(id)?.restore(tracks) ?: LazyListState() }
        DisposableEffect(id, state) {
            onDispose { recent.put(id, state.position()) }
        }
        return state
    }
}
