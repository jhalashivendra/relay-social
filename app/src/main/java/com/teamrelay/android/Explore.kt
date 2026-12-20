package com.teamrelay.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val tagPattern = Regex("""#[\p{L}\p{M}\p{N}_]+""")

private fun tagsByPopularity(posts: List<Post>): List<Pair<String, Int>> {
    val counts = mutableMapOf<String, Int>()
    val names = mutableMapOf<String, String>()
    for (post in posts) {
        val tags = tagPattern.findAll(post.text).map { it.value }.distinctBy { it.lowercase() }
        for (tag in tags) {
            val key = tag.lowercase()
            names.putIfAbsent(key, tag)
            counts[key] = (counts[key] ?: 0) + 1
        }
    }
    return counts.map { names.getValue(it.key) to it.value }.sortedByDescending { it.second }
}

private fun User.findable() = "$name $location ${zone.replace('_', ' ')}"

@Composable
fun Explore(s: SocialState, now: Long, initial: String, profile: (String) -> Unit, open: (Post) -> Unit) {
    val palette = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var query by rememberSaveable(initial) { mutableStateOf(initial) }
    var tab by rememberSaveable(initial) { mutableIntStateOf(if (initial.startsWith("#")) 3 else 0) }
    var following by rememberSaveable(initial) { mutableStateOf(false) }
    val term = query.trim()
    val people = remember(s.users, s.blocked, following, s.me) {
        val follows = s.self.following.toSet()
        s.colleagues.filter { !following || it.id in follows }.sortedBy { it.name.lowercase() }
    }
    val authors = remember(people, s.self, following) {
        (if (following) people else people + s.self).associateBy { it.id }
    }
    val posts = remember(s.posts, authors) {
        s.posts.filter { it.kind != "story" && it.author in authors }.sortedByDescending { it.created }
    }
    val tags = remember(posts) { tagsByPopularity(posts) }
    val matchingTags = remember(tags, term) { tags.filter { it.first.contains(term, ignoreCase = true) } }
    val matchingPeople = remember(people, term) {
        people.filter { "${it.findable()} ${it.bio}".contains(term, ignoreCase = true) }
    }
    val matchingPosts = remember(posts, term, authors, tags) {
        val exactTag = tags.any { it.first.equals(term, ignoreCase = true) }
        posts.filter { post ->
            if (exactTag) tagPattern.findAll(post.text).any { it.value.equals(term, ignoreCase = true) }
            else post.text.contains(term, ignoreCase = true) ||
                authors.getValue(post.author).findable().contains(term, ignoreCase = true)
        }
    }
    val cities = remember(people, now) {
        people.distinctBy { it.location.lowercase() }
            .sortedWith(compareBy<User> { it.local(now).offset.totalSeconds }.thenBy { it.location })
    }
    val landing = tab == 0 && term.isEmpty()
    val headings = listOf("Discover", "People", "Tags", "Posts")
    fun reset() {
        focus.clearFocus()
        query = ""
        tab = 0
        following = false
    }
    BackHandler(initial.isEmpty() && (!landing || following)) { reset() }
    Column(Modifier.fillMaxSize().background(palette.surface)) {
        if (initial.isEmpty()) Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp).heightIn(min = 62.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Explore", fontSize = 27.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.7).sp,
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier.clip(CircleShape).toggleable(following, role = Role.Checkbox) {
                    focus.clearFocus()
                    following = it
                }.heightIn(min = 48.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (following) Icons.Rounded.CheckCircle else Icons.Rounded.PeopleOutline,
                    null, tint = palette.primary, modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Following", style = MaterialTheme.typography.labelLarge, color = palette.primary)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).background(palette.surfaceContainer, CircleShape)
                .heightIn(min = 48.dp).padding(start = 15.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = palette.onSurfaceVariant)
            BasicTextField(
                value = query, onValueChange = { if (it.length <= 200) query = it },
                modifier = Modifier.weight(1f).semantics { contentDescription = "Search Relay" }.padding(10.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.onSurface),
                singleLine = true,
                cursorBrush = SolidColor(palette.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                decorationBox = { field ->
                    Box {
                        if (query.isEmpty()) Text(
                            "People, places, posts or #tags", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = palette.onSurfaceVariant.copy(alpha = .77f),
                        )
                        field()
                    }
                },
            )
            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                Icon(Icons.Rounded.Cancel, "Clear search", tint = palette.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().selectableGroup().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            headings.forEachIndexed { index, label ->
                val selected = index == tab
                Column(
                    Modifier.selectable(selected, role = Role.Tab) { tab = index; focus.clearFocus() }
                        .padding(horizontal = 13.dp),
                ) {
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        Text(
                            label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) palette.primary else palette.onSurfaceVariant,
                            fontSize = 15.sp,
                        )
                    }
                    Spacer(
                        Modifier.size(26.dp, 3.dp).background(if (selected) palette.primary else Color.Transparent, CircleShape),
                    )
                }
            }
        }
        HorizontalDivider(color = palette.outlineVariant.copy(alpha = .5f))
        key(tab, term, following) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 18.dp)) {
                if (landing && cities.isNotEmpty()) {
                    item {
                        val today = s.self.local(now).toLocalDate()
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            items(cities, key = { it.id }) { city ->
                                CityClock(city, now, today) {
                                    query = city.location
                                    focus.clearFocus()
                                }
                            }
                        }
                    }
                }
                if (landing) {
                    if (cities.isEmpty()) item { Spacer(Modifier.height(16.dp)) }
                    itemsIndexed(posts.chunked(3)) { index, group ->
                        GalleryRow(group, index) { focus.clearFocus(); open(it) }
                    }
                }
                if (!landing && tab <= 1 && matchingPeople.isNotEmpty()) {
                    if (tab == 0) item { ResultsHeader("People", matchingPeople.size > 3) { tab = 1 } }
                    items(if (tab == 0) matchingPeople.take(3) else matchingPeople, key = { "user-${it.id}" }) { user ->
                        DirectoryRow(user, now) { focus.clearFocus(); profile(user.id) }
                    }
                }
                if (!landing && (tab == 0 || tab == 2) && matchingTags.isNotEmpty()) {
                    if (tab == 0) item { ResultsHeader("Tags", matchingTags.size > 3) { tab = 2 } }
                    items(if (tab == 0) matchingTags.take(3) else matchingTags, key = { "tag-${it.first}" }) { (tag, total) ->
                        Row(
                            Modifier.fillMaxWidth().clickable { query = tag; tab = 3; focus.clearFocus() }
                                .padding(horizontal = 18.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp).background(palette.surfaceContainer, CircleShape), contentAlignment = Alignment.Center) {
                                Text("#", color = palette.primary, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(14.dp))
                            Text(tag, Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (total == 1) "1 post" else "$total posts", color = palette.onSurfaceVariant)
                        }
                    }
                }
                if (!landing && (tab == 0 || tab == 3) && matchingPosts.isNotEmpty()) {
                    if (tab == 0) item { ResultsHeader("Posts", false) {} }
                    items(matchingPosts, key = { "post-${it.id}" }) { post ->
                        val author = authors.getValue(post.author)
                        Row(
                            Modifier.fillMaxWidth().clickable { focus.clearFocus(); open(post) }
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (post.media.isEmpty()) Avatar(author, 42.dp)
                            else PreviewTile(post, Modifier.size(78.dp).clip(RoundedCornerShape(12.dp)))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(author.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    post.text.ifBlank { if (post.kind == "clip") "Clip" else "Media post" },
                                    style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${author.location} · ${age(post.created, now)}", color = palette.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
                val empty = when (tab) {
                    1 -> matchingPeople.isEmpty()
                    2 -> matchingTags.isEmpty()
                    3 -> matchingPosts.isEmpty()
                    else -> matchingPosts.isEmpty() && (landing || matchingPeople.isEmpty() && matchingTags.isEmpty())
                }
                if (empty) item {
                    Column(
                        Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            if (term.isNotBlank()) "No matches" else "No ${if (tab == 0) "posts" else headings[tab].lowercase()} yet",
                            fontWeight = FontWeight.Bold,
                        )
                        if (!landing || following) TextButton(onClick = ::reset) { Text("Show everyone") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsHeader(label: String, more: Boolean, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
        if (more) TextButton(onClick = action) { Text("See all") }
    }
}

@Composable
private fun DirectoryRow(user: User, now: Long, onClick: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(user, 47.dp)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(user.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            Text(
                user.location, color = palette.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(user.clock(now), color = palette.primary, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun CityClock(user: User, now: Long, today: LocalDate, onClick: () -> Unit) {
    val local = user.local(now)
    val night = local.hour !in 6..18
    val (top, bottom, sun) = when (local.hour) {
        in 6..9 -> Triple(Color(0xFFFFE9BB), Color(0xFFFFCEAA), Color(0xFFFF8B36))
        in 10..15 -> Triple(Color(0xFFD7F6F4), Color(0xFFA4DED8), Color(0xFFFFBC3F))
        in 16..18 -> Triple(Color(0xFFE2D8FB), Color(0xFFFFC8B4), Color(0xFFFC7345))
        in 19..22 -> Triple(Color(0xFF20274A), Color(0xFF515C98), Color(0xFFFFF2B5))
        else -> Triple(Color(0xFF102A36), Color(0xFF2E5D63), Color(0xFFC1F9DD))
    }
    val ink = if (night) Color.White else Color(0xFF142B27)
    val day = when (local.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> local.format(DateTimeFormatter.ofPattern("EEE", Locale.US))
    }
    Box(
        Modifier.width(147.dp).clip(RoundedCornerShape(17.dp))
            .background(Brush.verticalGradient(listOf(top, bottom))).clickable(onClick = onClick),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val r = 11.dp.toPx()
            val point = Offset(size.width - 2.2f * r, 2.15f * r)
            drawCircle(sun.copy(alpha = .1f), 3.5f * r, point)
            drawCircle(sun.copy(alpha = .19f), 2.05f * r, point)
            drawCircle(sun, r, point)
            if (night) {
                drawCircle(top, r * .86f, point + Offset(.44f * r, -.3f * r))
                drawCircle(sun, .1f * r, point - Offset(1.3f * r, 1.05f * r))
                drawCircle(sun, .13f * r, point + Offset(1.2f * r, 1.28f * r))
            }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Text(
                user.location, color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 21.dp),
            )
            Spacer(Modifier.height(11.dp))
            val time = user.clock(now)
            Text(
                buildAnnotatedString {
                    append(time.substringBefore(' '))
                    withStyle(SpanStyle(fontSize = 12.sp)) { append(" ${time.substringAfter(' ')}") }
                },
                color = ink, fontWeight = FontWeight.Bold, fontSize = 23.sp, maxLines = 1,
            )
            Text(day, color = ink.copy(alpha = .81f), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun GalleryRow(group: List<Post>, index: Int, open: (Post) -> Unit) {
    val feature = group.size == 3 && index % 2 == 0
    val ratio = if (feature) 1.5f else group.size.coerceAtLeast(2).toFloat()
    val gap = 5.dp
    Row(
        Modifier.fillMaxWidth().padding(start = 13.dp, end = 13.dp, bottom = gap).aspectRatio(ratio),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        if (feature) {
            if (index % 4 == 0) GalleryTile(group.first(), Modifier.fillMaxHeight().weight(2f), open)
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                for (post in group.drop(1)) GalleryTile(post, Modifier.fillMaxWidth().weight(1f), open)
            }
            if (index % 4 != 0) GalleryTile(group.first(), Modifier.fillMaxHeight().weight(2f), open)
        } else {
            for (post in group) GalleryTile(post, Modifier.fillMaxHeight().weight(1f), open)
        }
    }
}

@Composable
private fun GalleryTile(post: Post, modifier: Modifier, open: (Post) -> Unit) {
    Box(modifier.clip(RoundedCornerShape(11.dp)).clickable { open(post) }.semantics {
        contentDescription = post.text.ifBlank { if (post.kind == "clip") "Clip" else "Media post" }
    }) {
        PreviewTile(post, Modifier.fillMaxSize())
    }
}
