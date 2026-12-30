package com.rl.fastgallery

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.RotateLeft
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class EditorTool(val title: String) {
    CROP("Обрезка"),
    ROTATE("Поворот"),
    BRUSH("Кисть"),
    MOSAIC("Блюр")
}

private enum class CropRatio(val title: String, val ratio: Float?) {
    FREE("Своб.", null),
    R1_1("1:1", 1f),
    R4_3("4:3", 4f / 3f),
    R3_4("3:4", 3f / 4f),
    R16_9("16:9", 16f / 9f),
    R9_16("9:16", 9f / 16f)
}

private data class EditorStroke(
    val points: List<Pair<Float, Float>>, // normalized [0..1] in transformed bitmap
    val colorArgb: Int,
    val widthNorm: Float,
    val isMosaic: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    media: GalleryMedia,
    vm: GalleryViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember { mutableStateOf(false) }

    var activeTool by remember { mutableStateOf(EditorTool.CROP) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var flipV by remember { mutableStateOf(false) }

    // Normalized crop rect in transformed image coordinates
    var cropLeft by remember { mutableFloatStateOf(0f) }
    var cropTop by remember { mutableFloatStateOf(0f) }
    var cropRight by remember { mutableFloatStateOf(1f) }
    var cropBottom by remember { mutableFloatStateOf(1f) }
    var cropRatio by remember { mutableStateOf(CropRatio.FREE) }

    // Brush / Mosaic state
    val brushPalette = listOf(Color(0xFFEF4444), Color(0xFF38BDF8), Color(0xFFFACC15), Color(0xFF10B981), Color.White, Color.Black)
    var brushColor by remember { mutableStateOf(brushPalette.first()) }
    var brushWidthNorm by remember { mutableFloatStateOf(0.025f) }
    val strokes = remember { mutableStateListOf<EditorStroke>() }
    val redoStrokes = remember { mutableStateListOf<EditorStroke>() }
    var activeStrokePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }

    var showSaveDialog by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(media.uri) {
        val loaded = withContext(Dispatchers.IO) {
            FileOps.decodeBitmapWithExif(context, media.uri, maxSide = 2048)
        }
        if (loaded == null) loadFailed = true else sourceBitmap = loaded
    }

    val transformedBitmap = remember(sourceBitmap, rotationDeg, flipH, flipV) {
        val src = sourceBitmap ?: return@remember null
        if (rotationDeg == 0 && !flipH && !flipV) src
        else {
            val m = Matrix()
            m.postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f)
            m.postRotate(rotationDeg.toFloat())
            runCatching {
                Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            }.getOrDefault(src)
        }
    }

    val mosaicBitmap = remember(transformedBitmap) {
        transformedBitmap?.let { createPixelatedBitmap(it, max(14, min(it.width, it.height) / 42)) }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { sourceBitmap?.recycle() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .navigationBarsPadding()
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color(0xFF0A0A0D),
                titleContentColor = Color.White,
                navigationIconContentColor = Color.White,
                actionIconContentColor = Color.White
            ),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад")
                }
            },
            title = { Text("Редактор", fontWeight = FontWeight.SemiBold) },
            actions = {
                IconButton(
                    enabled = strokes.isNotEmpty(),
                    onClick = {
                        if (strokes.isNotEmpty()) {
                            redoStrokes.add(strokes.removeAt(strokes.lastIndex))
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Undo, "Отменить штрих")
                }
                IconButton(
                    enabled = redoStrokes.isNotEmpty(),
                    onClick = {
                        if (redoStrokes.isNotEmpty()) {
                            strokes.add(redoStrokes.removeAt(redoStrokes.lastIndex))
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Redo, "Повторить штрих")
                }
                IconButton(
                    enabled = transformedBitmap != null && !isSaving,
                    onClick = { showSaveDialog = true }
                ) {
                    Icon(Icons.Rounded.Save, "Сохранить")
                }
            }
        )

        // Main Canvas Preview
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                loadFailed -> {
                    Text("Не удалось открыть изображение для редактирования", color = Color.White)
                }
                transformedBitmap == null -> {
                    CircularProgressIndicator(color = Color.White)
                }
                else -> {
                    val bmp = transformedBitmap
                    val containerW = with(density) { maxWidth.toPx() }
                    val containerH = with(density) { maxHeight.toPx() }
                    val fitScale = min(containerW / bmp.width.toFloat(), containerH / bmp.height.toFloat())
                    val drawW = bmp.width * fitScale
                    val drawH = bmp.height * fitScale
                    val leftOff = (containerW - drawW) / 2f
                    val topOff = (containerH - drawH) / 2f

                    val imgBitmap = remember(bmp) { bmp.asImageBitmap() }
                    var dragHandle by remember { mutableIntStateOf(-1) } // 0=TL,1=TR,2=BL,3=BR,4=move

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(activeTool, bmp, cropLeft, cropTop, cropRight, cropBottom, brushColor, brushWidthNorm) {
                                if (activeTool == EditorTool.BRUSH || activeTool == EditorTool.MOSAIC) {
                                    detectDragGestures(
                                        onDragStart = { pos ->
                                            val nx = ((pos.x - leftOff) / drawW).coerceIn(0f, 1f)
                                            val ny = ((pos.y - topOff) / drawH).coerceIn(0f, 1f)
                                            activeStrokePoints = listOf(nx to ny)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val nx = ((change.position.x - leftOff) / drawW).coerceIn(0f, 1f)
                                            val ny = ((change.position.y - topOff) / drawH).coerceIn(0f, 1f)
                                            activeStrokePoints = activeStrokePoints + (nx to ny)
                                        },
                                        onDragEnd = {
                                            if (activeStrokePoints.size >= 2) {
                                                strokes.add(
                                                    EditorStroke(
                                                        points = activeStrokePoints,
                                                        colorArgb = brushColor.toArgb(),
                                                        widthNorm = brushWidthNorm,
                                                        isMosaic = (activeTool == EditorTool.MOSAIC)
                                                    )
                                                )
                                                redoStrokes.clear()
                                            }
                                            activeStrokePoints = emptyList()
                                        }
                                    )
                                } else if (activeTool == EditorTool.CROP) {
                                    detectDragGestures(
                                        onDragStart = { pos ->
                                            val l = leftOff + cropLeft * drawW
                                            val t = topOff + cropTop * drawH
                                            val r = leftOff + cropRight * drawW
                                            val b = topOff + cropBottom * drawH
                                            val tol = 56f
                                            dragHandle = when {
                                                abs(pos.x - l) < tol && abs(pos.y - t) < tol -> 0
                                                abs(pos.x - r) < tol && abs(pos.y - t) < tol -> 1
                                                abs(pos.x - l) < tol && abs(pos.y - b) < tol -> 2
                                                abs(pos.x - r) < tol && abs(pos.y - b) < tol -> 3
                                                pos.x in l..r && pos.y in t..b -> 4
                                                else -> -1
                                            }
                                        },
                                        onDrag = { change, drag ->
                                            change.consume()
                                            val dx = drag.x / drawW
                                            val dy = drag.y / drawH
                                            val minSpan = 0.12f
                                            when (dragHandle) {
                                                0 -> {
                                                    cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - minSpan)
                                                    cropTop = (cropTop + dy).coerceIn(0f, cropBottom - minSpan)
                                                }
                                                1 -> {
                                                    cropRight = (cropRight + dx).coerceIn(cropLeft + minSpan, 1f)
                                                    cropTop = (cropTop + dy).coerceIn(0f, cropBottom - minSpan)
                                                }
                                                2 -> {
                                                    cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - minSpan)
                                                    cropBottom = (cropBottom + dy).coerceIn(cropTop + minSpan, 1f)
                                                }
                                                3 -> {
                                                    cropRight = (cropRight + dx).coerceIn(cropLeft + minSpan, 1f)
                                                    cropBottom = (cropBottom + dy).coerceIn(cropTop + minSpan, 1f)
                                                }
                                                4 -> {
                                                    val w = cropRight - cropLeft
                                                    val h = cropBottom - cropTop
                                                    val nl = (cropLeft + dx).coerceIn(0f, 1f - w)
                                                    val nt = (cropTop + dy).coerceIn(0f, 1f - h)
                                                    cropLeft = nl
                                                    cropTop = nt
                                                    cropRight = nl + w
                                                    cropBottom = nt + h
                                                }
                                            }
                                        },
                                        onDragEnd = { dragHandle = -1 }
                                    )
                                }
                            }
                    ) {
                        Image(
                            bitmap = imgBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Render strokes & crop overlay in matching coordinates
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val allStrokes = strokes.toList() + if (activeStrokePoints.size >= 2) {
                                listOf(
                                    EditorStroke(
                                        activeStrokePoints,
                                        brushColor.toArgb(),
                                        brushWidthNorm,
                                        activeTool == EditorTool.MOSAIC
                                    )
                                )
                            } else emptyList()

                            allStrokes.forEach { st ->
                                val path = androidx.compose.ui.graphics.Path()
                                st.points.forEachIndexed { i, (nx, ny) ->
                                    val px = leftOff + nx * drawW
                                    val py = topOff + ny * drawH
                                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                                }
                                drawPath(
                                    path = path,
                                    color = if (st.isMosaic) Color(0xAA94A3B8) else Color(st.colorArgb),
                                    style = Stroke(
                                        width = st.widthNorm * drawW,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }

                            if (activeTool == EditorTool.CROP) {
                                val cl = leftOff + cropLeft * drawW
                                val ct = topOff + cropTop * drawH
                                val cr = leftOff + cropRight * drawW
                                val cb = topOff + cropBottom * drawH
                                val dim = Color.Black.copy(alpha = 0.58f)

                                drawRect(dim, Offset(leftOff, topOff), Size(drawW, ct - topOff))
                                drawRect(dim, Offset(leftOff, cb), Size(drawW, topOff + drawH - cb))
                                drawRect(dim, Offset(leftOff, ct), Size(cl - leftOff, cb - ct))
                                drawRect(dim, Offset(cr, ct), Size(leftOff + drawW - cr, cb - ct))

                                drawRect(
                                    color = Color.White,
                                    topLeft = Offset(cl, ct),
                                    size = Size(cr - cl, cb - ct),
                                    style = Stroke(width = 3f)
                                )

                                // Rule of thirds grid lines
                                val cw = cr - cl
                                val ch = cb - ct
                                for (k in 1..2) {
                                    drawLine(
                                        Color.White.copy(alpha = 0.45f),
                                        Offset(cl + cw * k / 3f, ct),
                                        Offset(cl + cw * k / 3f, cb),
                                        strokeWidth = 1.5f
                                    )
                                    drawLine(
                                        Color.White.copy(alpha = 0.45f),
                                        Offset(cl, ct + ch * k / 3f),
                                        Offset(cr, ct + ch * k / 3f),
                                        strokeWidth = 1.5f
                                    )
                                }

                                // Corner handles
                                listOf(Offset(cl, ct), Offset(cr, ct), Offset(cl, cb), Offset(cr, cb)).forEach { pt ->
                                    drawCircle(Color.White, radius = 12f, center = pt)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Tool Sub-Controls Bar
        Surface(color = Color(0xFF111116), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                when (activeTool) {
                    EditorTool.CROP -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CropRatio.entries.forEach { preset ->
                                FilterChip(
                                    selected = cropRatio == preset,
                                    onClick = {
                                        cropRatio = preset
                                        val bmp = transformedBitmap
                                        if (preset.ratio == null || bmp == null) {
                                            cropLeft = 0f; cropTop = 0f; cropRight = 1f; cropBottom = 1f
                                        } else {
                                            val imgRatio = bmp.width.toFloat() / bmp.height.toFloat()
                                            val target = preset.ratio
                                            if (imgRatio > target) {
                                                val w = target / imgRatio
                                                cropLeft = (1f - w) / 2f
                                                cropRight = cropLeft + w
                                                cropTop = 0f
                                                cropBottom = 1f
                                            } else {
                                                val h = imgRatio / target
                                                cropTop = (1f - h) / 2f
                                                cropBottom = cropTop + h
                                                cropLeft = 0f
                                                cropRight = 1f
                                            }
                                        }
                                    },
                                    label = { Text(preset.title) }
                                )
                            }
                        }
                    }
                    EditorTool.ROTATE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            TextButton(onClick = { rotationDeg = (rotationDeg + 270) % 360 }) {
                                Icon(Icons.Rounded.RotateLeft, null, tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text("-90°", color = Color.White)
                            }
                            TextButton(onClick = { rotationDeg = (rotationDeg + 90) % 360 }) {
                                Icon(Icons.Rounded.RotateRight, null, tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text("+90°", color = Color.White)
                            }
                            TextButton(onClick = { flipH = !flipH }) {
                                Icon(Icons.Rounded.Flip, null, tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text("Гориз.", color = Color.White)
                            }
                            TextButton(onClick = { flipV = !flipV }) {
                                Icon(Icons.Rounded.Flip, null, tint = Color.White, modifier = Modifier.rotate(90f))
                                Spacer(Modifier.width(4.dp))
                                Text("Верт.", color = Color.White)
                            }
                        }
                    }
                    EditorTool.BRUSH, EditorTool.MOSAIC -> {
                        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                            if (activeTool == EditorTool.BRUSH) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    brushPalette.forEach { c ->
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(c)
                                                .border(
                                                    width = if (brushColor == c) 3.dp else 1.dp,
                                                    color = if (brushColor == c) Color(0xFF38BDF8) else Color.Gray,
                                                    shape = CircleShape
                                                )
                                                .clickable { brushColor = c }
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    "Закрасьте область — при сохранении наложится пиксельная мозаика",
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 11.sp
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Толщина", color = Color.White, fontSize = 12.sp)
                                Slider(
                                    value = brushWidthNorm,
                                    onValueChange = { brushWidthNorm = it },
                                    valueRange = 0.01f..0.08f,
                                    modifier = Modifier.weight(1f).padding(start = 10.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    ToolTabItem(Icons.Rounded.Crop, EditorTool.CROP.title, activeTool == EditorTool.CROP) {
                        activeTool = EditorTool.CROP
                    }
                    ToolTabItem(Icons.Rounded.RotateRight, EditorTool.ROTATE.title, activeTool == EditorTool.ROTATE) {
                        activeTool = EditorTool.ROTATE
                    }
                    ToolTabItem(Icons.Rounded.Brush, EditorTool.BRUSH.title, activeTool == EditorTool.BRUSH) {
                        activeTool = EditorTool.BRUSH
                    }
                    ToolTabItem(Icons.Rounded.BlurOn, EditorTool.MOSAIC.title, activeTool == EditorTool.MOSAIC) {
                        activeTool = EditorTool.MOSAIC
                    }
                }
            }
        }
    }

    if (showSaveDialog && transformedBitmap != null) {
        SaveEditedDialog(
            baseBitmap = transformedBitmap,
            mosaicBitmap = mosaicBitmap,
            strokes = strokes.toList(),
            cropRectNorm = RectF(cropLeft, cropTop, cropRight, cropBottom),
            originalItem = media,
            onDismiss = { showSaveDialog = false },
            onSave = { format, quality, maxSide, overwrite ->
                showSaveDialog = false
                isSaving = true
                scope.launch {
                    val outBmp = withContext(Dispatchers.Default) {
                        renderFinalBitmap(
                            transformedBitmap,
                            mosaicBitmap,
                            strokes.toList(),
                            RectF(cropLeft, cropTop, cropRight, cropBottom),
                            maxSide
                        )
                    }
                    val savedFile = FileOps.saveEditedBitmap(context, outBmp, media, format, quality, overwrite)
                    if (outBmp !== transformedBitmap) outBmp.recycle()
                    isSaving = false
                    if (savedFile != null) {
                        vm.refreshMedia()
                        vm.showMessage("Сохранено: ${savedFile.name} (${formatBytes(savedFile.length())})")
                        onBack()
                    } else {
                        vm.showMessage("Не удалось сохранить файл")
                    }
                }
            }
        )
    }
}

@Composable
private fun ToolTabItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color = if (selected) Color(0xFF38BDF8) else Color.White.copy(alpha = 0.7f)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = color, modifier = Modifier.size(22.dp))
        Text(label, color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun SaveEditedDialog(
    baseBitmap: Bitmap,
    mosaicBitmap: Bitmap?,
    strokes: List<EditorStroke>,
    cropRectNorm: RectF,
    originalItem: GalleryMedia,
    onDismiss: () -> Unit,
    onSave: (format: String, quality: Int, maxSide: Int, overwrite: Boolean) -> Unit
) {
    var format by remember { mutableStateOf("JPG") }
    var quality by remember { mutableIntStateOf(90) }
    var maxSide by remember { mutableIntStateOf(0) }
    var overwrite by remember { mutableStateOf(false) }
    var estimatedSize by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(format, quality, maxSide) {
        estimatedSize = withContext(Dispatchers.Default) {
            val preview = renderFinalBitmap(baseBitmap, mosaicBitmap, strokes, cropRectNorm, maxSide)
            val bytes = FileOps.estimateCompressedBytes(preview, format, quality)
            if (preview !== baseBitmap) preview.recycle()
            bytes
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранение и сжатие") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Формат", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("JPG", "WEBP", "PNG").forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { format = fmt },
                            label = { Text(fmt) }
                        )
                    }
                }
                if (format != "PNG") {
                    Text("Качество: $quality%", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = quality.toFloat(),
                        onValueChange = { quality = it.toInt() },
                        valueRange = 30f..100f
                    )
                }
                Text("Макс. размер стороны", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "Ориг.", 1920 to "1920", 1280 to "1280", 800 to "800").forEach { (sz, lbl) ->
                        FilterChip(
                            selected = maxSide == sz,
                            onClick = { maxSide = sz },
                            label = { Text(lbl) }
                        )
                    }
                }
                estimatedSize?.let {
                    Text(
                        "Ориентировочный размер: ~${formatBytes(it.toLong())}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (originalItem.path.isNotBlank() && originalItem.extension.equals(format, true)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Перезаписать оригинал", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = overwrite, onCheckedChange = { overwrite = it })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(format, quality, maxSide, overwrite) }) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

private fun createPixelatedBitmap(src: Bitmap, blockSize: Int): Bitmap {
    val smallW = (src.width / blockSize).coerceAtLeast(1)
    val smallH = (src.height / blockSize).coerceAtLeast(1)
    val tiny = Bitmap.createScaledBitmap(src, smallW, smallH, false)
    val pixelated = Bitmap.createScaledBitmap(tiny, src.width, src.height, false)
    if (tiny !== pixelated && tiny !== src) tiny.recycle()
    return pixelated
}

private fun renderFinalBitmap(
    base: Bitmap,
    mosaic: Bitmap?,
    strokes: List<EditorStroke>,
    cropNorm: RectF,
    maxSide: Int
): Bitmap {
    val work = base.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(work)

    strokes.forEach { st ->
        if (st.points.size < 2) return@forEach
        val path = Path()
        st.points.forEachIndexed { i, (nx, ny) ->
            val x = nx * work.width
            val y = ny * work.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = st.widthNorm * work.width
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            if (st.isMosaic && mosaic != null) {
                shader = BitmapShader(mosaic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            } else {
                color = st.colorArgb
            }
        }
        canvas.drawPath(path, paint)
    }

    val cl = (cropNorm.left.coerceIn(0f, 0.99f) * work.width).toInt()
    val ct = (cropNorm.top.coerceIn(0f, 0.99f) * work.height).toInt()
    val cr = (cropNorm.right.coerceIn(cropNorm.left + 0.01f, 1f) * work.width).toInt()
    val cb = (cropNorm.bottom.coerceIn(cropNorm.top + 0.01f, 1f) * work.height).toInt()
    val cw = (cr - cl).coerceAtLeast(1)
    val ch = (cb - ct).coerceAtLeast(1)

    val cropped = if (cl == 0 && ct == 0 && cw == work.width && ch == work.height) work
    else {
        val c = Bitmap.createBitmap(work, cl, ct, cw, ch)
        work.recycle()
        c
    }

    if (maxSide > 0 && max(cropped.width, cropped.height) > maxSide) {
        val factor = maxSide.toFloat() / max(cropped.width, cropped.height).toFloat()
        val resized = Bitmap.createScaledBitmap(
            cropped,
            (cropped.width * factor).toInt().coerceAtLeast(1),
            (cropped.height * factor).toInt().coerceAtLeast(1),
            true
        )
        if (resized !== cropped) cropped.recycle()
        return resized
    }
    return cropped
}
