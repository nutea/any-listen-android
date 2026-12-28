package io.github.nutea.anylisten.core.data

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.net.toUri
import io.github.nutea.anylisten.core.data.gateway.UrlNormalizer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import okhttp3.OkHttpClient
import okio.ByteString.Companion.toByteString

/** Durable artwork: immediate offline access, stale-while-revalidate when connected. */
class ArtworkStore(private val directory: File, http: OkHttpClient, private val online: () -> Boolean = { true }, private val canRefresh: () -> Boolean = { true }) {
    private val revalidator = CacheRevalidator(http)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val changes = MutableStateFlow(0L)
    val updates = changes.asStateFlow()
    private val versions = ConcurrentHashMap<String, Long>()
    fun revisionFor(url: String?): Long = when {
        url == null -> 0L
        url.startsWith("file:") -> url.toUri().path?.let { versions[it] } ?: 0L
        else -> UrlNormalizer.artworkFetchUrls(url).sumOf { candidate -> versions[candidate] ?: 0L }
    }

    fun updatesFor(url: String?) = updates.map { revisionFor(url) }.distinctUntilChanged()

    // Keep only file identities, never a Bitmap, Drawable or Activity. Lazy rows
    // can immediately address Coil's memory cache when they re-enter composition.
    class Image internal constructor(val file: File, val contentKey: String, internal val revision: Long)
    private val images = LruCache<String, Image>(512)

    fun peekImage(url: String): Image? = images.get(url)?.takeIf { it.revision == revisionFor(url) }

    suspend fun resolveImage(url: String): Image = withContext(Dispatchers.IO) {
        val local = url.startsWith("file:")
        // Always go through get for remote artwork so the normal offline / TTL
        // policy still applies. Local files can change outside this store.
        val file = if (local) File(requireNotNull(url.toUri().path)) else get(url)
        if (!local) peekImage(url)?.takeIf { it.file == file }?.let { return@withContext it }
        val revision = revisionFor(url)
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16384)
            while (true) {
                ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val image = Image(file, "artwork:" + digest.digest().toByteString().hex(), revision)
        if (revision == revisionFor(url)) images.put(url, image)
        image
    }

    fun bytes(): Long = directory.listFiles().orEmpty().filter { it.isFile }.sumOf { it.length() }
    fun cached(url: String): File? = UrlNormalizer.artworkFetchUrls(url).firstNotNullOfOrNull { candidate ->
        fileFor(candidate).takeIf { it.isFile && it.length() > 0 }
    }
    suspend fun get(url: String, force: Boolean = false): File {
        val saved = cached(url)
        if (!online()) return saved ?: throw IOException("Artwork unavailable offline")
        if (saved != null && !force) {
            if (online() && canRefresh()) synchronized(jobs) {
                if (jobs[url]?.isActive != true) jobs[url] = scope.launch { runCatching { refresh(url,false) } }
            }
            return saved
        }
        if (saved != null && !online()) return saved
        return try { refresh(url,force) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { saved ?: throw error }
    }
    private suspend fun refresh(url: String, force: Boolean): File {
        var last: Exception? = null
        val candidates = UrlNormalizer.artworkFetchUrls(url)
        // Prefer the previously working variant (HTTPS upgrade / HTTP fallback).
        val ordered = candidates.sortedByDescending { fileFor(it).isFile }
        for (candidate in ordered) {
            try {
                val file = fileFor(candidate)
                val changed = revalidator.update(candidate,file,force,validate = { image ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(image.path,bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid artwork image")
                })
                if (changed) {
                    versions.merge(candidate, 1L, Long::plus)
                    // Media3 may already have resolved the network URL to this file.
                    versions.merge(file.absolutePath, 1L, Long::plus)
                    changes.update { it + 1 }
                }
                return file
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { last = error }
        }
        throw last ?: IOException("Artwork unavailable")
    }
    private fun fileFor(url: String): File {
        val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8)).toByteString().hex()
        return File(directory,key)
    }
}
