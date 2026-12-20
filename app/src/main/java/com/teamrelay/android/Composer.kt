package com.teamrelay.android

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.edit
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DraftFile = "demoTextDrafts"
fun clearDraft(context: Context, kind: String) {
    context.getSharedPreferences(DraftFile, Context.MODE_PRIVATE).edit { remove(kind) }
}

private val attachmentSaver = listSaver<List<Media>, String>(
    save = { items -> items.map { (if (it.video) "v" else "p") + it.url } },
    restore = { list -> list.map { Media(it.drop(1), it.startsWith("v")) } },
)

private suspend fun selection(context: Context, uris: List<Uri>, videoOnly: Boolean) =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        uris.map { uri ->
            require(uri.scheme == "content") { "Select a photo or video from your library." }
            val type = resolver.getType(uri).orEmpty()
            val video = type.startsWith("video/")
            require(video || type.startsWith("image/")) { "Choose a supported photo or video." }
            require(!videoOnly || video) { "Choose a video for your clip." }
            val length = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            require(length != null && length != 0L) { "This file is empty or unavailable." }
            require(length <= 100L * 1024 * 1024) { "Choose files under 100 MiB each." }
            Media(uri.toString(), video)
        }
    }

@Composable
fun Composer(
    initialKind: String, me: User, demo: Boolean, busy: Boolean,
    onBack: () -> Unit, onPublish: (String, String, List<Media>) -> Unit,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val prefs = remember(demo) {
        if (demo) context.getSharedPreferences(DraftFile, Context.MODE_PRIVATE) else null
    }
    var kind by rememberSaveable { mutableStateOf(initialKind) }
    var saved by rememberSaveable { mutableStateOf(prefs?.getString(initialKind, "").orEmpty()) }
    var text by rememberSaveable { mutableStateOf(saved) }
    var items by rememberSaveable(stateSaver = attachmentSaver) { mutableStateOf(emptyList<Media>()) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var cameraDialog by rememberSaveable { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val locked = busy || checking
    val remaining = (if (kind == "post") 10 else 1) - items.size
    val canShare = !locked && text.length <= 2200 && when (kind) {
        "clip" -> items.singleOrNull()?.video == true
        else -> text.isNotBlank() || items.isNotEmpty()
    }

    fun chooseKind(next: String) {
        if (next == kind) return
        error = when {
            next != "post" && items.size > 1 -> "Remove all but one attachment first."
            next == "clip" && items.any { !it.video } -> "Remove the photo before switching to a clip."
            else -> null
        }
        if (error == null) {
            kind = next
            saved = prefs?.getString(next, "").orEmpty()
            if (text.isEmpty()) text = saved
        }
    }

    fun add(results: List<Uri>) {
        if (results.isEmpty()) return
        val uris = results.distinct().filter { uri -> items.none { it.url == uri.toString() } }
        error = when {
            uris.isEmpty() -> "Already attached."
            uris.size > remaining -> "You can add $remaining more. Select fewer files."
            else -> null
        }
        if (error != null) return
        checking = true
        scope.launch {
            try {
                val media = selection(context, uris, kind == "clip")
                index = items.size
                items = items + media
            } catch (e: IllegalArgumentException) {
                error = e.message
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Couldn’t open a file. Select it again or choose another."
            } finally { checking = false }
        }
    }
    val single = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let { uri -> add(listOf(uri)) } }
    val multi = rememberLauncherForActivityResult(PickMultipleVisualMedia(remaining.coerceAtLeast(2))) { add(it) }
    fun library() {
        focus.clearFocus()
        val request = PickVisualMediaRequest(if (kind == "clip") PickVisualMedia.VideoOnly else PickVisualMedia.ImageAndVideo)
        try {
            if (remaining > 1) multi.launch(request) else single.launch(request)
        } catch (_: Exception) { error = "Couldn’t open the photo picker." }
    }

    fun captureDone(ok: Boolean) {
        val uri = cameraUri?.let(Uri::parse)
        cameraUri = null
        if (ok && uri != null) add(listOf(uri))
        else if (uri != null) runCatching { context.contentResolver.delete(uri, null, null) }
    }
    val takePhoto = rememberLauncherForActivityResult(TakePicture()) { captureDone(it) }
    val takeVideo = rememberLauncherForActivityResult(CaptureVideo()) { captureDone(it) }
    fun camera(video: Boolean) {
        cameraDialog = false
        focus.clearFocus()
        try {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val output = File.createTempFile("relay", if (video) ".mp4" else ".jpg", dir)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".camera", output)
            cameraUri = uri.toString()
            if (video) takeVideo.launch(uri) else takePhoto.launch(uri)
        } catch (_: Exception) {
            captureDone(false)
            error = "Camera unavailable. Choose a file from your library."
        }
    }

    Column(Modifier.fillMaxSize().background(colors.surface)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 18.dp).heightIn(min = 62.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, enabled = !locked) { Icon(Icons.Rounded.Close, "Close composer") }
            Text("Create", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Button(enabled = canShare, onClick = {
                focus.clearFocus()
                onPublish(kind, text.trim(), items)
            }) {
                Text(if (busy) "Sharing…" else "Share", fontWeight = FontWeight.Bold)
                if (!busy) Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.padding(start = 6.dp).size(17.dp))
            }
        }
        if (locked) LinearProgressIndicator(Modifier.fillMaxWidth())
        else HorizontalDivider(color = colors.outlineVariant.copy(alpha = .5f))
        error?.let { message ->
            Text(
                message, color = colors.onErrorContainer, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().background(colors.errorContainer).padding(16.dp),
            )
        }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            KindPicker(kind, !locked, ::chooseKind)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(me, 42.dp)
                Column(Modifier.weight(1f)) {
                    Text(me.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val audience = if (demo) "Only on this device" else "Everyone on Relay"
                    Text(
                        if (kind == "story") "$audience · 24 hours" else audience,
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            BasicTextField(
                value = text, onValueChange = { if (it.length <= 4096) text = it },
                enabled = !locked, minLines = 3, maxLines = 8,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Post text" },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                decorationBox = { field ->
                    Box {
                        if (text.isEmpty()) Text(
                            when {
                                kind == "clip" || items.isNotEmpty() -> "Write a caption…"
                                kind == "story" -> "Share a moment from your day…"
                                else -> "What would you like to share?"
                            }, color = colors.onSurfaceVariant.copy(alpha = .75f),
                        )
                        field()
                    }
                },
            )
            if (text.isNotEmpty() || saved.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (demo && (text.isNotBlank() || saved.isNotBlank())) {
                        TextButton(
                            enabled = !locked && text != saved && text.length <= 2200,
                            onClick = {
                                saved = text
                                if (text.isBlank()) clearDraft(context, kind)
                                else prefs?.edit { putString(kind, text) }
                            }, contentPadding = PaddingValues(horizontal = 4.dp),
                        ) {
                            Text(when {
                                text.isBlank() -> "Delete text draft"
                                text == saved -> "Text draft saved"
                                else -> "Save text draft"
                            })
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${text.length} / 2,200", style = MaterialTheme.typography.labelMedium,
                        color = if (text.length > 2200) colors.error else colors.onSurfaceVariant,
                    )
                }
            }
            if (items.isEmpty()) {
                EmptyMedia(kind, !locked, ::library)
            } else {
                Attachments(items, index, !locked, onSelect = { index = it }, onChange = { list, next ->
                    error = null
                    items = list
                    index = next
                })
            }
            if (remaining > 0) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = ::library, enabled = !locked,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(8.dp),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(if (items.isEmpty()) "Library" else "Add more")
                    }
                    OutlinedButton(
                        onClick = { if (kind == "clip") camera(true) else cameraDialog = true },
                        enabled = !locked, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(8.dp),
                    ) {
                        Icon(if (kind == "clip") Icons.Rounded.Videocam else Icons.Rounded.PhotoCamera, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(if (kind == "clip") "Record" else "Camera")
                    }
                }
            }
            if (kind == "story") {
                Text(
                    "Your story disappears after 24 hours.", color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    if (cameraDialog) AlertDialog(
        onDismissRequest = { cameraDialog = false }, title = { Text("Camera") },
        text = {
            Column {
                listOf(false, true).forEach { video ->
                    Row(
                        Modifier.fillMaxWidth().clickable { camera(video) }.padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(if (video) Icons.Rounded.Videocam else Icons.Rounded.PhotoCamera, null)
                        Text(if (video) "Record video" else "Take photo")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { cameraDialog = false }) { Text("Cancel") } },
    )
}

@Composable
private fun KindPicker(kind: String, enabled: Boolean, choose: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, CircleShape).padding(4.dp)) {
        listOf("post" to Icons.Rounded.GridView, "story" to Icons.Rounded.History, "clip" to Icons.Rounded.Movie)
            .forEach { (key, icon) ->
                val active = key == kind
                val background by animateColorAsState(
                    if (active) colors.primary else Color.Transparent, label = "Selected format",
                )
                val foreground = if (active) colors.onPrimary else colors.onSurfaceVariant
                Row(
                    Modifier.weight(1f).clip(CircleShape).background(background)
                        .selectable(active, enabled = enabled, role = Role.Tab) { choose(key) }.heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, Modifier.size(18.dp), tint = foreground)
                    Text(key.replaceFirstChar(Char::uppercase), color = foreground, style = MaterialTheme.typography.labelLarge)
                }
            }
    }
}

@Composable
private fun EmptyMedia(kind: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(colors.surfaceContainerLow, colors.surfaceContainerHigh)))
            .clickable(enabled = enabled, onClick = onClick).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(84.dp, 76.dp), contentAlignment = Alignment.Center) {
            val tile = RoundedCornerShape(12.dp)
            Spacer(Modifier.size(50.dp).offset(x = 7.dp, y = (-4).dp).rotate(12f).background(PlayerLime, tile))
            Box(
                Modifier.size(50.dp).offset(x = (-5).dp, y = 2.dp).rotate(-9f)
                    .background(Color(0xFF153D28), tile), contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (kind == "clip") Icons.Rounded.PlayArrow else Icons.Rounded.Landscape,
                    null, Modifier.size(34.dp), tint = Color.White,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            when (kind) {
                "clip" -> "Choose a video"
                "story" -> "Add a photo or video"
                else -> "Add photos or videos"
            }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (kind == "post") "Up to 10 files · 100 MiB each" else "One file · Up to 100 MiB",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun Attachments(
    items: List<Media>, index: Int, enabled: Boolean,
    onSelect: (Int) -> Unit, onChange: (List<Media>, Int) -> Unit,
) {
    val selected = items[index]
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var editing by rememberSaveable(selected.url) { mutableStateOf(false) }
    if (editing && !selected.video) {
        PhotoEditor(selected, dismiss = { editing = false }) { edited ->
            editing = false
            onChange(items.toMutableList().apply { set(index, edited) }, index)
        }
    }
    Box(
        Modifier.fillMaxWidth().height(256.dp).clip(RoundedCornerShape(20.dp)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (selected.video) {
            val playback = remember(selected.url) { Playback() }
            var playing by remember(selected.url) { mutableStateOf(true) }
            var muted by remember { mutableStateOf(true) }
            Video(selected, playback, enabled && playing, muted, crop = false, modifier = Modifier.fillMaxSize())
            PlayerButton(
                if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (playing) "Pause video" else "Play video", Modifier.align(Alignment.BottomStart),
            ) { playing = !playing }
            MuteButton(muted, Modifier.align(Alignment.BottomEnd)) { muted = !muted }
        } else {
            Photo(selected, "Selected photo", Modifier.fillMaxSize(), crop = false)
            if (enabled) TextButton(
                onClick = { focus.clearFocus(); editing = true },
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                colors = ButtonDefaults.textButtonColors(containerColor = PlayerChip, contentColor = Color.White),
            ) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Edit photo")
            }
        }
        if (enabled) PlayerButton(Icons.Rounded.Close, "Remove attachment", Modifier.align(Alignment.TopEnd)) {
            val list = items.toMutableList().apply { removeAt(index) }
            onChange(list, index.coerceAtMost(list.lastIndex).coerceAtLeast(0))
        }
    }
    if (items.size <= 1) return
    val scroll = rememberLazyListState()
    LaunchedEffect(index) { scroll.animateScrollToItem(index) }
    LazyRow(state = scroll, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(items, key = { _, media -> media.url }) { i, media ->
            val shape = RoundedCornerShape(12.dp)
            Box(
                Modifier.size(62.dp).clip(shape)
                    .selectable(index == i, enabled = enabled, role = Role.Button) { onSelect(i) }
                    .semantics { contentDescription = "Attachment ${i + 1}" }
                    .border(2.dp, if (i == index) colors.primary else Color.Transparent, shape)
                    .padding(4.dp).clip(RoundedCornerShape(8.dp)),
            ) {
                if (media.video) VideoCover(media, Modifier.fillMaxSize())
                else Photo(media, "Photo ${i + 1}", Modifier.fillMaxSize())
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Item ${index + 1} of ${items.size}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        for (step in listOf(-1, 1)) {
            val target = index + step
            IconButton(
                enabled = enabled && target in items.indices,
                onClick = {
                    val reordered = items.toMutableList().apply { add(target, removeAt(index)) }
                    onChange(reordered, target)
                },
            ) {
                Icon(
                    if (step < 0) Icons.AutoMirrored.Rounded.ArrowBack else Icons.AutoMirrored.Rounded.ArrowForward,
                    if (step < 0) "Move earlier" else "Move later",
                )
            }
        }
    }
}
