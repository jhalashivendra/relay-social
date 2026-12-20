package com.teamrelay.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

val Lime = Color(0xFFADFA50)
val Pine = Color(0xFF15271D)
val ink @Composable get() = MaterialTheme.colorScheme.onSurface
val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val paper @Composable get() = MaterialTheme.colorScheme.surface
val tone @Composable get() = MaterialTheme.colorScheme.surfaceContainer
val green @Composable get() = MaterialTheme.colorScheme.primary

private val dayColors = lightColorScheme(
    primary = Color(0xFF246B39), onPrimary = Color.White, primaryContainer = Color(0xFFDDF6CC),
    onPrimaryContainer = Pine, secondary = Color(0xFF4D6250), secondaryContainer = Color(0xFFE2F4D8),
    onSecondaryContainer = Pine, surface = Color.White, background = Color.White,
    onBackground = Color(0xFF161916), onSurface = Color(0xFF161916), onSurfaceVariant = Color(0xFF616864),
    surfaceVariant = Color(0xFFF0F3EE), surfaceContainer = Color(0xFFF1F4F0),
    surfaceContainerLow = Color(0xFFF6F8F5), surfaceContainerHigh = Color(0xFFE8EEE5),
    outline = Color(0xFF878E88), outlineVariant = Color(0xFFE5E9E4)
)
private val nightColors = darkColorScheme(
    primary = Lime, onPrimary = Pine, primaryContainer = Color(0xFF25452F), onPrimaryContainer = Lime,
    secondary = Lime, secondaryContainer = Color(0xFF29432E), onSecondaryContainer = Color.White,
    surface = Color(0xFF101310), background = Color(0xFF101310), onSurface = Color(0xFFF0F3EF),
    onSurfaceVariant = Color(0xFFAAB3AB), surfaceVariant = Color(0xFF262C26),
    surfaceContainer = Color(0xFF202620), surfaceContainerLow = Color(0xFF1A201A),
    surfaceContainerHigh = Color(0xFF2A312B), outlineVariant = Color(0xFF2E362F)
)

@Composable
fun RelayTheme(dark:Boolean, content:@Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) nightColors else dayColors,
        shapes = Shapes(medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
        content = content)
}

@Composable
fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.relay), null, Modifier.size(32.dp))
        Text("Relay", Modifier.padding(start = 8.dp), fontSize = 29.sp, fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1.3).sp, lineHeight = 34.sp)
    }
}

@Composable
fun Avatar(user: User, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center) {
        Text(user.name.trim().split(" ").take(2).joinToString("") { it.take(1).uppercase() },
            fontSize = (size.value * .34f).sp, color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold, maxLines = 1)
        if (user.avatar.isNotEmpty()) AsyncImage(user.avatar, user.name, LocalRelayImages.current,
            modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun PreviewTile(post: Post, modifier: Modifier = Modifier) {
    val item = post.media.firstOrNull()
    Box(modifier.background(tone), contentAlignment = Alignment.Center) {
        if (item == null) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Pine, Color(0xFF27764F))))
                .padding(10.dp), contentAlignment = Alignment.CenterStart) {
                Text(post.text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    lineHeight = 17.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        } else {
            if (item.video) Poster(item, Modifier.fillMaxSize())
            else AsyncImage(item.url, post.text, LocalRelayImages.current, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
            if (post.media.size > 1 || item.video) Icon(
                if (item.video) Icons.Rounded.PlayArrow else Icons.Rounded.FilterNone,
                if (item.video) "Video" else "Multiple items", tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(24.dp)
                    .background(Color.Black.copy(alpha = .48f), RoundedCornerShape(7.dp)).padding(4.dp))
        }
    }
}

@Composable
fun Header(title: String, back: (() -> Unit)? = null, action: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        else Spacer(Modifier.width(18.dp))
        Text(title, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-.55).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        action()
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, text: String, action: String = "", click: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.background(tone, CircleShape).padding(17.dp).size(34.dp), tint = green)
        Text(title, fontWeight = FontWeight.Bold, fontSize = 19.sp, textAlign = TextAlign.Center)
        Text(text, color = muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        if (action.isNotEmpty()) Button(onClick = click) { Text(action) }
    }
}

@Composable
fun Tabs(vm: RelayModel, s: SocialState, dark: Boolean) {
    val color = if (dark) Color.White else ink
    val bg = if (dark) Color.Black else paper
    if (!dark) HorizontalDivider(thickness = Dp.Hairline)
    Row(Modifier.fillMaxWidth().background(bg).height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(Page.Home, Page.Explore, Page.Create, Page.Clips, Page.Profile).forEach { dest ->
            val active = dest == vm.tab
            Box(Modifier.weight(1f).fillMaxHeight().semantics { role = Role.Tab; selected = active }
                .clickable(onClickLabel = dest.name) {
                    if (dest == Page.Create) vm.go(dest, "post") else vm.select(dest)
                }, contentAlignment = Alignment.Center) {
                when (dest) {
                    Page.Create -> Icon(Icons.Rounded.Add, "Create", tint = Pine,
                        modifier = Modifier.size(47.dp, 38.dp).background(Lime, RoundedCornerShape(15.dp)).padding(5.dp))
                    Page.Profile -> Avatar(s.self, 28.dp,
                        Modifier.then(if (active) Modifier.border(2.dp, color, CircleShape).padding(3.dp) else Modifier))
                    else -> {
                        val icon = when (dest) {
                            Page.Home -> if (active) Icons.Rounded.Home else Icons.Outlined.Home
                            Page.Explore -> Icons.Rounded.Search
                            else -> if (active) Icons.Rounded.SmartDisplay else Icons.Outlined.SmartDisplay
                        }
                        Icon(icon, dest.name, Modifier.size(29.dp), tint = color)
                        if (active) Spacer(Modifier.align(Alignment.BottomCenter).padding(bottom = 5.dp)
                            .size(5.dp).background(if (dark) Lime else green, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
fun Welcome(vm: RelayModel) {
    var email by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val verify = vm.authEmail.isNotBlank()
    val valid = Regex("[a-z0-9][a-z0-9._+\\-]*@nvidia\\.com").matches(email.trim().lowercase())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)) {
        Brand()
        if (vm.canResume) {
            Text("Reconnecting to Relay", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(vm.authError.ifBlank { "Loading your feed…" }, color = muted)
            Button(onClick = vm::start, enabled = !vm.busy) { Text("Retry connection") }
            TextButton(onClick = vm::logout, enabled = !vm.busy) { Text("Sign out") }
            return@Column
        }
        if (!verify) {
            Row(Modifier.fillMaxWidth().height(212.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 4, 7).forEachIndexed { i, n ->
                    AsyncImage("file:///android_asset/demo/scene$n.jpg", null, LocalRelayImages.current,
                        modifier = Modifier.weight(if (i == 0) 1.7f else 1f).fillMaxHeight()
                            .padding(top = if (i == 1) 22.dp else 0.dp, bottom = if (i != 1) 22.dp else 0.dp)
                            .clip(RoundedCornerShape(22.dp)), contentScale = ContentScale.Crop)
                }
            }
        }
        Text(if (verify) "Check your email" else "Meet the people\nbehind the work.",
            fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        Text(when {
            isDemo -> "Explore Relay with fictional colleagues. Your demo posts and messages stay on this device."
            verify -> "If ${vm.authEmail} is on the employee roster, a six-digit code will arrive shortly. It expires in 10 minutes."
            else -> "Sign in with your NVIDIA work email to share moments with colleagues around the world."
        }, color = muted)
        if (!isDemo) OutlinedTextField(
            value = if (verify) code else email,
            onValueChange = { if (verify) code = it.filter(Char::isDigit).take(6) else email = it.take(100) },
            label = { Text(if (verify) "Verification code" else "Work email") },
            placeholder = { Text(if (verify) "000000" else "you@nvidia.com") },
            singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = if (verify) KeyboardType.NumberPassword else KeyboardType.Email))
        if (vm.authError.isNotBlank()) Text(vm.authError, color = MaterialTheme.colorScheme.error)
        Button(onClick = {
            when { isDemo -> vm.start(); verify -> vm.verify(code); else -> vm.request(email.trim().lowercase()) }
        }, enabled = !vm.busy && (isDemo || if (verify) code.length == 6 else valid),
            modifier = Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Pine)) {
            if (vm.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(if (isDemo) "Open offline demo" else if (verify) "Sign in" else "Email me a code", fontWeight = FontWeight.Bold)
        }
        if (verify) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { vm.changeEmail(); code = "" }, enabled = !vm.busy) { Text("Change email") }
            TextButton(onClick = { vm.request(vm.authEmail) }, enabled = !vm.busy) { Text("Resend code") }
        }
    }
}
