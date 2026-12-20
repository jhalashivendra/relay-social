package com.teamrelay.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

@Composable
private fun AlertButton(icon: ImageVector, label: String, dot: Boolean, click: () -> Unit) {
    IconButton(onClick = click) {
        Box {
            Icon(icon, label, modifier = Modifier.size(27.dp))
            if (dot) Spacer(Modifier.align(Alignment.TopEnd).size(11.dp).background(Color(0xFFF35F4A), CircleShape)
                .border(1.5.dp, paper, CircleShape))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Home(vm: RelayModel, s: SocialState) {
    var following by rememberSaveable { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    val posts = remember(s, following) { s.posts.filter { it.kind != "story" &&
        (!following || it.author in s.self.following || it.author == s.me) } }
    val feed = rememberLazyListState()
    val playing by remember {
        derivedStateOf {
            val info = feed.layoutInfo
            val center = info.viewportEndOffset / 2
            info.visibleItemsInfo.filter { it.key != "stories" }.minByOrNull { abs(it.offset + it.size / 2 - center) }?.key
        }
    }
    var lastJump by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(vm.homeJump, following) {
        if (lastJump != vm.homeJump) {
            lastJump = vm.homeJump
            following = false
            feed.scrollToItem(0)
        }
    }
    val unread = remember(s, vm.activityRead) { updates(s).any { it.id !in vm.activityRead } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(start = 17.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box {
                Row(Modifier.clickable { choose = true }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Brand()
                    Icon(Icons.Rounded.KeyboardArrowDown, "Choose feed", Modifier.size(21.dp))
                }
                DropdownMenu(expanded = choose, onDismissRequest = { choose = false }) {
                    listOf("All colleagues", "Following").forEachIndexed { index, label ->
                        DropdownMenuItem(text = { Text(label) }, trailingIcon = {
                            if (following == (index == 1)) Icon(Icons.Rounded.Check, "Selected")
                        }, onClick = { following = index == 1; choose = false; feed.requestScrollToItem(0) })
                    }
                }
            }
            if (isDemo || following) Text(if (following) "Following" else "Demo", color = muted, fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 3.dp).clip(CircleShape)
                    .background(tone).clickable { if (following) following = false else vm.go(Page.Settings) }
                    .padding(horizontal = 9.dp, vertical = 3.dp), maxLines = 1)
            Spacer(Modifier.weight(1f))
            AlertButton(Icons.Outlined.Notifications, "Activity", unread) { vm.go(Page.Activity) }
            AlertButton(Icons.Outlined.ChatBubbleOutline, "Messages", s.messages.any { it.to == s.me && !it.read }) {
                vm.go(Page.Messages)
            }
        }
        PullToRefreshBox(vm.refreshing, onRefresh = { vm.refresh(true) }, modifier = Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = feed, contentPadding = PaddingValues(bottom = 20.dp)) {
                item("stories") { StoryRow(vm, s, following) }
                items(posts, key = Post::id) { p -> PostCard(vm, s, p, p.id == playing && vm.overlay == null) }
                if (posts.isEmpty()) item {
                    Empty(Icons.Outlined.AddPhotoAlternate, "Start the conversation", "Share a moment from your day.", "Create post") {
                        vm.go(Page.Create, "post")
                    }
                }
            }
        }
    }
}

private val StoryBrush = Brush.linearGradient(listOf(Color(0xFFB5E838), Color(0xFF59BB35), Color(0xFF00A883)))

@Composable
private fun StoryRow(vm: RelayModel, s: SocialState, following: Boolean) {
    val groups = s.stories().groupBy { it.author }
    val people = listOf(s.me) + groups.keys.filter { it != s.me && (!following || it in s.self.following) }
    LazyRow(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(people, key = { it }) { id ->
            val mine = id == s.me
            val user = s.user(id)
            val posts = groups[id].orEmpty()
            val unseen = posts.find { it.id !in vm.seen }
            val first = unseen ?: posts.firstOrNull()
            Column(Modifier.width(72.dp).clickable {
                if (first == null) vm.go(Page.Create, "story") else vm.open(first)
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(69.dp), contentAlignment = Alignment.Center) {
                    if (first != null) {
                        val ring = if (unseen != null) Modifier.border(2.5.dp, StoryBrush, CircleShape)
                            else Modifier.border(2.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        Spacer(ring.fillMaxSize())
                    }
                    Avatar(user, if (first == null) 63.dp else 59.dp)
                    if (mine) Icon(Icons.Rounded.Add, "Add story", tint = Pine, modifier = Modifier.align(Alignment.BottomEnd)
                        .size(25.dp).background(Lime, CircleShape).border(2.dp, paper, CircleShape).clip(CircleShape)
                        .clickable { vm.go(Page.Create, "story") }.padding(3.dp))
                }
                Text(if (mine) "Your story" else user.firstName, Modifier.padding(top = 5.dp), fontSize = 12.sp,
                    lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (mine) muted else ink)
            }
        }
    }
    HorizontalDivider(thickness = Dp.Hairline)
}

@Composable
private fun Caption(vm: RelayModel, p: Post, expanded: Boolean) {
    var full by rememberSaveable(p.id) { mutableStateOf(expanded) }
    var clipped by remember(p.text) { mutableStateOf(false) }
    val accent = green
    val styled = remember(p.text, accent) {
        buildAnnotatedString {
            append(p.text)
            Regex("#[\\p{L}\\p{N}_]+").findAll(p.text).forEach { tag ->
                addLink(LinkAnnotation.Clickable(tag.value,
                    styles = TextLinkStyles(style = SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)),
                    linkInteractionListener = { vm.go(Page.Search, tag.value) }), tag.range.first, tag.range.last + 1)
            }
        }
    }
    Text(styled, Modifier.fillMaxWidth().padding(horizontal = 17.dp),
        fontSize = if (p.media.isEmpty()) 18.sp else 15.sp,
        lineHeight = if (p.media.isEmpty()) 25.sp else 21.sp,
        maxLines = if (full) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!full) clipped = it.hasVisualOverflow })
    if (clipped && !full) Text("Read more", color = muted, fontWeight = FontWeight.Medium, fontSize = 14.sp,
        modifier = Modifier.clickable { full = true }.padding(horizontal = 17.dp, vertical = 4.dp))
}

@Composable
fun PostCard(vm: RelayModel, s: SocialState, p: Post, active: Boolean, expanded: Boolean = false) {
    val u = s.user(p.author)
    val liked = s.me in p.likes
    val saved = p.id in s.saved
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).clickable { vm.profile(u.id) }, verticalAlignment = Alignment.CenterVertically) {
                Avatar(u, 41.dp)
                Column(Modifier.padding(start = 11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(u.name, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                        Text("  ·  ${age(p.created, vm.now)}", color = muted, fontSize = 13.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (u.local(vm.now).hour in 6..17) Icons.Outlined.WbSunny else Icons.Outlined.DarkMode,
                            null, Modifier.size(13.dp), tint = muted)
                        Text("  ${u.location}  ·  ${u.clock(vm.now)}", color = muted,
                            fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            IconButton(onClick = { vm.show(Panel.More, p.id) }) { Icon(Icons.Rounded.MoreHoriz, "Post options") }
        }
        if (p.media.isEmpty()) Caption(vm, p, expanded)
        else FeedMedia(p, active, { if (!liked) vm.like(p) }, { index ->
            if (p.kind == "clip") vm.open(p) else vm.go(Page.View, p.id, index.toString())
        }, Modifier.padding(horizontal = 13.dp).clip(RoundedCornerShape(19.dp)))
        Row(Modifier.fillMaxWidth().height(51.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.like(p) }) {
                Icon(if (liked) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                    if (liked) "Unlike" else "Like", Modifier.size(27.dp), tint = if (liked) Color(0xFFE34C61) else ink)
            }
            if (p.likes.isNotEmpty()) Text("${p.likes.size}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { vm.show(Panel.Liked, p.id) }.padding(top = 10.dp, bottom = 10.dp, end = 3.dp))
            IconButton(onClick = { vm.show(Panel.Comments, p.id) }) {
                Icon(Icons.Outlined.ModeComment, "Comments", Modifier.size(24.dp))
            }
            if (p.comments.isNotEmpty()) Text("${p.comments.size}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { vm.show(Panel.Comments, p.id) }.padding(end = 3.dp))
            IconButton(onClick = { vm.show(Panel.Share, p.id) }) { Icon(Icons.Outlined.IosShare, "Share in Relay", Modifier.size(25.dp)) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.save(p) }) {
                Icon(if (saved) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder, if (saved) "Unsave" else "Save",
                    Modifier.size(27.dp), tint = if (saved) green else ink)
            }
        }
        if (p.media.isNotEmpty() && p.text.isNotBlank()) Caption(vm, p, expanded)
        if (p.comments.isNotEmpty() || expanded) Text(
            if (p.comments.isEmpty()) "Add a comment" else "View ${p.comments.size} comment" + if (p.comments.size == 1) "" else "s",
            color = muted, fontSize = 14.sp, modifier = Modifier.clickable { vm.show(Panel.Comments, p.id) }
                .padding(start = 17.dp, top = 7.dp, bottom = 3.dp))
        Spacer(Modifier.height(13.dp))
        HorizontalDivider(thickness = Dp.Hairline)
    }
}
