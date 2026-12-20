package com.teamrelay.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class Update(val id: String, val who: String, val body: String, val post: Post? = null, val whenMs: Long? = null)

fun updates(s: SocialState): List<Update> = buildList {
    for (post in s.posts.filter { it.author == s.me }) {
        for (c in post.comments.filter { it.author != s.me }) add(Update("c:${c.id}", c.author, "Commented “${c.text}”", post, c.created))
        for (who in post.likes.filter { it != s.me }) add(Update("l:${post.id}:$who", who, "Liked your ${post.kind}", post))
    }
    for (user in s.colleagues.filter { s.me in it.following }) add(Update("f:${user.id}", user.id, "Follows you"))
}.sortedByDescending { it.whenMs ?: it.post?.created ?: 0 }

@Composable
fun ActivityList(vm: RelayModel, s: SocialState) {
    val events = remember(s) { updates(s) }
    val initial = remember { vm.activityRead }
    LaunchedEffect(events) { vm.markRead(events.map { it.id }.toSet()) }
    Column {
        Header("Activity", vm::back)
        LazyColumn {
            if (events.isEmpty()) item {
                Empty(Icons.Outlined.Notifications, "All caught up", "Likes, comments and new followers will appear here.")
            }
            items(events, key = Update::id) { event ->
                val user = s.user(event.who)
                val p = event.post
                val date = event.whenMs?.let { " · " + age(it, vm.now) }.orEmpty()
                Box(Modifier.background(if (event.id !in initial) tone else paper)) {
                    PersonLine(user, event.body + date, { if (p != null) vm.open(p) else vm.profile(user.id) }) {
                        if (p != null) PreviewTile(p, Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)))
                        else TextButton({ vm.follow(user.id) }) { Text(if (user.id in s.self.following) "Following" else "Follow") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Panels(vm: RelayModel, s: SocialState, overlay: Overlay) {
    val type = overlay.panel
    val id = overlay.id
    val p = s.posts.find { it.id == id }
    val close: () -> Unit = { if (!vm.busy) vm.overlay = null }
    if (type in listOf(Panel.Logout, Panel.Reset, Panel.Block, Panel.Delete)) {
        val (title, body, button) = when (type) {
            Panel.Reset -> Triple("Reset the demo?", "This removes your local posts, media, drafts and messages and restores the sample feed.", "Reset")
            Panel.Block -> Triple("Block ${s.user(id).name}?", "You’ll stop following each other. Posts and conversations will be hidden until you unblock this person.", "Block")
            Panel.Delete -> Triple("Delete this ${p?.kind ?: "post"}?", "The post and its comments will be removed. This can’t be undone.", "Delete")
            else -> if (isDemo) Triple("Exit the demo?", "Your demo posts will stay on this device.", "Exit")
                else Triple("Sign out?", "You’ll need a new email code to sign back in.", "Sign out")
        }
        AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(body) },
            dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = !vm.busy, onClick = {
                    when (type) {
                        Panel.Reset -> vm.resetDemo()
                        Panel.Block -> vm.act(Action("block", id, on = true), lock = true) { vm.select(Page.Home) }
                        Panel.Delete -> vm.act(Action("delete", id), lock = true) {
                            vm.overlay = null
                            if (vm.route.page == Page.Detail || vm.route.page == Page.Stories) vm.back()
                        }
                        else -> vm.logout()
                    }
                }) { Text(button, color = MaterialTheme.colorScheme.error) }
            })
        return
    }
    if (p == null) {
        LaunchedEffect(Unit) { vm.overlay = null }
        return
    }
    val author = s.user(p.author)
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = paper, contentColor = ink) {
        Column(Modifier.fillMaxWidth().imePadding().padding(bottom = 16.dp)) {
            when (type) {
                Panel.Comments -> Comments(vm, s, p)
                Panel.Liked -> {
                    Header("Liked by")
                    LazyColumn {
                        items(p.likes) { who ->
                            val u = s.user(who)
                            PersonLine(u, u.location, { vm.profile(who) })
                        }
                    }
                }
                Panel.More -> {
                    if (s.me == p.author) {
                        Option(Icons.Outlined.Edit, "Edit text") { vm.show(Panel.Edit, id) }
                        Option(Icons.Outlined.Delete, "Delete ${p.kind}", true) { vm.show(Panel.Delete, id) }
                    } else {
                        val follows = p.author in s.self.following
                        Option(if (follows) Icons.Outlined.PersonRemove else Icons.Outlined.PersonAdd,
                            (if (follows) "Unfollow " else "Follow ") + author.firstName) { vm.follow(p.author); close() }
                        Option(Icons.Outlined.ChatBubbleOutline, "Message ${author.firstName}") { vm.go(Page.Chat, p.author) }
                        Option(Icons.Outlined.Flag, "Report ${p.kind}", true) { vm.show(Panel.Report, id) }
                        Option(Icons.Outlined.Block, "Block ${author.firstName}", true) { vm.show(Panel.Block, p.author) }
                    }
                }
                Panel.Report -> {
                    Header("Report ${p.kind}")
                    if (isDemo) Text("Demo reports stay on this device.", Modifier.padding(horizontal = 20.dp), color = muted)
                    listOf("Sensitive company information", "Harassment or bullying", "Inappropriate media", "Spam or impersonation", "Copyright concern").forEach { reason ->
                        Text(reason, Modifier.fillMaxWidth().clickable(enabled = !vm.busy) {
                            vm.act(Action("report", id, text = reason), lock = true) {
                                vm.overlay = null
                                vm.notify(if (isDemo) "Demo report saved locally" else "Reported for review")
                            }
                        }.padding(horizontal = 20.dp, vertical = 14.dp))
                    }
                }
                Panel.Edit -> {
                    var text by rememberSaveable { mutableStateOf(p.text) }
                    Header("Edit text") {
                        TextButton(enabled = !vm.busy && (text.isNotBlank() || p.media.isNotEmpty()), onClick = {
                            vm.act(Action("edit", id, text = text.trim()), lock = true) { vm.overlay = null }
                        }) { Text("Save") }
                    }
                    OutlinedTextField(text, { text = it.take(2200) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        minLines = 3, maxLines = 7)
                }
                Panel.Share -> {
                    var query by rememberSaveable { mutableStateOf("") }
                    Header("Share in Relay")
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        placeholder = { Text("Find a colleague") }, singleLine = true)
                    val matches = s.colleagues.filter { it.name.contains(query.trim(), true) }
                    LazyColumn(Modifier.fillMaxHeight(.65f)) {
                        if (matches.isEmpty()) item { Empty(Icons.Outlined.PersonSearch, "No colleagues found", "Try another name or check back later.") }
                        items(matches, key = User::id) { u ->
                            val send = {
                                vm.act(Action("message", u.id, postId = p.id), lock = true) {
                                    vm.overlay = null
                                    vm.notify("Shared with ${u.firstName}")
                                }
                            }
                            PersonLine(u, "${u.location} · ${u.clock(vm.now)}", send) {
                                FilledTonalButton(onClick = send, enabled = !vm.busy) { Text("Send") }
                            }
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun Comments(vm: RelayModel, s: SocialState, p: Post) {
    var text by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    var submitted by remember { mutableIntStateOf(0) }
    LaunchedEffect(submitted) { if (submitted > 0 && p.comments.isNotEmpty()) list.animateScrollToItem(p.comments.lastIndex) }
    Column(Modifier.fillMaxHeight(.76f)) {
        Header("Comments")
        LazyColumn(Modifier.weight(1f), state = list) {
            if (p.comments.isEmpty()) item {
                Empty(Icons.Outlined.ModeComment, "Start the conversation", "Be the first to leave a comment.")
            }
            items(p.comments, key = Comment::id) { c ->
                val u = s.user(c.author)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Avatar(u, 36.dp, Modifier.clickable { vm.profile(c.author) })
                    Column(Modifier.weight(1f)) {
                        Text(u.name + "  ·  " + age(c.created, vm.now), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(c.text, fontSize = 15.sp, lineHeight = 21.sp)
                    }
                    if (s.me == p.author || s.me == c.author) {
                        var confirm by remember { mutableStateOf(false) }
                        IconButton({ confirm = true }) {
                            Icon(Icons.Outlined.Delete, "Delete comment", tint = muted, modifier = Modifier.size(18.dp))
                        }
                        if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete comment?") },
                            confirmButton = { TextButton({ confirm = false; vm.act(Action("deleteComment", p.id, commentId = c.id)) }) { Text("Delete") } },
                            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
                    }
                }
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Avatar(s.self, 34.dp)
            OutlinedTextField(text, { text = it.take(1000) }, modifier = Modifier.weight(1f), maxLines = 4,
                shape = RoundedCornerShape(24.dp), placeholder = { Text("Add a comment") },
                trailingIcon = {
                    IconButton(enabled = text.isNotBlank() && !vm.busy, onClick = {
                        val draft = text
                        vm.act(Action("comment", p.id, text = draft.trim()), lock = true) {
                            if (draft == text) text = ""
                            submitted++
                        }
                    }) { Icon(Icons.AutoMirrored.Rounded.Send, "Send comment") }
                })
        }
    }
}
