package com.teamrelay.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun StoryProgress(count: Int, index: Int, playback: Playback) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        repeat(count) { page ->
            Canvas(Modifier.weight(1f).height(3.dp)) {
                val radius = CornerRadius(size.height / 2)
                val amount = when {
                    page < index -> 1f
                    page > index -> 0f
                    else -> playback.fraction
                }
                drawRoundRect(Color.White.copy(alpha = .32f), cornerRadius = radius)
                drawRoundRect(Color.White, size = Size(size.width * amount, size.height), cornerRadius = radius)
            }
        }
    }
}

@Composable
private fun StoryReply(
    name: String,
    text: String,
    onChange: (String) -> Unit,
    editing: (Boolean) -> Unit,
    submit: () -> Unit,
) {
    BasicTextField(
        value = text,
        onValueChange = { if (it.length <= 2000) onChange(it) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).onFocusChanged { editing(it.isFocused) }
            .background(Color.White.copy(alpha = .15f), RoundedCornerShape(24.dp))
            .padding(horizontal = 17.dp, vertical = 12.dp),
        textStyle = TextStyle(color = Color.White, fontSize = 16.sp, lineHeight = 22.sp),
        cursorBrush = SolidColor(PlayerLime),
        maxLines = 3,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { submit() }),
        decorationBox = { field ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) {
                    Text(
                        "Reply to ${name.substringBefore(' ')}",
                        color = Color.White.copy(alpha = .85f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                field()
            }
        },
    )
}

@Composable
fun StoryViewer(
    stories: List<Post>,
    start: Int,
    state: SocialState,
    onBack: () -> Unit,
    onProfile: (String) -> Unit,
    onSeen: (String) -> Unit,
    onReply: (Post, String) -> Unit,
    onLike: (Post) -> Unit,
    onMore: (Post) -> Unit,
    active: Boolean = true,
) {
    // Marking a story as seen can reorder the feed. Freeze the sequence, but always read fresh content.
    val queue = rememberSaveable { ArrayList(stories.map { it.id }) }
    var currentId by rememberSaveable { mutableStateOf(queue.getOrNull(start)) }
    val lookup = stories.associateBy { it.id }
    val order = queue.mapNotNull { lookup[it] }
    val current = order.indexOfFirst { it.id == currentId }
    val post = order.getOrNull(current)
    if (post == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var muted by rememberSaveable { mutableStateOf(true) }
    val focus = LocalFocusManager.current
    val resumed = isPlayerResumed()
    key(post.id) {
        val author = state.user(post.author)
        val item = post.media.firstOrNull()
        val own = post.author == state.me
        val liked = state.me in post.likes
        val group = order.filter { it.author == post.author }
        val playback = remember { Playback() }
        var reply by rememberSaveable { mutableStateOf("") }
        var editing by remember { mutableStateOf(false) }
        var loaded by remember { mutableStateOf(item == null) }
        var held by remember { mutableStateOf(false) }
        var paused by rememberSaveable { mutableStateOf(false) }
        var expanded by remember { mutableStateOf(false) }
        val playing = active && resumed && !paused && !held && !expanded && !editing && reply.isEmpty()
        val advance by rememberUpdatedState<() -> Unit> {
            if (current == order.lastIndex) onBack() else currentId = order[current + 1].id
        }
        val previous by rememberUpdatedState<() -> Unit> {
            if (current == 0) playback.seek(0f) else currentId = order[current - 1].id
        }
        val submit = {
            if (reply.isNotBlank()) {
                onReply(post, reply.trim())
                reply = ""
                focus.clearFocus()
            }
        }
        BackHandler(enabled = editing) { focus.clearFocus() }
        LaunchedEffect(post.id, loaded, active, resumed) {
            if (loaded && active && resumed) onSeen(post.id)
        }
        LaunchedEffect(playing, loaded) {
            if (playing && loaded && item?.video != true) {
                playback.duration = if (item == null) 9_000 else 6_000
                var last = withFrameMillis { it }
                while (playback.position < playback.duration) {
                    val now = withFrameMillis { it }
                    playback.position += now - last
                    last = now
                }
                advance()
            }
        }
        Column(Modifier.fillMaxSize().background(Color.Black).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    Modifier.fillMaxSize()
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction("Previous story") { previous(); true },
                                CustomAccessibilityAction("Next story") { advance(); true },
                            )
                        }
                        .pointerInput(editing, expanded) {
                            detectTapGestures(
                                onPress = {
                                    held = true
                                    try { tryAwaitRelease() } finally { held = false }
                                },
                                onLongPress = {},
                                onTap = {
                                    when {
                                        editing -> focus.clearFocus()
                                        expanded -> expanded = false
                                        it.x < size.width * .3f -> previous()
                                        else -> advance()
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        item == null -> {
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF55793F), Color(0xFF182E29), Color(0xFF152026)),
                                    ),
                                ).padding(horizontal = 27.dp, vertical = 90.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    post.text, color = Color.White, fontSize = 27.sp, lineHeight = 34.sp,
                                    fontWeight = FontWeight.SemiBold, modifier = Modifier.verticalScroll(rememberScrollState()),
                                )
                            }
                        }
                        item.video -> Video(
                            item, playback, playing, muted, crop = false,
                            modifier = Modifier.fillMaxSize(), loop = false, onFrame = { loaded = true }, onEnd = advance,
                        )
                        else -> Photo(item, post.text, Modifier.fillMaxSize(), crop = false, backdrop = true) {
                            loaded = true
                        }
                    }
                }
                Box(Modifier.fillMaxSize().background(PlayerScrim))
                if (item != null && post.text.isNotBlank()) {
                    Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 14.dp)) {
                        PlayerCaption(post.text, expanded) { expanded = !expanded }
                    }
                }
                Column {
                    StoryProgress(group.size, group.indexOfFirst { it.id == post.id }, playback)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            Modifier.weight(1f).clickable { onProfile(post.author) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(author, 38.dp)
                            Spacer(Modifier.width(9.dp))
                            Column {
                                Text(
                                    author.name, color = Color.White, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOf(author.city, age(post.created, System.currentTimeMillis()))
                                        .filter { it.isNotBlank() }.joinToString(" · "),
                                    color = Color.White, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (item?.video == true) MuteButton(muted) { muted = !muted }
                        PlayerButton(
                            if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            if (paused) "Resume story" else "Pause story", background = Color.Transparent,
                        ) { paused = !paused }
                        PlayerButton(Icons.Rounded.MoreHoriz, "More", background = Color.Transparent) { onMore(post) }
                        PlayerButton(Icons.Rounded.Close, "Close", background = Color.Transparent) { onBack() }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (own) {
                    Icon(Icons.Rounded.Favorite, null, tint = PlayerLime, modifier = Modifier.size(18.dp))
                    Text(
                        if (post.likes.size == 1) "1 like" else "${post.likes.size} likes",
                        color = Color.White, modifier = Modifier.weight(1f),
                    )
                    Text("Visible for 24 hours", color = Color.LightGray, fontSize = 13.sp)
                } else {
                    Box(Modifier.weight(1f)) {
                        StoryReply(author.name, reply, { reply = it }, { editing = it }, submit)
                    }
                    if (reply.isNotBlank()) {
                        PlayerButton(
                            Icons.AutoMirrored.Rounded.Send, "Send reply", tint = Color.Black, background = PlayerLime,
                            action = submit,
                        )
                    } else {
                        PlayerButton(
                            if (liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            if (liked) "Unlike story" else "Like story",
                            tint = if (liked) PlayerLime else Color.White, background = Color.Transparent,
                        ) { onLike(post) }
                    }
                }
            }
        }
    }
}
