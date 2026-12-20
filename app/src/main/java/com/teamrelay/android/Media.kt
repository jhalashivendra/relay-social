package com.teamrelay.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

internal val PlayerChip = Color.Black.copy(alpha = .52f)

@Composable
internal fun PlayerButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    background: Color = PlayerChip,
    action: () -> Unit,
) {
    IconButton(onClick = action, modifier = modifier.size(48.dp)) {
        Box(Modifier.size(35.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = tint, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
internal fun MuteButton(muted: Boolean, modifier: Modifier = Modifier, action: () -> Unit) {
    PlayerButton(
        if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
        if (muted) "Unmute" else "Mute", modifier, action = action,
    )
}

@Composable
internal fun HeartBurst(trigger: Int, modifier: Modifier = Modifier) {
    val pulse = remember { Animatable(0f) }
    val feedback = LocalHapticFeedback.current
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            feedback.performHapticFeedback(HapticFeedbackType.LongPress)
            pulse.snapTo(.4f)
            pulse.animateTo(1.13f, tween(150))
            pulse.animateTo(1f, tween(120))
            delay(220)
            pulse.animateTo(0f, tween(200))
        }
    }
    Icon(
        Icons.Rounded.Favorite, null, tint = PlayerLime,
        modifier = modifier.size(100.dp).graphicsLayer {
            scaleX = pulse.value
            scaleY = pulse.value
            alpha = pulse.value.coerceAtMost(1f)
            rotationZ = -9f
        },
    )
}

@Composable
private fun Counter(current: Int, total: Int, modifier: Modifier) {
    Text(
        "${current + 1} / $total",
        color = Color.White,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.background(PlayerChip, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun PageDots(current: Int, total: Int, modifier: Modifier) {
    Row(
        modifier.background(Color.Black.copy(alpha = .34f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(total) { page ->
            val selected = current == page
            val width by animateDpAsState(if (selected) 14.dp else 5.dp, label = "Page indicator")
            val color = if (selected) PlayerLime else Color.White.copy(alpha = .78f)
            Spacer(Modifier.size(width, 5.dp).background(color, CircleShape))
        }
    }
}

@Composable
internal fun VideoCover(item: Media, modifier: Modifier) {
    Box(modifier.background(Color(0xFF171B17)), contentAlignment = Alignment.Center) {
        Poster(item, Modifier.fillMaxSize())
        Icon(
            Icons.Rounded.PlayArrow, "Video", tint = Color.White,
            modifier = Modifier.size(58.dp).background(PlayerChip, CircleShape).padding(12.dp),
        )
    }
}

@Composable
fun FeedMedia(
    post: Post,
    active: Boolean,
    onLike: () -> Unit,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (post.media.isEmpty()) return
    key(post.id) {
        val pager = rememberPagerState { post.media.size }
        val current = pager.currentPage
        val latestLike by rememberUpdatedState(onLike)
        val latestOpen by rememberUpdatedState(onOpen)
        var muted by rememberSaveable { mutableStateOf(true) }
        var burst by remember { mutableIntStateOf(0) }
        Box(
            modifier.fillMaxWidth().aspectRatio(1.2f).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { index ->
                val item = post.media.getOrNull(index) ?: return@HorizontalPager
                val label = if (item.video) "Open video" else "Open photo"
                Box(
                    Modifier.fillMaxSize().semantics { onClick(label) { latestOpen(index); true } }
                        .pointerInput(index) {
                            detectTapGestures(
                                onTap = { latestOpen(index) },
                                onDoubleTap = { burst++; latestLike() },
                            )
                        },
                ) {
                    if (!item.video) {
                        Photo(item, post.text, Modifier.fillMaxSize())
                    } else {
                        val playback = remember(item.url) { Playback() }
                        if (active && pager.settledPage == index) {
                            Video(item, playback, true, muted, crop = true, modifier = Modifier.fillMaxSize())
                        } else {
                            VideoCover(item, Modifier.fillMaxSize())
                        }
                    }
                }
            }
            if (post.media.size > 1) {
                Counter(current, post.media.size, Modifier.align(Alignment.TopEnd).padding(12.dp))
                PageDots(current, post.media.size, Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp))
            }
            if (post.media.getOrNull(current)?.video == true && active) {
                MuteButton(muted, Modifier.align(Alignment.BottomEnd).padding(6.dp)) { muted = !muted }
            }
            HeartBurst(burst, Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun ZoomPhoto(item: Media, caption: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var aspect by remember { mutableFloatStateOf(1f) }
    fun constrain(pan: Offset): Offset {
        val width = minOf(size.width.toFloat(), size.height * aspect)
        val height = minOf(size.height.toFloat(), size.width / aspect)
        val dx = ((width * scale - size.width) / 2).coerceAtLeast(0f)
        val dy = ((height * scale - size.height) / 2).coerceAtLeast(0f)
        return Offset(pan.x.coerceIn(-dx, dx), pan.y.coerceIn(-dy, dy))
    }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = constrain(offset + pan)
    }
    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }
            .transformable(transform, canPan = { scale > 1f })
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { point ->
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2f
                        offset = constrain(Offset(size.width / 2f, size.height / 2f) - point)
                    }
                })
            },
    ) {
        Photo(
            item, caption,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
            crop = false, onAspect = { aspect = it },
        )
    }
}

private fun durationLabel(ms: Long): String =
    String.format(Locale.ROOT, "%d:%02d", ms / 60_000, ms / 1000 % 60)

@Composable
private fun VideoControls(playing: Boolean, state: Playback, modifier: Modifier, toggle: () -> Unit) {
    var drag by remember { mutableStateOf<Float?>(null) }
    Row(
        modifier.fillMaxWidth().background(PlayerChip).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerButton(
            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (playing) "Pause" else "Play",
            background = Color.Transparent, action = toggle,
        )
        val time = drag?.let { (state.duration * it).toLong() } ?: state.position
        Text(durationLabel(time), color = Color.White, style = MaterialTheme.typography.labelMedium)
        Slider(
            value = drag ?: state.fraction,
            onValueChange = { drag = it },
            onValueChangeFinished = { drag?.let(state::seek); drag = null },
            colors = SliderDefaults.colors(thumbColor = PlayerLime, activeTrackColor = PlayerLime),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Text(durationLabel(state.duration), color = Color.White, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
fun MediaViewer(post: Post, index: Int, onBack: () -> Unit) {
    if (post.media.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val pager = rememberPagerState(index.coerceIn(post.media.indices)) { post.media.size }
    var muted by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val item = post.media.getOrNull(page) ?: return@HorizontalPager
            if (!item.video) {
                ZoomPhoto(item, post.text)
            } else if (pager.settledPage == page) {
                val playback = remember(item.url) { Playback() }
                var playing by rememberSaveable(item.url) { mutableStateOf(true) }
                Box(Modifier.fillMaxSize()) {
                    Video(item, playback, playing, muted, crop = false, modifier = Modifier.fillMaxSize())
                    VideoControls(playing, playback, Modifier.align(Alignment.BottomCenter)) { playing = !playing }
                }
            } else {
                VideoCover(item, Modifier.fillMaxSize())
            }
        }
        PlayerButton(Icons.Rounded.Close, "Close", Modifier.padding(8.dp)) { onBack() }
        if (post.media.size > 1) {
            Counter(pager.currentPage, post.media.size, Modifier.align(Alignment.TopCenter).padding(top = 18.dp))
        }
        if (post.media.getOrNull(pager.currentPage)?.video == true) {
            MuteButton(muted, Modifier.align(Alignment.TopEnd).padding(8.dp)) { muted = !muted }
        }
    }
}
