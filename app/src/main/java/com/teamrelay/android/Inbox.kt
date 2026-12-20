package com.teamrelay.android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ScheduleSend
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val dayLabel = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

private fun User.localLabel(me: User, now: Long): String {
    val localDay = local(now).toLocalDate()
    val myDay = me.local(now).toLocalDate()
    val day = when {
        localDay > myDay -> "Tomorrow · "
        localDay < myDay -> "Yesterday · "
        else -> ""
    }
    return "$location · $day${clock(now)}"
}

@Composable
private fun MessageSearch(value: String, placeholder: String, update: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)
            .background(colors.surfaceContainer, CircleShape).heightIn(min = 48.dp).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, Modifier.size(21.dp), tint = colors.onSurfaceVariant)
        BasicTextField(
            value, update, singleLine = true, cursorBrush = SolidColor(colors.primary),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 12.dp)
                .semantics { contentDescription = placeholder },
            decorationBox = { field ->
                Box {
                    if (value.isEmpty()) Text(placeholder, color = colors.onSurfaceVariant, maxLines = 1)
                    field()
                }
            },
        )
        if (value.isNotEmpty()) IconButton(onClick = { update("") }) { Icon(Icons.Rounded.Close, "Clear search") }
    }
}

private fun LazyListScope.directory(users: List<User>, me: User, now: Long, open: (String) -> Unit) {
    items(users, key = { "person-" + it.id }) { user ->
        Row(
            Modifier.fillMaxWidth().clickable { open(user.id) }.padding(horizontal = 20.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Avatar(user, 46.dp)
            Column(Modifier.weight(1f)) {
                Text(user.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    user.localLabel(me, now), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(Icons.Rounded.ChatBubbleOutline, "Message ${user.firstName}", Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun InboxHeading(title: String) {
    Text(title, Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Inbox(s: SocialState, now: Long, back: () -> Unit, open: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    var picking by rememberSaveable { mutableStateOf(false) }
    val lookup = query.trim()
    val people = remember(s.users, s.me, s.blocked) { s.colleagues.sortedBy { it.name.lowercase() } }
    val threads = remember(s.messages, s.me) { s.messages.sortedBy(Message::created).groupBy { it.peer(s.me) } }
    val posts = remember(s.posts) { s.posts.associateBy(Post::id) }
    val following = people.filter { it.id in s.self.following }
    fun User.matches(key: String) = name.contains(key, true) || location.contains(key, true)
    val conversations = remember(people, threads, lookup) {
        people.mapNotNull { person ->
            val history = threads[person.id] ?: return@mapNotNull null
            val preview = if (person.matches(lookup)) history.last()
                else history.lastOrNull { it.text.contains(lookup, true) } ?: return@mapNotNull null
            person to preview
        }.sortedByDescending { it.second.created }
    }
    val others = people.filter { it.id !in threads && it.matches(lookup) }

    Column(Modifier.fillMaxSize().background(colors.surface)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 6.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Messages", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            FilledTonalIconButton(
                onClick = { picking = true },
                colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
            ) { Icon(Icons.Rounded.Edit, "New message", Modifier.size(20.dp)) }
        }
        MessageSearch(query, "Search people or messages") { query = it }
        key(lookup) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
                if (lookup.isEmpty() && following.isNotEmpty()) {
                    item {
                        InboxHeading("Local time")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(following, key = User::id) { user ->
                                Column(
                                    Modifier.width(78.dp).clip(RoundedCornerShape(14.dp))
                                        .clickable { open(user.id) }.padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Avatar(user, 54.dp)
                                    Spacer(Modifier.height(6.dp))
                                    Text(user.firstName, style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(user.clock(now), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(top = 12.dp), color = colors.outlineVariant.copy(alpha = .55f))
                    }
                }
                if (conversations.isNotEmpty()) {
                    item { InboxHeading(if (lookup.isBlank()) "Conversations" else "Messages") }
                    items(conversations, key = { it.first.id }) { (person, preview) ->
                        val unread = threads[person.id].orEmpty().count { it.from == person.id && !it.read }
                        val share = posts[preview.postId]
                        val description = preview.text.ifBlank {
                            when (preview.media.firstOrNull()?.video) {
                                true -> "Video"
                                false -> "Photo"
                                null -> "Shared a ${share?.kind ?: "post"}"
                            }
                        }
                        val later = preview.created > now && preview.from == s.me
                        val line = if (later) "Scheduled · $description" else if (preview.from == s.me) "You · $description" else description
                        Row(
                            Modifier.fillMaxWidth().clickable { open(person.id) }.padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Avatar(person, 52.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(person.name, fontWeight = if (unread > 0) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(line, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (unread > 0) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (unread > 0) colors.onSurface else colors.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(if (later) s.self.clock(preview.created) else age(preview.created, now), style = MaterialTheme.typography.labelSmall,
                                    color = if (unread > 0) colors.primary else colors.onSurfaceVariant)
                                if (unread > 0) {
                                    Box(Modifier.defaultMinSize(21.dp, 21.dp).background(colors.primary, CircleShape)
                                        .semantics { contentDescription = "$unread unread messages" },
                                        contentAlignment = Alignment.Center) {
                                        Text(if (unread > 99) "99+" else "$unread", Modifier.padding(horizontal = 6.dp),
                                            color = colors.onPrimary, style = MaterialTheme.typography.labelSmall)
                                    }
                                } else if (preview.from == s.me) {
                                    Icon(if (later) Icons.Rounded.Schedule else if (preview.read) Icons.Rounded.DoneAll else Icons.Rounded.Done,
                                        if (preview.read) "Seen" else "Sent", Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                if (others.isNotEmpty() && (lookup.isNotBlank() || conversations.isEmpty())) {
                    item { InboxHeading(if (lookup.isBlank()) "Start a conversation" else "People") }
                    directory(others, s.self, now, open)
                }
                if (conversations.isEmpty() && others.isEmpty()) {
                    item {
                        Text(if (lookup.isEmpty()) "Conversations will appear here when colleagues join."
                            else "No matches. Try a name, city or message.",
                            Modifier.padding(24.dp), color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (picking) {
        var name by rememberSaveable { mutableStateOf("") }
        val results = people.filter { it.matches(name.trim()) }
        ModalBottomSheet(
            onDismissRequest = { picking = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = colors.surface,
        ) {
            Text("New message", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
            MessageSearch(name, "Search by name or city") { name = it }
            LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(.72f)) {
                if (results.isEmpty()) item { Text("No colleagues found.", Modifier.padding(20.dp)) }
                directory(results, s.self, now) { picking = false; open(it) }
            }
        }
    }
}

@Composable
private fun SharedPreview(post: Post, author: User, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.surface)
            .clickable(onClick = open).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PreviewTile(post, Modifier.size(72.dp).clip(RoundedCornerShape(9.dp)))
        Column(Modifier.weight(1f)) {
            Text(author.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge, color = colors.onSurface, fontWeight = FontWeight.Bold)
            Text(post.text.ifBlank { "View ${post.kind}" }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
fun ThreadScreen(
    s: SocialState, now: Long, person: User, back: () -> Unit, profile: (String) -> Unit,
    post: (Post) -> Unit, send: (String, Media?, Long, () -> Unit) -> Unit, read: () -> Unit,
    busy: Boolean, cancelScheduled: (String) -> Unit, attachment: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val messages = remember(s.messages, s.me, person.id) {
        s.messages.filter { it.peer(s.me) == person.id }.sortedBy(Message::created).asReversed()
    }
    val posts = remember(s.posts) { s.posts.associateBy(Post::id) }
    val unread = messages.firstOrNull { it.from == person.id && !it.read }?.id
    val recent = messages.firstOrNull()
    val lastMine = messages.firstOrNull { it.from == s.me }?.id
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val today = s.self.local(now).toLocalDate()
    val resumed = isPlayerResumed()
    var draft by rememberSaveable(person.id) { mutableStateOf("") }
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    var cancel by remember { mutableStateOf<Message?>(null) }
    var sendAt by rememberSaveable { mutableLongStateOf(0L) }
    var picked by rememberSaveable { mutableStateOf("") }
    var video by rememberSaveable { mutableStateOf(false) }
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null && uri.scheme == "content") {
            picked = uri.toString()
            video = ctx.contentResolver.getType(uri)?.startsWith("video/") == true
        }
    }
    val asset = if (picked.isBlank()) null else Media(picked, video)
    LaunchedEffect(unread, resumed) { if (resumed && unread != null) read() }
    LaunchedEffect(recent?.id) {
        if (recent != null && (recent.from == s.me || list.firstVisibleItemIndex <= 1)) list.animateScrollToItem(0)
    }
    val canSend = (draft.isNotBlank() || asset != null) && draft.length <= 2000 && !busy && (sendAt == 0L || sendAt > now)
    fun submit() {
        if (!canSend) return
        val submitted = draft
        send(submitted.trim(), asset, sendAt) {
            if (draft == submitted) draft = ""
            picked = ""
            sendAt = 0L
        }
    }
    if (choosingTime) ScheduleDialog(s.self, person, now, { choosingTime = false }) {
        sendAt = it
        choosingTime = false
    }
    cancel?.let { target ->
        AlertDialog(onDismissRequest = { cancel = null }, title = { Text("Cancel scheduled message?") },
            text = { Text("This removes the message before it’s delivered.") },
            confirmButton = { TextButton({ cancelScheduled(target.id); cancel = null }) { Text("Cancel delivery") } },
            dismissButton = { TextButton({ cancel = null }) { Text("Keep scheduled") } })
    }

    Column(Modifier.fillMaxSize().background(colors.surface)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Row(
                Modifier.weight(1f).clickable { profile(person.id) }.padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Avatar(person, 42.dp)
                Column(Modifier.weight(1f)) {
                    Text(person.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(person.localLabel(s.self, now), style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Rounded.ChevronRight, "View profile", tint = colors.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .55f))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                Modifier.fillMaxSize(), state = list, reverseLayout = true,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            ) {
                itemsIndexed(messages, key = { _, m -> m.id }) { i, message ->
                    val outgoing = message.from == s.me
                    val older = messages.getOrNull(i + 1)
                    val newer = messages.getOrNull(i - 1)
                    val date = s.self.local(message.created).toLocalDate()
                    val divider = older == null || date != s.self.local(older.created).toLocalDate()
                    val groupEnd = newer == null || newer.from != message.from ||
                        newer.created - message.created > 5 * 60_000 || date != s.self.local(newer.created).toLocalDate()
                    Column(
                        Modifier.fillMaxWidth().padding(bottom = if (groupEnd) 12.dp else 3.dp),
                        horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start,
                    ) {
                        if (divider) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                                Text(when (date) {
                                    today -> "Today"
                                    today.minusDays(1) -> "Yesterday"
                                    else -> date.format(dayLabel)
                                }, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            }
                        }
                        val share = posts[message.postId]
                        val bubble = RoundedCornerShape(
                            topStart = 19.dp, topEnd = 19.dp,
                            bottomEnd = if (outgoing && groupEnd) 5.dp else 19.dp,
                            bottomStart = if (!outgoing && groupEnd) 5.dp else 19.dp,
                        )
                        Box(Modifier.fillMaxWidth(.83f), contentAlignment = if (outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
                            Column(
                                Modifier.background(if (outgoing) colors.primary else colors.surfaceContainerHigh, bubble)
                                    .padding(if (share == null) 0.dp else 5.dp),
                            ) {
                                if (message.media.isNotEmpty()) {
                                    val preview = Post(message.id, message.from, "message", message.text, message.media, message.created)
                                    PreviewTile(preview, Modifier.fillMaxWidth().height(200.dp).clip(bubble)
                                        .clickable { attachment(message.id) })
                                }
                                if (share != null) SharedPreview(share, s.user(share.author)) { post(share) }
                                if (message.text.isNotBlank()) SelectionContainer {
                                    Text(message.text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        color = if (outgoing) colors.onPrimary else colors.onSurface)
                                }
                            }
                        }
                        if (outgoing && message.created > now) {
                            TextButton(onClick = { cancel = message }) {
                                Icon(Icons.Rounded.Schedule, null, Modifier.size(16.dp))
                                Text("  Scheduled · " + person.clock(message.created) + " for " + person.firstName + " · Cancel",
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        } else if (groupEnd) {
                            val status = if (message.id != lastMine) "" else if (message.read) " · Seen" else " · Sent"
                            Text(s.self.clock(message.created) + status, Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp),
                                style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 18.dp).clickable { profile(person.id) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Avatar(person, 76.dp)
                        Text(person.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(person.localLabel(s.self, now), style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                        Text("View profile", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    }
                }
            }
            val awayFromLatest by remember { derivedStateOf { list.firstVisibleItemIndex > 1 } }
            if (awayFromLatest) {
                FilledTonalIconButton(
                    onClick = { scope.launch { list.animateScrollToItem(0) } },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                ) { Icon(Icons.Rounded.ArrowDownward, "Jump to latest message") }
            }
        }
        if (asset != null || sendAt > 0) Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (asset != null) {
                PreviewTile(Post("draft", s.me, "message", "", listOf(asset), now),
                    Modifier.size(60.dp).clip(RoundedCornerShape(13.dp)))
                IconButton({ picked = "" }, enabled = !busy) { Icon(Icons.Rounded.Close, "Remove attachment") }
            }
            if (sendAt > 0) {
                Text(if (sendAt > now) "Send ${person.local(sendAt).format(dayLabel)} at ${person.clock(sendAt)} in ${person.location}"
                    else "Select a new time", Modifier.weight(1f).clickable { choosingTime = true },
                    style = MaterialTheme.typography.labelMedium, color = colors.primary)
                IconButton({ sendAt = 0 }, enabled = !busy) { Icon(Icons.Rounded.Close, "Clear schedule") }
            }
        }
        if (draft.length > 1800) {
            Text("${draft.length} / 2,000", Modifier.align(Alignment.End).padding(end = 20.dp),
                style = MaterialTheme.typography.labelSmall,
                color = if (draft.length > 2000) colors.error else colors.onSurfaceVariant)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)
                .background(colors.surfaceContainer, RoundedCornerShape(26.dp)).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo)) }, enabled = !busy) {
                Icon(Icons.Rounded.AddPhotoAlternate, "Attach a photo or video", tint = colors.primary)
            }
            BasicTextField(
                draft, { if (it.length <= 4000) draft = it }, maxLines = 5,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp).semantics { contentDescription = "Message" },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                decorationBox = { field ->
                    Box {
                        if (draft.isEmpty()) Text("Message…", color = colors.onSurfaceVariant)
                        field()
                    }
                },
            )
            IconButton({ focus.clearFocus(); choosingTime = true }, enabled = !busy) {
                Icon(Icons.Rounded.Schedule, "Send later", tint = colors.primary)
            }
            FilledIconButton(onClick = ::submit, enabled = canSend) {
                Icon(if (sendAt > 0) Icons.AutoMirrored.Rounded.ScheduleSend else Icons.Rounded.ArrowUpward, "Send message")
            }
        }
    }
}

internal fun deliveryTimes(recipient: User, now: Long): List<Long> {
    val start = recipient.local(now)
    return (0..6).flatMap { day ->
        listOf(9, 12, 15, 18).map { hour ->
            start.toLocalDate().plusDays(day.toLong()).atTime(hour, 0)
                .atZone(start.zone).toInstant().toEpochMilli()
        }
    }.filter { it > now + 60_000L && it <= now + 7 * DAY_MS }
}

@Composable
private fun ScheduleDialog(me: User, person: User, now: Long, dismiss: () -> Unit, choose: (Long) -> Unit) {
    val times = remember(person, now) { deliveryTimes(person, now) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Send later") },
        text = {
            Column {
                Text("Choose a time in ${person.location}. You’ll confirm it with the send button.")
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(times) { instant ->
                        Column(Modifier.fillMaxWidth().clickable { choose(instant) }.padding(vertical = 11.dp)) {
                            Text(person.local(instant).format(dayLabel) + " · " + person.clock(instant),
                                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Text(me.local(instant).format(dayLabel) + " · " + me.clock(instant) + " for you",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text("Close") } })
}
