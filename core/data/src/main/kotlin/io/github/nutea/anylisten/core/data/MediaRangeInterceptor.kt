package io.github.nutea.anylisten.core.data

import okhttp3.Interceptor
import okhttp3.Response
import java.net.ProtocolException

/** Validate the offset before Media3 decodes or caches a seek response. */
internal object MediaRangeInterceptor : Interceptor {
    private val requestRange = Regex("""bytes=(\d+)-\d*""", RegexOption.IGNORE_CASE)
    private val contentRange = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (request.method != "GET" || response.code != 206) return response
        val offset = requestRange.matchEntire(request.header("Range").orEmpty())
            ?.groupValues?.get(1)?.toLongOrNull() ?: return response
        if (offset == 0L) return response

        val range = contentRange.matchEntire(response.header("Content-Range").orEmpty())?.groupValues
        val start = range?.get(1)?.toLongOrNull()
        val end = range?.get(2)?.toLongOrNull()
        val total = range?.get(3)?.toLongOrNull()
        val length = response.body?.contentLength() ?: -1L
        if (start == offset && end != null && end >= offset && (total == null || end < total) &&
            (length < 0 || length == end - offset + 1)) return response

        // Some /api/p_static/ responses say 206 but contain the entire file from byte zero.
        // Media3 skips the prefix itself only for 200. Reuse this body for that fallback.
        if (start == 0L && total != null && total >= offset && end == total - 1 && length == total) {
            return response.newBuilder().code(200).message("OK").removeHeader("Content-Range").build()
        }

        response.close()
        throw ProtocolException("Invalid Content-Range for media seek at byte $offset")
    }
}
