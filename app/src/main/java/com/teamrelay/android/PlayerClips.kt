package com.teamrelay.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal val PlayerScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = .55f),
    .22f to Color.Transparent,
    .5f to Color.Transparent,
    1f to Color.Black.copy(alpha = .83f),
)

private fun compactCount(value: Int) = when {
    value >= 1_000_000 -> String.format(Locale.ROOT, "%.1fM", value / 1_000_000f)
    value >= 1000 -> String.format(Locale.ROOT, "%.1fk", value / 1000f)
    else -> value.toString()
}

@Composable
private fun ClipAction(
    icon: ImageVector,
    label: String,
    count: Int? = null,
    selected: Boolean = false,
    action: () -> Unit,
) {
    Column(
        modifier = Modifier.width(52.dp).heightIn(min = 48.dp).clickable(onClick = action).padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, label, tint = if (selected) PlayerLime else Color.White, modifier = Modifier.size(29.dp))
        if (count != null) {
            Spacer(Modifier.height(3.dp))
            Text(compactCount(count), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun PlayerCaption(text: String, expanded: Boolean, onToggle: () -> Unit) {
    if (text.isBlank()) return
    var truncated by remember(text) { mutableStateOf(false) }
    Text(
        text,
        color = Color.White,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        maxLines = if (expanded) Int.MAX_VALUE else 3,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow },
        modifier = Modifier.heightIn(max = 185.dp)
            .then(if (expanded || truncated) Modifier.clickable(onClick = onToggle) else Modifier)
            .then(if (expanded) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            .padding(vertical = 6.dp),
    )
}

@Composable
fun ClipsScreen(
    clips: List<Post>,
    start: Int,
    state: SocialState,
    active: Boolean,
    onProfile: (String) -> Unit,
    onLike: (Post) -> Unit,
    onComment: (Post) -> Unit,
    onShare: (Post) -> Unit,
    onSave: (Post) -> Unit,
    onMore: (Post) -> Unit,
    onCreate: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    if (clips.isEmpty()) return
    val pager = rememberPagerState(start.coerceIn(clips.indices)) { clips.size }
    LaunchedEffect(clips.size) {
        if (pager.currentPage > clips.lastIndex) pager.scrollToPage(clips.lastIndex)
    }
    var muted by rememberSaveable { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(
            state = pager,
            key = { clips.getOrNull(it)?.id ?: "removed-$it" },
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val post = clips.getOrNull(page) ?: return@VerticalPager
            val user = state.user(post.author)
            val media = post.media.firstOrNull() ?: return@VerticalPager
            val playback = remember(post.id) { Playback() }
            val liked = state.me in post.likes
            val saved = post.id in state.saved
            val like by rememberUpdatedState<() -> Unit> { if (!liked) onLike(post) }
            var playing by remember(post.id) { mutableStateOf(true) }
            var expanded by remember(post.id) { mutableStateOf(false) }
            var burst by remember(post.id) { mutableIntStateOf(0) }
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier.fillMaxSize()
                        .semantics { onClick(if (playing) "Pause" else "Play") { playing = !playing; true } }
                        .pointerInput(post.id) {
                            detectTapGestures(
                                onTap = { if (expanded) expanded = false else playing = !playing },
                                onDoubleTap = { burst++; like() },
                            )
                        },
                ) {
                    if (media.video && page == pager.settledPage) {
                        Video(
                            media, playback, playing && !expanded && active, muted, crop = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (media.video) {
                        VideoCover(media, Modifier.fillMaxSize())
                    } else {
                        Photo(media, post.text, Modifier.fillMaxSize())
                    }
                }
                Box(Modifier.fillMaxSize().background(PlayerScrim))
                if (!playing && !expanded) {
                    Icon(
                        Icons.Rounded.PlayArrow, null, tint = Color.White,
                        modifier = Modifier.align(Alignment.Center).size(68.dp)
                            .background(PlayerChip, androidx.compose.foundation.shape.CircleShape).padding(15.dp),
                    )
                }
                HeartBurst(burst, Modifier.align(Alignment.Center))
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 18.dp, end = 5.dp, bottom = 15.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Row(
                            Modifier.clickable { onProfile(post.author) }.padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(user, 40.dp)
                            Spacer(Modifier.width(11.dp))
                            Column {
                                Text(
                                    user.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (user.city.isNotBlank()) {
                                    Text(user.city, color = Color.White.copy(alpha = .88f), fontSize = 13.sp)
                                }
                            }
                        }
                        PlayerCaption(post.text, expanded) { expanded = !expanded }
                    }
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ClipAction(
                            if (liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            if (liked) "Unlike" else "Like", post.likes.size, liked,
                        ) { onLike(post) }
                        ClipAction(Icons.Outlined.ModeComment, "Comments", post.comments.size) { onComment(post) }
                        ClipAction(Icons.Outlined.Share, "Share") { onShare(post) }
                        ClipAction(
                            if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                            if (saved) "Unsave" else "Save", selected = saved,
                        ) { onSave(post) }
                        ClipAction(Icons.Rounded.MoreHoriz, "More") { onMore(post) }
                    }
                }
                Canvas(Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomCenter)) {
                    drawRect(Color.White.copy(alpha = .24f))
                    drawLine(
                        PlayerLime,
                        Offset(0f, center.y),
                        Offset(size.width * playback.fraction, center.y),
                        strokeWidth = size.height,
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = if (onBack == null) 18.dp else 5.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                PlayerButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", background = Color.Transparent, action = onBack)
            }
            Text(
                "Clips", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                letterSpacing = (-.7).sp, modifier = Modifier.weight(1f),
            )
            MuteButton(muted) { muted = !muted }
            PlayerButton(Icons.Outlined.VideoCall, "Create clip", action = onCreate)
        }
    }
}
