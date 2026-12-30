package com.rl.fastgallery

import android.app.WallpaperManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun ViewerScreen(
    items: List<GalleryMedia>,
    initialIndex: Int,
    isFromVault: Boolean,
    externalUriMode: Boolean,
    state: GalleryUiState,
    vm: GalleryViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val safeInitial = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { items.size })

    var chromeVisible by remember { mutableStateOf(true) }
    var currentPageZoomed by remember { mutableStateOf(false) }
    var dismissOffsetY by remember { mutableFloatStateOf(0f) }
    var isSlideshow by remember { mutableStateOf(false) }

    var showMoreMenu by remember { mutableStateOf(false) }
    var exifMeta by remember { mutableStateOf<ExifMetadata?>(null) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showCopyDialog by remember { mutableStateOf(false) }
    var showWallpaperDialog by remember { mutableStateOf(false) }

    val currentItem = items.getOrNull(pagerState.currentPage) ?: items.first()
    val isFav = currentItem.mediaKey in state.favorites

    LaunchedEffect(pagerState.currentPage) {
        currentPageZoomed = false
        dismissOffsetY = 0f
    }

    LaunchedEffect(isSlideshow, pagerState.currentPage) {
        if (isSlideshow && items.size > 1) {
            delay(state.settings.slideshowIntervalSec * 1000L)
            val next = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(next)
        }
    }

    val bgAlpha = (1f - (abs(dismissOffsetY) / 700f)).coerceIn(0.25f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = bgAlpha))
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !currentPageZoomed && !isSlideshow,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = dismissOffsetY
                }
        ) { page ->
            val media = items[page]
            if (media.isVideo) {
                VideoPlayerComposable(
                    uri = media.uri,
                    isActivePage = (page == pagerState.currentPage),
                    defaultLoop = state.settings.videoAutoLoop,
                    defaultMuted = state.settings.videoRememberMute,
                    controlsVisible = chromeVisible,
                    onToggleChrome = {
                        isSlideshow = false
                        chromeVisible = !chromeVisible
                    }
                )
            } else {
                ZoomablePhotoPage(
                    media = media,
                    isActive = (page == pagerState.currentPage),
                    onTap = {
                        isSlideshow = false
                        chromeVisible = !chromeVisible
                    },
                    onZoomChanged = { zoomed ->
                        if (page == pagerState.currentPage) currentPageZoomed = zoomed
                    },
                    onVerticalSwipeDelta = { dy ->
                        dismissOffsetY = dy.coerceAtLeast(-80f)
                    },
                    onVerticalSwipeEnd = {
                        if (dismissOffsetY > 190f) {
                            onBack()
                        } else {
                            dismissOffsetY = 0f
                        }
                    }
                )
            }
        }

        // Top Bar
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent))
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад", tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentItem.name,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatFullDate(currentItem.sortTimestampMs)} · ${pagerState.currentPage + 1}/${items.size}",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = {
                        scope.launch {
                            exifMeta = FileOps.readExifMetadata(context, currentItem)
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = "Инфо EXIF", tint = Color.White)
                }
                if (!isFromVault && !externalUriMode) {
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Ещё", tint = Color.White)
                        }
                        DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.LocalOffer, null) },
                                text = { Text("Теги / коллекции") },
                                onClick = { showMoreMenu = false; showTagDialog = true }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.EditNote, null) },
                                text = { Text("Переименовать") },
                                onClick = { showMoreMenu = false; showRenameDialog = true }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.DriveFileMove, null) },
                                text = { Text("Переместить в папку") },
                                onClick = { showMoreMenu = false; showMoveDialog = true }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                text = { Text("Скопировать в папку") },
                                onClick = { showMoreMenu = false; showCopyDialog = true }
                            )
                            if (!currentItem.isVideo) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Wallpaper, null) },
                                    text = { Text("Установить обои") },
                                    onClick = { showMoreMenu = false; showWallpaperDialog = true }
                                )
                            }
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(if (isSlideshow) Icons.Rounded.Stop else Icons.Rounded.Slideshow, null)
                                },
                                text = { Text(if (isSlideshow) "Остановить слайд-шоу" else "Слайд-шоу") },
                                onClick = {
                                    showMoreMenu = false
                                    isSlideshow = !isSlideshow
                                    if (isSlideshow) chromeVisible = false
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                                text = { Text("Скрыть в сейф") },
                                onClick = {
                                    showMoreMenu = false
                                    vm.moveItemsToVault(listOf(currentItem))
                                    onBack()
                                }
                            )
                        }
                    }
                }
            }
        }

        // Bottom Action Bar
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                    )
                    .navigationBarsPadding()
                    .padding(vertical = 8.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerBtn(Icons.Rounded.Share, "Отпр.") {
                    FileOps.shareMedia(context, listOf(currentItem))
                }
                if (!isFromVault && !externalUriMode) {
                    ViewerBtn(
                        if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        "Избр.",
                        tint = if (isFav) Color(0xFFF43F5E) else Color.White
                    ) {
                        vm.toggleFavorite(currentItem.mediaKey)
                    }
                }
                if (!currentItem.isVideo && !isFromVault) {
                    ViewerBtn(Icons.Rounded.Edit, "Изм.") {
                        vm.pushScreen(AppScreen.Editor(currentItem))
                    }
                }
                if (!currentItem.isVideo && externalUriMode) {
                    ViewerBtn(Icons.Rounded.Wallpaper, "Обои") {
                        showWallpaperDialog = true
                    }
                }
                if (!isFromVault && !externalUriMode) {
                    ViewerBtn(Icons.Rounded.Delete, "Удалить", tint = Color(0xFFF87171)) {
                        showDeleteDialog = true
                    }
                }
            }
        }
    }

    exifMeta?.let { meta ->
        ExifInfoSheet(meta = meta, onDismiss = { exifMeta = null })
    }

    if (showDeleteDialog) {
        val toTrash = state.settings.deleteToTrash
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(if (toTrash) "В корзину?" else "Удалить навсегда?") },
            text = { Text(currentItem.name) },
            confirmButton = {
                Button(onClick = {
                    vm.deleteMediaItems(listOf(currentItem))
                    showDeleteDialog = false
                    onBack()
                }) {
                    Text(if (toTrash) "В корзину" else "Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Отмена") }
            }
        )
    }

    if (showRenameDialog) {
        RenameDialog(
            initialName = currentItem.name,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newName ->
                vm.renameItem(currentItem, newName)
                showRenameDialog = false
            }
        )
    }

    if (showTagDialog) {
        TagPickerDialog(
            allTags = state.tags,
            initialSelectedIds = state.tagAssignments[currentItem.mediaKey] ?: emptySet(),
            onCreateTag = { n, c -> vm.createTag(n, c) },
            onDismiss = { showTagDialog = false },
            onConfirm = { ids ->
                vm.applyTagsToMedia(listOf(currentItem.mediaKey), ids, addOnly = false)
                showTagDialog = false
            }
        )
    }

    if (showMoveDialog || showCopyDialog) {
        val isMove = showMoveDialog
        val folders = remember(state.allMedia) { vm.repo.getMediaFoldersForPicker(state.allMedia) }
        FolderPickerDialog(
            title = if (isMove) "Переместить" else "Скопировать",
            folders = folders,
            onDismiss = { showMoveDialog = false; showCopyDialog = false },
            onPick = { path ->
                vm.moveOrCopyItems(listOf(currentItem), path, move = isMove)
                showMoveDialog = false
                showCopyDialog = false
                if (isMove) onBack()
            }
        )
    }

    if (showWallpaperDialog) {
        AlertDialog(
            onDismissRequest = { showWallpaperDialog = false },
            title = { Text("Установить обои") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WallpaperOptionRow("Рабочий стол") {
                        scope.launch {
                            val ok = FileOps.setWallpaper(context, currentItem.uri, WallpaperManager.FLAG_SYSTEM)
                            vm.showMessage(if (ok) "Обои установлены" else "Не удалось установить обои")
                        }
                        showWallpaperDialog = false
                    }
                    WallpaperOptionRow("Экран блокировки") {
                        scope.launch {
                            val ok = FileOps.setWallpaper(context, currentItem.uri, WallpaperManager.FLAG_LOCK)
                            vm.showMessage(if (ok) "Экран блокировки обновлён" else "Не удалось установить обои")
                        }
                        showWallpaperDialog = false
                    }
                    WallpaperOptionRow("Оба экрана") {
                        scope.launch {
                            val ok = FileOps.setWallpaper(
                                context,
                                currentItem.uri,
                                WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                            )
                            vm.showMessage(if (ok) "Обои применены на оба экрана" else "Не удалось установить обои")
                        }
                        showWallpaperDialog = false
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showWallpaperDialog = false }) { Text("Закрыть") }
            }
        )
    }
}

@Composable
private fun WallpaperOptionRow(title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Wallpaper, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(12.dp))
        Text(title, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ViewerBtn(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = tint, fontSize = 11.sp)
    }
}

@Composable
private fun ZoomablePhotoPage(
    media: GalleryMedia,
    isActive: Boolean,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onVerticalSwipeDelta: (Float) -> Unit,
    onVerticalSwipeEnd: () -> Unit
) {
    val context = LocalContext.current
    var scale by remember(media.uri) { mutableFloatStateOf(1f) }
    var offsetX by remember(media.uri) { mutableFloatStateOf(0f) }
    var offsetY by remember(media.uri) { mutableFloatStateOf(0f) }

    LaunchedEffect(isActive) {
        if (!isActive) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        }
    }

    LaunchedEffect(scale) {
        onZoomChanged(scale > 1.02f)
    }

    val request = remember(media.uri) {
        ImageRequest.Builder(context)
            .data(media.uri)
            .crossfade(120)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(media.uri) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            scale = 2.6f
                        }
                    }
                )
            }
            .pointerInput(media.uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var verticalDragTotal = 0f
                    var draggingVertical = false
                    var decidedDirection = false
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.size
                        if (pointerCount >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = newScale
                            if (newScale > 1.02f) {
                                offsetX += panChange.x
                                offsetY += panChange.y
                            } else {
                                offsetX = 0f
                                offsetY = 0f
                            }
                            event.changes.forEach { it.consume() }
                            decidedDirection = true
                        } else if (pointerCount == 1 && scale > 1.02f) {
                            val pan = event.calculatePan()
                            val maxX = (size.width * (scale - 1f)) / 2f
                            val maxY = (size.height * (scale - 1f)) / 2f
                            offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                            event.changes.forEach { it.consume() }
                        } else if (pointerCount == 1 && scale <= 1.02f) {
                            val pan = event.calculatePan()
                            if (!decidedDirection && (abs(pan.x) > 4f || abs(pan.y) > 4f)) {
                                decidedDirection = true
                                draggingVertical = abs(pan.y) > abs(pan.x) * 1.2f
                            }
                            if (draggingVertical) {
                                verticalDragTotal += pan.y
                                onVerticalSwipeDelta(verticalDragTotal)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (draggingVertical) {
                        onVerticalSwipeEnd()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = request,
            contentDescription = media.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                }
        )
    }
}
