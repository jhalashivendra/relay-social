package com.teamrelay.android

import android.content.Context
import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.memory.MemoryCache
import kotlinx.coroutines.delay

val LocalRelayImages = staticCompositionLocalOf<ImageLoader> { error("Missing Relay image loader") }

/** Share one memory cache during a session. Private media never enters Coil's disk cache. */
@Composable
fun rememberRelayImageLoader(): ImageLoader {
    val context = LocalContext.current.applicationContext
    val client = LocalHttp.current
    val loader = remember(context, client) {
        ImageLoader.Builder(context)
            .okHttpClient(client)
            .components {
                add(PosterFactory(client))
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache { MemoryCache.Builder(context).maxSizePercent(.16).weakReferencesEnabled(false).build() }
            .diskCache(null)
            .crossfade(150)
            .build()
    }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    return loader
}

internal val PlayerLime = Color(0xFFADFA50)

@Composable
internal fun isPlayerResumed(): Boolean {
    val stage by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return stage == Lifecycle.State.RESUMED
}

@Composable
private fun Retry(action: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Color.Black.copy(alpha = .78f))
            .clickable(onClick = action).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Refresh, null, tint = Color.White, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text("Couldn’t load · Retry", color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun Photo(
    item: Media,
    description: String,
    modifier: Modifier = Modifier,
    crop: Boolean = true,
    backdrop: Boolean = false,
    onAspect: (Float) -> Unit = {},
    onLoaded: () -> Unit = {},
) {
    var retry by remember(item.url) { mutableIntStateOf(0) }
    key(item.url, retry) {
        var error by remember { mutableStateOf(false) }
        var background by remember { mutableStateOf<Painter?>(null) }
        Box(modifier, contentAlignment = Alignment.Center) {
            background?.let { painter ->
                Image(
                    painter, null, modifier = Modifier.fillMaxSize().blur(36.dp),
                    contentScale = ContentScale.Crop, alpha = .36f,
                )
            }
            AsyncImage(
                model = item.url,
                imageLoader = LocalRelayImages.current,
                contentDescription = description.ifBlank { "Photo" },
                contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
                onError = { error = true },
                onSuccess = {
                    if (backdrop) background = it.painter
                    val drawable = it.result.drawable
                    if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                        onAspect(drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight)
                    }
                    onLoaded()
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (error) Retry { retry++ }
        }
    }
}

/** Progress is read only by the progress indicators. Dragging a scrubber never rebuilds the player. */
@Stable
internal class Playback {
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var player: Player? = null
    val fraction get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    fun seek(fraction: Float) {
        position = (duration * fraction.coerceIn(0f, 1f)).toLong()
        player?.seekTo(position)
    }
}

private class MovieTexture(context: Context) : TextureView(context) {
    private var aspect = 1f
    private var crop = true
    init { isOpaque = false }

    fun fit(ratio: Float, fill: Boolean) {
        aspect = ratio
        crop = fill
        if (width == 0 || height == 0 || ratio <= 0) return
        val relative = ratio * height / width
        val (sx, sy) = if ((relative > 1) == crop) relative to 1f else 1f to 1f / relative
        setTransform(Matrix().apply { setScale(sx, sy, width / 2f, height / 2f) })
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fit(aspect, crop)
    }
}

/**
 * Only the selected page owns a decoder. TextureView keeps pager clipping, transforms and
 * Compose scrims in the same rendering layer, including on older devices.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun Video(
    item: Media,
    playback: Playback,
    playing: Boolean,
    muted: Boolean,
    crop: Boolean,
    modifier: Modifier = Modifier,
    loop: Boolean = true,
    onFrame: () -> Unit = {},
    onEnd: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    val client = LocalHttp.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resumed = isPlayerResumed()
    val onEnded by rememberUpdatedState(onEnd)
    val onFirstFrame by rememberUpdatedState(onFrame)
    val player = remember(item.url, client) {
        val remote = OkHttpDataSource.Factory(client)
        val source = DefaultDataSource.Factory(context, remote)
        // The default 50s buffer would prefetch many copies of a short looping clip.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(3000, 6000, 650, 1200)
            .build()
        ExoPlayer.Builder(context)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(source))
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
    var videoRatio by remember(player) { mutableFloatStateOf(1f) }
    var buffered by remember(player) { mutableStateOf(false) }
    var hasFrame by remember(player) { mutableStateOf(false) }
    var failed by remember(player) { mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoRatio = size.width * size.pixelWidthHeightRatio / size.height
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffered = state == Player.STATE_READY || state == Player.STATE_ENDED
                if (state == Player.STATE_ENDED) onEnded()
            }
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
            override fun onRenderedFirstFrame() {
                hasFrame = true
                onFirstFrame()
            }
        }
        playback.player = player
        player.volume = if (muted) 0f else 1f
        player.setAudioAttributes(AudioAttributes.DEFAULT, !muted)
        player.addListener(listener)
        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player.setMediaItem(MediaItem.fromUri(item.url), playback.position)
        player.prepare()
        onDispose {
            playback.position = player.currentPosition.coerceAtLeast(0)
            playback.player = null
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, muted) {
        player.volume = if (muted) 0f else 1f
        player.setAudioAttributes(AudioAttributes.DEFAULT, !muted)
    }
    // Pause synchronously when leaving the activity. Frame-driven effects can be suspended on stop.
    DisposableEffect(lifecycle, player, playing) {
        val observer = LifecycleEventObserver { _, _ ->
            player.playWhenReady = lifecycle.currentState == Lifecycle.State.RESUMED && playing
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(player, resumed, buffered, playing) {
        if (resumed && buffered) {
            do {
                playback.duration = player.duration.coerceAtLeast(0)
                playback.position = player.currentPosition.coerceAtLeast(0)
                delay(100)
            } while (playing)
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        key(player) {
            AndroidView(
                factory = { MovieTexture(it).apply { player.setVideoTextureView(this) } },
                update = { it.fit(videoRatio, crop) },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Decoder readiness can precede the first visible texture, especially on a cold start.
        if (!hasFrame && !item.url.startsWith("https://")) Poster(item, Modifier.fillMaxSize())
        if (failed) Retry {
            failed = false
            hasFrame = false
            player.prepare()
        } else if (!buffered || !hasFrame) {
            CircularProgressIndicator(Modifier.size(27.dp), color = PlayerLime, strokeWidth = 2.dp)
        }
    }
}
