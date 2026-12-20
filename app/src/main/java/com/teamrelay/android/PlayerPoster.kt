package com.teamrelay.android

import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.scale
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.Fetcher
import coil.request.ImageRequest
import coil.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A decoder may seek to metadata near the end of a file. Bound traffic per thumbnail to 2 MiB. */
private class PosterRanges(private val client: OkHttpClient, private val url: String) : MediaDataSource() {
    companion object {
        private const val CHUNK = 256 * 1024
        private const val LIMIT = 100L * 1024 * 1024
        private val range = Regex("""bytes (\d+)-(\d+)/(\d+)""")
    }

    private val pages = mutableMapOf<Long, ByteArray>()
    private val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(9)
    private var length = -1L
    @Volatile private var pending: Call? = null
    @Volatile private var aborted = false

    private fun chunk(start: Long): ByteArray {
        if (aborted) throw IOException("Thumbnail cancelled")
        pages[start]?.let { return it }
        if (pages.size >= 8 || System.nanoTime() >= deadline) throw IOException("Thumbnail budget exhausted")
        val request = Request.Builder().url(url)
            .header("Range", "bytes=$start-${start + CHUNK - 1}")
            .header("Accept-Encoding", "identity").build()
        val call = client.newCall(request)
        call.timeout().deadlineNanoTime(deadline)
        pending = call
        try {
            if (aborted) throw IOException("Thumbnail cancelled")
            return call.execute().use { response ->
                val match = range.matchEntire(response.header("Content-Range").orEmpty())
                val body = response.body
                if (response.code != 206 || match == null || body == null) throw IOException("Range unavailable")
                val (from, through, total) = match.destructured
                val whole = total.toLongOrNull() ?: throw IOException("Invalid size")
                val count = minOf(CHUNK.toLong(), whole - start)
                if (whole !in 1L..LIMIT || (length >= 0 && length != whole) || count <= 0 ||
                    from.toLongOrNull() != start || through.toLongOrNull() != start + count - 1 ||
                    body.contentLength() != count
                ) throw IOException("Invalid thumbnail range")
                length = whole
                body.source().readByteArray(count).also { pages[start] = it }
            }
        } catch (failure: IOException) {
            abort()
            throw failure
        } finally {
            pending = null
        }
    }

    @Synchronized
    override fun getSize(): Long {
        if (length < 0) chunk(0)
        return length
    }

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (position < 0 || position >= getSize()) return -1
        var copied = 0
        while (copied < size && position + copied < length) {
            val at = position + copied
            val start = at - at % CHUNK
            val block = chunk(start)
            val index = (at - start).toInt()
            val count = minOf(size - copied, block.size - index)
            block.copyInto(buffer, offset + copied, index, index + count)
            copied += count
        }
        return copied
    }

    fun abort() {
        aborted = true
        pending?.cancel()
    }

    override fun close() {
        abort()
        synchronized(this) { pages.clear() }
    }
}

internal data class RemotePoster(val url: String)

private fun thumbnail(source: PosterRanges): Bitmap {
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(source)
        val sync = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        if (Build.VERSION.SDK_INT >= 27) {
            return retriever.getScaledFrameAtTime(0, sync, 512, 512) ?: throw IOException("No key frame")
        }
        // API 26 lacks scaled extraction. Only decode a full frame if its dimensions are modest.
        val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
        val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
        if (width == null || height == null || width.toLong() * height !in 1L..4_194_304L) {
            throw IOException("Unsupported frame size")
        }
        val frame = retriever.getFrameAtTime(0, sync) ?: throw IOException("No key frame")
        val factor = minOf(1f, 512f / maxOf(frame.width, frame.height))
        return frame.scale(
            maxOf(1, (frame.width * factor).toInt()), maxOf(1, (frame.height * factor).toInt()), filter = true,
        ).also { if (it !== frame) frame.recycle() }
    } finally {
        retriever.release()
    }
}

/** Registered on the session's Coil loader. No frame or video bytes are cached on disk. */
internal class PosterFactory(private val client: OkHttpClient) : Fetcher.Factory<RemotePoster> {
    private val slots = Semaphore(2)

    override fun create(data: RemotePoster, options: Options, imageLoader: ImageLoader) = object : Fetcher {
        override suspend fun fetch(): DrawableResult = slots.withPermit {
            val bitmap = withContext(Dispatchers.IO) {
                suspendCancellableCoroutine<Bitmap> { continuation ->
                    val source = PosterRanges(client, data.url)
                    continuation.invokeOnCancellation { source.abort() }
                    continuation.resumeWith(runCatching { source.use { thumbnail(it) } })
                }
            }
            DrawableResult(bitmap.toDrawable(options.context.resources), false, DataSource.NETWORK)
        }
    }
}

@Composable
fun Poster(item: Media, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val model = remember(context, item.url) {
        if (item.url.startsWith("https://")) {
            ImageRequest.Builder(context).data(RemotePoster(item.url)).memoryCacheKey("poster:${item.url}").build()
        } else item.url
    }
    Box(
        modifier.background(Brush.linearGradient(listOf(Pine, Color(0xFF355E51)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.PlayCircle, null, tint = PlayerLime, modifier = Modifier.size(32.dp))
        AsyncImage(
            model = model, imageLoader = LocalRelayImages.current, contentDescription = "Video",
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
        )
    }
}
