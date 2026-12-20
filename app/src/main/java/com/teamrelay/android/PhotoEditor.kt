package com.teamrelay.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as NativeCanvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private enum class Look(val saturation: Float, val red: Float = 0f, val blue: Float = 0f) {
    Original(1f), Vivid(1.38f), Amber(.95f, 15f, -12f), Arctic(.86f, -10f, 14f), Mono(0f);

    fun paint() = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        val matrix = ColorMatrix().apply { setSaturation(saturation) }
        matrix.array[4] = red
        matrix.array[14] = blue
        colorFilter = ColorMatrixColorFilter(matrix)
    }
}

private val crops = listOf("Full" to 0f, "1:1" to 1f, "4:5" to .8f, "16:9" to 16f / 9f)

/** Work in the rotated photo's coordinates. Preview and JPEG share this exact crop. */
private class Frame(val source: Bitmap, val turns: Int, ratio: Float) {
    private val w = (if (turns % 2 == 0) source.width else source.height).toFloat()
    private val h = (if (turns % 2 == 0) source.height else source.width).toFloat()
    val width = if (ratio == 0f) w else minOf(w, h * ratio)
    val height = if (ratio == 0f) h else minOf(h, w / ratio)
    val extraX = w - width
    val extraY = h - height
    private val bounds = RectF(-source.width / 2f, -source.height / 2f, source.width / 2f, source.height / 2f)

    fun draw(canvas: NativeCanvas, targetWidth: Float, targetHeight: Float, paint: Paint, x: Float, y: Float) {
        canvas.save()
        canvas.clipRect(0f, 0f, targetWidth, targetHeight)
        canvas.drawColor(android.graphics.Color.WHITE)
        canvas.scale(targetWidth / width, targetHeight / height)
        canvas.translate((width + extraX * x) / 2f, (height + extraY * y) / 2f)
        canvas.rotate(90f * turns)
        canvas.drawBitmap(source, null, bounds, paint)
        canvas.restore()
    }

    suspend fun save(context: Context, look: Look, x: Float, y: Float) = withContext(Dispatchers.IO) {
        val scale = minOf(1f, 2048f / maxOf(width, height))
        val output = Bitmap.createBitmap((width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val folder = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File.createTempFile("edited", ".jpg", folder)
        try {
            draw(NativeCanvas(output), output.width.toFloat(), output.height.toFloat(), look.paint(), x, y)
            file.outputStream().use { check(output.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
            Media(FileProvider.getUriForFile(context, context.packageName + ".camera", file).toString())
        } catch (failure: Exception) {
            file.delete()
            throw failure
        } finally { output.recycle() }
    }
}

@Composable
internal fun PhotoEditor(item: Media, dismiss: () -> Unit, applyEdit: (Media) -> Unit) {
    val context = LocalContext.current
    val loader = LocalRelayImages.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var turns by rememberSaveable { mutableIntStateOf(0) }
    var crop by rememberSaveable { mutableIntStateOf(0) }
    var look by rememberSaveable { mutableStateOf(Look.Original) }
    var x by rememberSaveable(crop, turns) { mutableFloatStateOf(0f) }
    var y by rememberSaveable(crop, turns) { mutableFloatStateOf(0f) }
    LaunchedEffect(item.url) {
        // Coil decodes EXIF orientation before user rotation. A software bitmap can be exported to Canvas.
        val request = ImageRequest.Builder(context).data(item.url).size(2048).scale(Scale.FIT)
            .memoryCachePolicy(CachePolicy.DISABLED).allowHardware(false).build()
        val result = loader.execute(request) as? SuccessResult
        source = (result?.drawable as? BitmapDrawable)?.bitmap
        failed = source == null
    }
    val frame = remember(source, turns, crop) { source?.let { Frame(it, turns, crops[crop].second) } }
    val paint = remember(look) { look.paint() }
    val modified = turns != 0 || crop != 0 || look != Look.Original

    Dialog(onDismissRequest = { if (!saving) dismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().heightIn(min = 62.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = dismiss, enabled = !saving) { Icon(Icons.Rounded.Close, "Cancel photo edits") }
                    Spacer(Modifier.weight(1f))
                    TextButton(enabled = modified && !saving, onClick = {
                        crop = 0
                        turns = 0
                        look = Look.Original
                        failed = false
                    }) { Text("Reset") }
                    Button(enabled = frame != null && modified && !saving, onClick = {
                        if (frame == null || saving) return@Button
                        saving = true
                        failed = false
                        scope.launch {
                            try {
                                applyEdit(frame.save(context, look, x, y))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                failed = true
                            } finally { saving = false }
                        }
                    }) { Text(if (saving) "Saving…" else "Apply") }
                }
                if (failed) Text(
                    if (frame == null) "Couldn’t open this photo." else "Couldn’t save the edit. Try again.",
                    color = MaterialTheme.colorScheme.error,
                )
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    if (frame != null) {
                        Canvas(
                            Modifier.aspectRatio(frame.width / frame.height)
                                .pointerInput(frame, saving) {
                                    if (saving) return@pointerInput
                                    detectDragGestures { change, drag ->
                                        change.consume()
                                        if (frame.extraX > .5f) x = (x + drag.x * 2 * frame.width /
                                            (size.width * frame.extraX)).coerceIn(-1f, 1f)
                                        if (frame.extraY > .5f) y = (y + drag.y * 2 * frame.height /
                                            (size.height * frame.extraY)).coerceIn(-1f, 1f)
                                    }
                                },
                        ) { frame.draw(drawContext.canvas.nativeCanvas, size.width, size.height, paint, x, y) }
                    } else if (!failed) CircularProgressIndicator()
                }
                if (frame != null) {
                    if (frame.extraX > .5f || frame.extraY > .5f) Text(
                        "Drag to reframe", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(enabled = !saving, onClick = { turns = (turns + 1) % 4 }) {
                            Icon(Icons.AutoMirrored.Rounded.RotateRight, "Rotate clockwise")
                        }
                        crops.forEachIndexed { i, (label, _) ->
                            FilterChip(crop == i, { crop = i }, { Text(label) }, enabled = !saving)
                        }
                    }
                    val thumbnail = remember(frame) { Frame(frame.source, turns, 1f) }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Look.entries.forEach { style ->
                            val thumbPaint = remember(style) { style.paint() }
                            val shape = RoundedCornerShape(12.dp)
                            Column(
                                Modifier.clip(shape).selectable(look == style, enabled = !saving, role = Role.RadioButton) {
                                    look = style
                                }, horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Canvas(Modifier.size(60.dp)
                                    .border(2.dp, if (look == style) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                                    .padding(4.dp).clip(RoundedCornerShape(8.dp))) {
                                    thumbnail.draw(drawContext.canvas.nativeCanvas, size.width, size.height, thumbPaint, 0f, 0f)
                                }
                                Text(style.name, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
