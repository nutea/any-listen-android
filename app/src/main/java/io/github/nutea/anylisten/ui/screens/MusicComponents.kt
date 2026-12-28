package io.github.nutea.anylisten.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.core.graphics.get
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import io.github.nutea.anylisten.ui.AppViewModel
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import io.github.nutea.anylisten.core.playback.ContainerHolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import io.github.nutea.anylisten.core.data.ArtworkStore
import io.github.nutea.anylisten.R
import io.github.nutea.anylisten.core.model.Playlist
import io.github.nutea.anylisten.core.model.Track
import java.io.File
import android.util.LruCache

@Composable
internal fun Artwork(url: String?, modifier: Modifier = Modifier, seed: String = "", radius: Dp = 8.dp, playlist: Boolean = false) {
    val storedImage = rememberArtwork(url, owner = seed)
    ArtworkImage(storedImage, modifier, radius, playlist)
}

@Composable
internal fun ArtworkImage(storedImage: Any?, modifier: Modifier = Modifier, radius: Dp = 8.dp, playlist: Boolean = false) {
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(radius)), contentAlignment = Alignment.Center) {
        Image(painterResource(if (playlist) R.drawable.cover_default_playlist else R.drawable.cover_default_track),
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (storedImage != null) AsyncImage(model = storedImage, contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

private fun ArtworkStore.Image.request(context: android.content.Context, previous: ImageRequest? = null) =
    ImageRequest.Builder(context).data(file)
        .placeholderMemoryCacheKey(previous?.memoryCacheKey?.key ?: contentKey)
        .crossfade(false).memoryCacheKey(contentKey).diskCacheKey(contentKey).build()

// Local to one slot. Keep the last committed request across URL resolution,
// including a switch to a URL whose file is not readable yet.
private class ArtworkSlot {
    var displayed: ImageRequest? = null
    var resolvedOwner: String? = null
}

@Composable
internal fun rememberArtwork(url: String?, store: ArtworkStore? = null, owner: String? = null): ImageRequest? {
    val context = LocalContext.current
    val artwork = store ?: (context.applicationContext as ContainerHolder).container.artwork
    // Seed the subscription with the current revision. Starting at zero on every
    // re-entry would cancel the first load as soon as the flow is collected.
    val revision by key(url, artwork) {
        remember { artwork.updatesFor(url) }.collectAsState(remember { artwork.revisionFor(url) })
    }
    val slot = remember(artwork) { ArtworkSlot() }
    var storedImage by remember(slot, url) {
        val previous = slot.displayed
        val warm = url?.let(artwork::peekImage)
        mutableStateOf(when {
            url.isNullOrBlank() -> null
            warm != null && warm.contentKey != previous?.memoryCacheKey?.key -> warm.request(context)
            else -> previous
        })
    }
    SideEffect { slot.displayed = storedImage }
    LaunchedEffect(artwork, url, revision, owner) {
        if (url.isNullOrBlank()) return@LaunchedEffect
        var retryDelay = 2_000L
        while (true) {
            try {
                val resolved = artwork.resolveImage(url)
                slot.resolvedOwner = owner
                // A notification or a different URL is not itself a new image.
                if (storedImage?.memoryCacheKey?.key != resolved.contentKey) {
                    storedImage = resolved.request(context, storedImage)
                }
                break
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Keep a known cover while its URL is being supplemented, but
                // never leave an unrelated song on screen after a failed switch.
                if (slot.resolvedOwner != owner) storedImage = null
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(30_000L)
            }
        }
    }
    return storedImage
}

// Keep the sampled colors, not the bitmap. A warm cover should bring its
// background back on the same frame when a player or album page is recreated.
@Composable
internal fun <T : Any> rememberArtworkColor(
    image: Any?, fallback: T, cache: LruCache<String, T>, variant: String = "", sample: (File) -> T,
): T {
    val request = image as? ImageRequest
    val key = request?.memoryCacheKey?.key?.let { it + variant }
    val cached = remember(cache, key) { key?.let(cache::get) }
    val color by produceState(cached ?: fallback, cache, key) {
        if (request == null || key == null) {
            value = fallback
            return@produceState
        }
        val sampled = cached ?: withContext(Dispatchers.IO) {
            (request.data as? File)?.let { runCatching { sample(it) }.getOrNull() }
        }
        if (sampled != null) {
            if (cached == null) cache.put(key, sampled)
            value = sampled
        }
    }
    return cached ?: color
}

private val coverColors = LruCache<String, Color>(128)

@Composable
internal fun rememberCoverAccent(image: Any?, dark: Boolean): Color =
    rememberArtworkColor(image, MaterialTheme.colorScheme.surface, coverColors, if (dark) ":dark" else ":light") {
        CoverAccent.wash(it, dark)
    }

internal object CoverAccent {
    fun wash(file: File, dark: Boolean): Color {
        val hsv = sample(file)
        return if (dark) Color.hsv(hsv[0], (hsv[1] * 0.28f).coerceAtMost(0.32f), 0.16f)
        else Color.hsv(hsv[0], (hsv[1] * 0.14f).coerceAtMost(0.18f), 0.94f)
    }

    private fun sample(file: File): FloatArray {
        val fallback = floatArrayOf(228f, 0.32f, 0.45f)
        val options = BitmapFactory.Options().apply { inSampleSize = 16 }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return fallback
        try {
            var red = 0L
            var green = 0L
            var blue = 0L
            var count = 0
            var y = 0
            while (y < bitmap.height) {
                var x = 0
                while (x < bitmap.width) {
                    val pixel = bitmap[x, y]
                    if (android.graphics.Color.alpha(pixel) > 120) {
                        red += android.graphics.Color.red(pixel)
                        green += android.graphics.Color.green(pixel)
                        blue += android.graphics.Color.blue(pixel)
                        count++
                    }
                    x += 2
                }
                y += 2
            }
            if (count == 0) return fallback
            val hsv = FloatArray(3)
            android.graphics.Color.RGBToHSV((red / count).toInt(), (green / count).toInt(), (blue / count).toInt(), hsv)
            return hsv
        } finally {
            bitmap.recycle()
        }
    }
}

@Composable
internal fun Notice(text: String, error: Boolean = false) {
    Surface(color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (error) Icons.Default.ErrorOutline else Icons.Default.Info, null, Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.bodySmall,
                color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun EmptyContent(icon: ImageVector, title: String, detail: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(37.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
internal fun playlistName(playlist: Playlist): String = when (playlist.id) {
    "default" -> stringResource(R.string.list_default)
    "love" -> stringResource(R.string.list_love)
    "last_played" -> stringResource(R.string.list_last_played)
    else -> playlist.name
}

@Composable
internal fun trackSubtitle(track: Track): String {
    val parts = listOf(track.artist, track.album).filter { it.isNotBlank() }
    return parts.joinToString(" · ").ifBlank { stringResource(R.string.artist_unknown) }
}

@Composable
internal fun ActionLine(label: String, icon: ImageVector, onClick: () -> Unit, enabled: Boolean = true, destructive: Boolean = false) {
    val tint = if (!enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
        else if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(22.dp), tint = tint)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@Composable
internal fun TrackHeading(title: String, artist: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        if (artist.isNotBlank()) Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Completion alone is insufficient when the local file has been removed. */
@Composable
internal fun downloadedTrackKeys(vm: AppViewModel): Set<String> {
    val inventory = vm.inventory.collectAsState()
    return remember(inventory) { derivedStateOf { inventory.value?.verifiedKeys.orEmpty() } }.value
}

internal data class ListPlayback(val key: String?, val isPlaying: Boolean)

/** Song rows do not depend on the playback clock, lyrics or the seek bar. */
@Composable
internal fun listPlayback(vm: AppViewModel): ListPlayback {
    val player = vm.player.collectAsState()
    return remember(player) {
        derivedStateOf { ListPlayback(player.value.track?.cacheKey, player.value.isPlaying) }
    }.value
}
