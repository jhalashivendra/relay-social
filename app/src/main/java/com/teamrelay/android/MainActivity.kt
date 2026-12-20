package com.teamrelay.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm = viewModel<RelayModel>()
            val dark = isSystemInDarkTheme()
            val cinematic = vm.route.page in listOf(Page.Clips, Page.View, Page.Stories)
            val view = LocalView.current
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, view)
                bars.isAppearanceLightStatusBars = !dark && !cinematic
                bars.isAppearanceLightNavigationBars = !dark && !cinematic
            }
            RelayTheme(dark) {
                CompositionLocalProvider(LocalHttp provides vm.client) {
                    key(vm.state?.me) {
                        CompositionLocalProvider(LocalRelayImages provides rememberRelayImageLoader()) {
                            Surface(color = if (cinematic) Color.Black else paper, modifier = Modifier.fillMaxSize()) {
                                Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                                    Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) { Relay(vm) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Relay(vm: RelayModel) {
    val s = remember(vm.state, vm.now) { vm.state?.visible(vm.now) }
    val notices = remember { SnackbarHostState() }
    LaunchedEffect(vm) { for (event in vm.events) notices.showSnackbar(event, duration = SnackbarDuration.Short) }
    val resumed = isPlayerResumed()
    LaunchedEffect(resumed, s?.me) {
        if (resumed && s != null) {
            while (true) {
                vm.now = System.currentTimeMillis()
                vm.refresh()
                delay(if (isDemo) 30_000L else 12_000L)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        when {
            vm.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            s == null -> Welcome(vm)
            else -> MainScreens(vm, s)
        }
        SnackbarHost(notices, Modifier.align(Alignment.BottomCenter).padding(bottom = 68.dp))
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun MainScreens(vm: RelayModel, s: SocialState) {
    val route = vm.route
    val holder = rememberSaveableStateHolder()
    val tabs = vm.stack.isEmpty()
    BackHandler(enabled = !tabs || vm.tab != Page.Home || vm.overlay != null) {
        if (!vm.busy) vm.back()
    }
    val stackKeys = vm.stack.map { it.key }
    var previous by remember { mutableStateOf(emptyList<Int>()) }
    LaunchedEffect(stackKeys) {
        (previous - stackKeys.toSet()).forEach { holder.removeState(it) }
        previous = stackKeys
    }
    Column(Modifier.fillMaxSize()) {
        if (vm.disconnected) Text("Updates paused  ·  Tap to reconnect", Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.errorContainer).clickable { vm.refresh(true) }.padding(9.dp),
            color = MaterialTheme.colorScheme.onErrorContainer, textAlign = TextAlign.Center, fontSize = 13.sp)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            holder.SaveableStateProvider(route.key) {
                key(route.key) {
                    val enter = remember { Animatable(if (tabs) 1f else 0f) }
                    LaunchedEffect(Unit) { if (!tabs) enter.animateTo(1f, tween(185)) }
                    Box(Modifier.fillMaxSize().graphicsLayer {
                        alpha = .6f + .4f * enter.value
                        translationY = 13.dp.toPx() * (1f - enter.value)
                    }) { Destination(vm, s, route) }
                }
            }
        }
        if (tabs && !WindowInsets.isImeVisible) Tabs(vm, s, route.page == Page.Clips)
    }
    vm.overlay?.let { key(it) { Panels(vm, s, it) } }
}

@Composable
private fun Destination(vm: RelayModel, s: SocialState, r: Route) {
    val p = if (r.page == Page.View && r.extra == "message") {
        s.messages.find { it.id == r.id }?.let { Post(it.id, it.from, "message", it.text, it.media, it.created) }
    } else s.posts.find { it.id == r.id }
    val person = s.users.find { it.id == r.id && it.id !in s.blocked }
    val context = LocalContext.current
    when (r.page) {
        Page.Home -> Home(vm, s)
        Page.Explore, Page.Search -> Column {
            if (r.page == Page.Search) Header("Explore", vm::back)
            Explore(s, vm.now, r.id, vm::profile, vm::open)
        }
        Page.Create -> Composer(r.id, s.self, isDemo, vm.busy, vm::back) { kind, text, items ->
            vm.act(Action("publish", kind = kind, text = text, media = items), lock = true) {
                if (isDemo) clearDraft(context, kind)
                vm.select(Page.Home)
                vm.notify(if (isDemo) "Added to your offline demo" else "Shared with colleagues")
            }
        }
        Page.Profile -> when {
            r.id.isBlank() -> Profile(vm, s, s.self)
            person != null -> Profile(vm, s, person)
            else -> Unavailable(vm)
        }
        Page.EditProfile -> EditProfile(vm, s.self)
        Page.Settings -> Settings(vm, s)
        Page.People -> People(vm, s, r)
        Page.Activity -> ActivityList(vm, s)
        Page.Messages -> Inbox(s, vm.now, vm::back) { vm.go(Page.Chat, it) }
        Page.Chat -> if (person == null) Unavailable(vm) else ThreadScreen(s, vm.now, person, vm::back,
            vm::profile, vm::open, { text, asset, at, success ->
                vm.act(Action("message", person.id, text = text, media = listOfNotNull(asset), sendAt = at),
                    lock = true, done = success)
            }, { vm.act(Action("read", person.id)) }, vm.busy, { vm.act(Action("cancel", it)) },
            { vm.go(Page.View, it, "message") })
        Page.View -> if (p == null) Unavailable(vm) else MediaViewer(p, r.extra.toIntOrNull() ?: 0, vm::back)
        Page.Detail -> if (p == null) Unavailable(vm) else Column {
            Header("Post", vm::back)
            LazyColumn { item { PostCard(vm, s, p, vm.overlay == null, expanded = true) } }
        }
        Page.Clips -> {
            val clips = s.posts.filter { it.kind == "clip" }
            if (clips.isEmpty()) {
                Column(Modifier.fillMaxSize().background(paper)) {
                    Header("Clips", if (vm.stack.isEmpty()) null else vm::back)
                    Empty(Icons.Outlined.SmartDisplay, "Share the first clip", "Post a short video for colleagues.", "Create clip") { vm.go(Page.Create, "clip") }
                }
            } else Box(Modifier.fillMaxSize()) {
                ClipsScreen(clips, clips.indexOfFirst { it.id == r.id }.coerceAtLeast(0), s,
                    vm.overlay == null, vm::profile, vm::like, { vm.show(Panel.Comments, it.id) },
                    { vm.show(Panel.Share, it.id) }, vm::save, { vm.show(Panel.More, it.id) },
                    { vm.go(Page.Create, "clip") }, onBack = if (vm.stack.isEmpty()) null else vm::back)
            }
        }
        Page.Stories -> {
            val stories = s.stories()
            if (stories.isEmpty()) LaunchedEffect(Unit) { vm.back() }
            else StoryViewer(stories, stories.indexOfFirst { it.id == r.id }.coerceAtLeast(0),
                s, vm::back, vm::profile, vm::markSeen, { story, text ->
                    vm.act(Action("message", story.author, text = text, postId = story.id)) { vm.notify("Reply sent") }
                }, vm::like, { vm.show(Panel.More, it.id) }, active = vm.overlay == null)
        }
    }
}

@Composable
private fun Unavailable(vm: RelayModel) {
    Column(Modifier.fillMaxSize().background(paper)) {
        Header("Relay", vm::back)
        Empty(Icons.Outlined.VisibilityOff, "No longer available", "This item may have expired or been removed.")
    }
}
