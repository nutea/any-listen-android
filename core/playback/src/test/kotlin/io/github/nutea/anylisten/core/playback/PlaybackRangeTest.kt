package io.github.nutea.anylisten.core.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import io.github.nutea.anylisten.core.data.HttpClients
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PlaybackRangeTest {
    @Test fun fullFileMislabeledAsPartialSeeksToRequestedBytes() {
        assertSeek("bytes 0-9/10", "0123456789", "456789")
        assertSeek("bytes 0-9/10", "0123456789", "456", length = 3)
    }

    @Test fun validPartialAndIgnoredRangeDoNotSkipTwice() {
        assertSeek("bytes 4-9/10", "456789", "456789")
        assertSeek("bytes 4-6/10", "456", "456", length = 3)
        assertSeek(null, "0123456789", "456789")
    }

    @Test fun wrongPartialBodyCannotBeCachedAtRequestedOffset() {
        assertThrows(IOException::class.java) { assertSeek("bytes 2-9/10", "23456789", "456789") }
        assertThrows(IOException::class.java) { assertSeek("bytes 0-9/10", "012345", "456789") }
    }

    private fun assertSeek(contentRange: String?, body: String, expected: String, length: Long = C.LENGTH_UNSET.toLong()) {
        val client = HttpClients.create().media.newBuilder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals(if (length < 0) "bytes=4-" else "bytes=4-6", request.header("Range"))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (contentRange == null) 200 else 206).message("OK")
                .apply { if (contentRange != null) header("Content-Range", contentRange) }
                .body(body.toByteArray().toResponseBody()).build()
        }.build()
        val source = OkHttpDataSource.Factory(client).createDataSource()
        val spec = DataSpec.Builder().setUri(Uri.parse("https://server.invalid/api/p_static/test.mp3"))
            .setPosition(4).setLength(length).build()
        try {
            assertEquals(expected.length.toLong(), source.open(spec))
            val bytes = ByteArray(expected.length)
            assertEquals(bytes.size, source.read(bytes, 0, bytes.size))
            assertArrayEquals(expected.toByteArray(), bytes)
            assertEquals(C.RESULT_END_OF_INPUT, source.read(bytes, 0, 1))
        } finally { source.close() }
    }
}
