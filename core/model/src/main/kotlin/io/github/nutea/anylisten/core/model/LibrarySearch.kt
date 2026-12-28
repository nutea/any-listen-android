package io.github.nutea.anylisten.core.model

data class LibrarySearchHit(val track: Track, val playlistIds: List<String>)

/** Searches only the synchronized library. Song identity, not title, determines duplicates. */
object LibrarySearch {
    class Index internal constructor(internal val rows: List<Pair<LibrarySearchHit, String>>) {
        val all: List<LibrarySearchHit> get() = rows.map { it.first }
        fun find(query: String): List<LibrarySearchHit> {
            val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (terms.isEmpty()) return emptyList()
            return rows.filter { (_, text) -> terms.all { text.contains(it, ignoreCase = true) } }.map { it.first }
        }
    }
    fun index(snapshot: LibrarySnapshot, playlistId: String? = null, previous: Index? = null): Index {
        // Artwork, playlist membership and play history can all change while
        // browsing. Reuse only the phonetics, never the previous Track or origins.
        val prior = previous?.rows?.associateBy { it.first.track.cacheKey }
        val tracks = linkedMapOf<String, Track>()
        val origins = linkedMapOf<String, MutableSet<String>>()
        snapshot.playlists.filter { playlistId == null || it.id == playlistId }.forEach { playlist -> snapshot.tracksByPlaylist[playlist.id].orEmpty().forEach { track ->
            tracks.putIfAbsent(track.cacheKey, track)
            origins.getOrPut(track.cacheKey) { linkedSetOf() }.add(playlist.id)
        } }
        return Index(tracks.map { (key, track) ->
            val old = prior?.get(key)
            val text = old?.takeIf { (hit, _) ->
                hit.track.title == track.title && hit.track.artist == track.artist && hit.track.album == track.album
            }?.second ?: listOf(track.title, track.artist, track.album).joinToString("\n") { field ->
                val syllables = SearchPhonetics.syllables(field)
                field + "\n" + syllables.joinToString("") + "\n" + syllables.joinToString("") { it.take(1) }
            }
            LibrarySearchHit(track, origins.getValue(key).toList()) to text
        })
    }
    fun find(snapshot: LibrarySnapshot, query: String, playlistId: String? = null) = index(snapshot, playlistId).find(query)
}
