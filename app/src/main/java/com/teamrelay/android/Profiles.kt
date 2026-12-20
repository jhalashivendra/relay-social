package com.teamrelay.android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.ZoneId

@Composable
private fun RowScope.Stat(label: String, count: Int, tap: () -> Unit) {
    Column(Modifier.weight(1f).clickable(onClick = tap).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$count", fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(label, color = muted, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
fun Profile(vm: RelayModel, s: SocialState, user: User) {
    val mine = user.id == s.me
    val follows = user.id in s.self.following
    val all = s.posts.filter { it.author == user.id && it.kind != "story" }
    val stories = s.stories().filter { it.author == user.id }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val posts = when (tab) {
        1 -> all.filter { it.kind == "clip" }
        2 -> s.saved.mapNotNull { id -> s.posts.find { it.id == id } }
        else -> all
    }
    Column(Modifier.fillMaxSize()) {
        Header(if (mine) "My profile" else "Profile", if (vm.stack.isNotEmpty()) vm::back else null) {
            if (mine) IconButton(onClick = { vm.go(Page.Settings) }) { Icon(Icons.Outlined.Settings, "Settings") }
            else IconButton(onClick = { vm.show(Panel.Block, user.id) }) { Icon(Icons.Outlined.Block, "Block") }
        }
        LazyVerticalGrid(columns = GridCells.Fixed(3), horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(horizontal = 17.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                        val ring = if (stories.isEmpty()) Modifier else Modifier.border(2.5.dp, green, CircleShape)
                            .clickable { vm.open(stories.first()) }.padding(5.dp)
                        Avatar(user, 78.dp, ring)
                        Spacer(Modifier.width(6.dp))
                        Stat("Posts", all.size) { tab = 0 }
                        Stat("Followers", s.users.count { user.id in it.following }) { vm.go(Page.People, user.id, "Followers") }
                        Stat("Following", user.following.size) { vm.go(Page.People, user.id, "Following") }
                    }
                    Text(user.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 5.dp)) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp), tint = green)
                        Text("  ${user.location} · ${user.clock(vm.now)} local time", color = green, fontSize = 14.sp)
                    }
                    if (user.bio.isNotBlank()) Text(user.bio, fontSize = 15.sp, lineHeight = 21.sp)
                    Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (mine) {
                            FilledTonalButton({ vm.go(Page.EditProfile) }, modifier = Modifier.weight(1f)) { Text("Edit profile") }
                            FilledTonalButton({ vm.go(Page.Create, "post") }, modifier = Modifier.weight(1f)) { Text("Create") }
                        } else {
                            Button({ vm.follow(user.id) }, modifier = Modifier.weight(1f)) { Text(if (follows) "Following" else "Follow") }
                            FilledTonalButton({ vm.go(Page.Chat, user.id) }, modifier = Modifier.weight(1f)) { Text("Message") }
                        }
                    }
                    Row {
                        listOf("Posts", "Clips", "Saved").take(if (mine) 3 else 2).forEachIndexed { i, name ->
                            Tab(selected = tab == i, onClick = { tab = i }, modifier = Modifier.weight(1f),
                                selectedContentColor = green, unselectedContentColor = muted) {
                                Text(name, Modifier.padding(vertical = 12.dp), fontWeight = FontWeight.SemiBold)
                                HorizontalDivider(color = if (tab == i) green else Color.Transparent, thickness = 2.dp)
                            }
                        }
                    }
                }
            }
            items(posts, key = Post::id) {
                PreviewTile(it, Modifier.fillMaxWidth().aspectRatio(.85f).clip(RoundedCornerShape(5.dp)).clickable { vm.open(it) })
            }
            if (posts.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Empty(Icons.Outlined.CollectionsBookmark, listOf("No posts yet", "No clips yet", "No saved posts")[tab],
                    when { tab == 2 -> "Tap the bookmark on a post to keep it here."
                        mine -> "Share a moment with your colleagues."
                        else -> "Check back when ${user.firstName} has shared something." })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfile(vm: RelayModel, user: User) {
    var name by rememberSaveable { mutableStateOf(user.name) }
    var avatar by rememberSaveable { mutableStateOf(user.avatar) }
    var bio by rememberSaveable { mutableStateOf(user.bio) }
    var city by rememberSaveable { mutableStateOf(user.city) }
    var zone by rememberSaveable { mutableStateOf(if (user.zone == "UTC" && user.city.isBlank()) ZoneId.systemDefault().id else user.zone) }
    var selecting by remember { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(PickVisualMedia()) { if (it != null) avatar = it.toString() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header("Edit profile", if (vm.busy) null else vm::back) {
            TextButton(enabled = name.isNotBlank() && !vm.busy, onClick = {
                vm.act(Action("profile", name = name.trim(), bio = bio.trim(), city = city.trim(), zone = zone, avatar = avatar), lock = true) {
                    vm.back()
                }
            }) { Text(if (vm.busy) "Saving…" else "Save", fontWeight = FontWeight.Bold) }
        }
        Column(Modifier.fillMaxWidth().padding(19.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(13.dp)) {
            Avatar(user.copy(avatar = avatar), 88.dp)
            Row {
                TextButton(onClick = { photo.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) { Text("Choose photo") }
                if (avatar.isNotEmpty()) TextButton(onClick = { avatar = "" }) { Text("Remove") }
            }
            OutlinedTextField(name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Display name") }, singleLine = true)
            OutlinedTextField(bio, { bio = it.take(240) }, Modifier.fillMaxWidth(), label = { Text("About me") }, minLines = 3)
            OutlinedTextField(city, { city = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Office city") }, singleLine = true)
            ListItem(headlineContent = { Text(zone.replace('_', ' ')) }, overlineContent = { Text("Time zone") },
                trailingContent = { Icon(Icons.Rounded.ExpandMore, "Select time zone") },
                colors = ListItemDefaults.colors(containerColor = tone), modifier = Modifier.clip(RoundedCornerShape(14.dp))
                    .clickable { selecting = true })
            Text("Your profile, city and local time are visible to colleagues.", color = muted, fontSize = 14.sp)
        }
    }
    if (selecting) ModalBottomSheet(onDismissRequest = { selecting = false }, containerColor = paper) {
        var query by remember { mutableStateOf("") }
        val zones = remember { ZoneId.getAvailableZoneIds().sorted() }
        Column(Modifier.fillMaxWidth().fillMaxHeight(.8f).imePadding()) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Search time zones") }, singleLine = true)
            LazyColumn {
                item { TextButton(onClick = { zone = ZoneId.systemDefault().id; selecting = false }) { Text("Use device time zone") } }
                items(zones.filter { it.replace('_', ' ').contains(query, true) }) { id ->
                    Text(id.replace('_', ' '), Modifier.fillMaxWidth().clickable { zone = id; selecting = false }.padding(16.dp))
                }
            }
        }
    }
}

@Composable
fun PersonLine(user: User, detail: String, tap: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().clickable(onClick = tap).padding(horizontal = 17.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(user, 45.dp)
        Column(Modifier.weight(1f)) {
            Text(user.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, fontSize = 13.sp, lineHeight = 18.sp, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

@Composable
fun People(vm: RelayModel, s: SocialState, r: Route) {
    val people = when (r.extra) {
        "Blocked" -> s.blocked.map(s::user)
        "Followers" -> s.users.filter { r.id in it.following && it.id !in s.blocked }
        else -> s.user(r.id).following.filterNot { it in s.blocked }.map(s::user)
    }
    Column {
        Header(r.extra, vm::back)
        LazyColumn {
            if (people.isEmpty()) item { Empty(Icons.Outlined.People, "No one here yet", "This list is empty.") }
            items(people) { u ->
                if (r.extra == "Blocked") PersonLine(u, "Blocked", {}) {
                    TextButton({ vm.act(Action("block", u.id, on = false)) }) { Text("Unblock") }
                } else PersonLine(u, "${u.location} · ${u.clock(vm.now)}", { vm.profile(u.id) }) {
                    if (u.id != s.me) TextButton({ vm.follow(u.id) }) {
                        Text(if (u.id in s.self.following) "Following" else "Follow")
                    }
                }
            }
        }
    }
}

@Composable
fun Option(icon: ImageVector, title: String, danger: Boolean = false, click: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else ink
    Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, tint = color)
        Text(title, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun Settings(vm: RelayModel, s: SocialState) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Header("Settings", vm::back)
        Column(Modifier.padding(16.dp).fillMaxWidth().background(tone, RoundedCornerShape(20.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Brand()
            Text(if (isDemo) "Offline demo" else "Employee network", fontWeight = FontWeight.Bold)
            Text(if (isDemo) "The people and conversations are fictional. Your changes stay on this device. Company sign-in requires the connected build."
                else "Posts are shared with employees who have access to Relay. Only send information you’re authorized to share.",
                fontSize = 14.sp, lineHeight = 20.sp, color = muted)
        }
        Option(Icons.Outlined.Person, "Edit profile") { vm.go(Page.EditProfile) }
        Option(Icons.Outlined.Block, "Blocked colleagues (${s.blocked.size})") { vm.go(Page.People, "", "Blocked") }
        if (isDemo) Option(Icons.Outlined.Refresh, "Reset demo") { vm.show(Panel.Reset) }
        Option(Icons.AutoMirrored.Outlined.Logout, if (isDemo) "Exit demo" else "Sign out", true) { vm.show(Panel.Logout) }
    }
}
