package com.rl.fastgallery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private sealed interface GridRowEntry {
    data class Header(val key: String, val title: String, val count: Int) : GridRowEntry
    data class Media(val item: GalleryMedia) : GridRowEntry
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryGridScreen(
    title: String,
    items: List<GalleryMedia>,
    state: GalleryUiState,
    vm: GalleryViewModel,
    isAlbumDetail: Boolean = false,
    isPickerMode: Boolean = false,
    onPickMedia: ((GalleryMedia) -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val settings = state.settings
    val columns = settings.gridColumns.coerceIn(2, 5)
    val thumbSizePx = remember(columns) { (1100 / columns).coerceIn(220, 560) }
    val gridState = rememberLazyGridState()

    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    var showCopyDialog by remember { mutableStateOf(false) }

    val selectedItems = remember(items, state.selectedKeys) {
        items.filter { it.mediaKey in state.selectedKeys }
    }

    val groupedEntries = remember(items, settings.sortOrder) {
        if (settings.sortOrder == SortOrder.DATE_DESC || settings.sortOrder == SortOrder.DATE_ASC) {
            val out = ArrayList<GridRowEntry>(items.size + 32)
            var lastLabel: String? = null
            val counts = mutableMapOf<String, Int>()
            items.forEach { m ->
                val lbl = formatDateHeader(m.sortTimestampMs)
                counts[lbl] = (counts[lbl] ?: 0) + 1
            }
            items.forEach { m ->
                val lbl = formatDateHeader(m.sortTimestampMs)
                if (lbl != lastLabel) {
                    out.add(GridRowEntry.Header("hdr_${lbl}_${m.id}_${m.isVideo}", lbl, counts[lbl] ?: 0))
                    lastLabel = lbl
                }
                out.add(GridRowEntry.Media(m))
            }
            out
        } else {
            items.map { GridRowEntry.Media(it) }
        }
    }

    val scrollMonthLabel by remember(groupedEntries) {
        derivedStateOf {
            val firstIdx = gridState.firstVisibleItemIndex.coerceIn(0, (groupedEntries.size - 1).coerceAtLeast(0))
            val entry = groupedEntries.getOrNull(firstIdx)
            when (entry) {
                is GridRowEntry.Media -> formatMonthHeader(entry.item.sortTimestampMs)
                is GridRowEntry.Header -> entry.title
                null -> ""
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Contextual Selection Top Bar vs Normal Top Bar
        if (state.isSelectionMode) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                navigationIcon = {
                    IconButton(onClick = { vm.clearSelection() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Отменить выбор")
                    }
                },
                title = {
                    Text("Выбрано: ${state.selectedKeys.size}", fontWeight = FontWeight.SemiBold)
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (state.selectedKeys.size == items.size) vm.clearSelection()
                            else vm.selectAll(items)
                        }
                    ) {
                        Icon(
                            if (state.selectedKeys.size == items.size) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                            contentDescription = "Выбрать все"
                        )
                    }
                }
            )
        } else if (state.isSearchActive && !isAlbumDetail) {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = { vm.setSearchActive(false) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                    }
                },
                title = {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = { vm.setSearchQuery(it) },
                        placeholder = { Text("Поиск по имени, папке, формату…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                actions = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { vm.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Очистить")
                        }
                    }
                }
            )
        } else {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                        }
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (isPickerMode) "Выберите файл" else title,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (items.isNotEmpty()) {
                            Text(
                                text = "${items.size} эл.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (!isAlbumDetail) {
                        IconButton(onClick = { vm.setSearchActive(true) }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Поиск")
                        }
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Rounded.Sort, contentDescription = "Сортировка")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            order.title,
                                            fontWeight = if (settings.sortOrder == order) FontWeight.Bold else FontWeight.Normal,
                                            color = if (settings.sortOrder == order) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        vm.updateSettings { it.copy(sortOrder = order) }
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Ещё")
                        }
                        DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.GridView, null) },
                                text = { Text("Колонки: $columns (щипок меняет)") },
                                onClick = {
                                    val nextCols = if (columns >= 5) 2 else columns + 1
                                    vm.updateSettings { it.copy(gridColumns = nextCols) }
                                    showOverflow = false
                                }
                            )
                            DropdownMenuItem(
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                text = { Text("Обновить ленту") },
                                onClick = {
                                    vm.refreshMedia()
                                    showOverflow = false
                                }
                            )
                        }
                    }
                }
            )
        }

        // Quick Filter Chips Row (only on main timeline)
        if (!isAlbumDetail && !state.isSelectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChipType.entries.forEach { chip ->
                    val selected = state.activeTagId == null && state.activeChip == chip
                    FilterChip(
                        selected = selected,
                        onClick = { vm.selectChip(chip) },
                        label = { Text(chip.title, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
                state.tags.forEach { tag ->
                    val selected = state.activeTagId == tag.id
                    FilterChip(
                        selected = selected,
                        onClick = { vm.selectTagFilter(if (selected) null else tag.id) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(tag.colorHex))
                            )
                        },
                        label = { Text(tag.name, maxLines = 1) }
                    )
                }
            }
        }

        // Content Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // Multi-touch pinch gesture to change column count seamlessly
                .pointerInput(columns) {
                    var cumulativeZoom = 1f
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        cumulativeZoom = 1f
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.size >= 2) {
                                val zoom = event.calculateZoom()
                                cumulativeZoom *= zoom
                                event.changes.forEach { it.consume() }
                                if (cumulativeZoom > 1.28f && columns > 2) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    vm.updateSettings { it.copy(gridColumns = (columns - 1).coerceIn(2, 5)) }
                                    cumulativeZoom = 1f
                                } else if (cumulativeZoom < 0.78f && columns < 5) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    vm.updateSettings { it.copy(gridColumns = (columns + 1).coerceIn(2, 5)) }
                                    cumulativeZoom = 1f
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            when {
                state.isLoadingMedia -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                items.isEmpty() -> {
                    EmptyStateView(
                        icon = if (state.activeTagId != null || state.activeChip != FilterChipType.ALL)
                            Icons.Rounded.FilterList else Icons.Rounded.PhotoLibrary,
                        title = "Здесь пока пусто",
                        subtitle = if (state.searchQuery.isNotBlank()) "По запросу ничего не найдено"
                        else "Добавьте фото или измените фильтр сверху",
                        actionLabel = if (state.activeChip != FilterChipType.ALL || state.activeTagId != null || state.searchQuery.isNotBlank())
                            "Сбросить фильтры" else null,
                        onAction = {
                            vm.selectChip(FilterChipType.ALL)
                            vm.setSearchActive(false)
                        },
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                else -> {
                    val spacing = settings.gridSpacingDp.dp
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(
                            start = spacing,
                            end = spacing,
                            top = 4.dp,
                            bottom = if (state.isSelectionMode) 96.dp else 16.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(
                            items = groupedEntries,
                            key = { entry ->
                                when (entry) {
                                    is GridRowEntry.Header -> entry.key
                                    is GridRowEntry.Media -> "m_${entry.item.id}_${entry.item.isVideo}"
                                }
                            },
                            span = { entry ->
                                if (entry is GridRowEntry.Header) GridItemSpan(maxLineSpan)
                                else GridItemSpan(1)
                            },
                            contentType = { entry ->
                                if (entry is GridRowEntry.Header) "header" else "media"
                            }
                        ) { entry ->
                            when (entry) {
                                is GridRowEntry.Header -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = entry.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        Text(
                                            text = "${entry.count}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                is GridRowEntry.Media -> {
                                    val m = entry.item
                                    MediaThumbnailTile(
                                        item = m,
                                        isFavorite = m.mediaKey in state.favorites,
                                        isSelected = m.mediaKey in state.selectedKeys,
                                        selectionMode = state.isSelectionMode,
                                        cornerRadiusDp = settings.tileCornerRadiusDp,
                                        showBadges = settings.showBadges,
                                        showExtensionBadge = settings.showExtensionBadge,
                                        thumbSizePx = thumbSizePx,
                                        onClick = {
                                            when {
                                                state.isSelectionMode -> vm.toggleSelection(m.mediaKey)
                                                isPickerMode && onPickMedia != null -> onPickMedia(m)
                                                else -> {
                                                    val idx = items.indexOfFirst { it.mediaKey == m.mediaKey }.coerceAtLeast(0)
                                                    vm.pushScreen(AppScreen.Viewer(items, idx))
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            if (!isPickerMode) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                vm.toggleSelection(m.mediaKey)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Floating month bubble during fast scroll
                    this@Box.AnimatedVisibility(
                        visible = gridState.isScrollInProgress && scrollMonthLabel.isNotBlank(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 12.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
                            shape = RoundedCornerShape(20.dp),
                            tonalElevation = 4.dp
                        ) {
                            Text(
                                text = scrollMonthLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Multi-select bottom action bar
            this@Box.AnimatedVisibility(
                visible = state.isSelectionMode,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ActionChipBtn(Icons.Rounded.Share, "Отпр.") {
                            FileOps.shareMedia(context, selectedItems)
                        }
                        val allFav = selectedItems.isNotEmpty() && selectedItems.all { it.mediaKey in state.favorites }
                        ActionChipBtn(
                            if (allFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            "Избр."
                        ) {
                            vm.setFavoritesBatch(selectedItems.map { it.mediaKey }, !allFav)
                        }
                        ActionChipBtn(Icons.Rounded.LocalOffer, "Теги") { showTagDialog = true }
                        ActionChipBtn(Icons.Rounded.DriveFileMove, "Перен.") { showMoveDialog = true }
                        ActionChipBtn(Icons.Rounded.ContentCopy, "Копир.") { showCopyDialog = true }
                        ActionChipBtn(Icons.Rounded.Lock, "Сейф") { vm.moveItemsToVault(selectedItems) }
                        ActionChipBtn(
                            Icons.Rounded.Delete,
                            "Удалить",
                            tint = MaterialTheme.colorScheme.error
                        ) { showDeleteConfirm = true }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        val toTrash = settings.deleteToTrash
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(if (toTrash) "Переместить в корзину?" else "Удалить навсегда?") },
            text = {
                Text(
                    if (toTrash) "Выбрано файлов: ${selectedItems.size}. Их можно будет восстановить в течение ${settings.trashRetentionDays} дн."
                    else "Выбрано файлов: ${selectedItems.size}. Восстановить их будет невозможно."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteMediaItems(selectedItems)
                        showDeleteConfirm = false
                    }
                ) {
                    Text(if (toTrash) "В корзину" else "Удалить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Отмена") }
            }
        )
    }

    if (showTagDialog) {
        val commonIds = remember(selectedItems, state.tagAssignments) {
            if (selectedItems.isEmpty()) emptySet()
            else selectedItems.map { state.tagAssignments[it.mediaKey] ?: emptySet() }
                .reduce { a, b -> a.intersect(b) }
        }
        TagPickerDialog(
            allTags = state.tags,
            initialSelectedIds = commonIds,
            onCreateTag = { name, color -> vm.createTag(name, color) },
            onDismiss = { showTagDialog = false },
            onConfirm = { ids ->
                vm.applyTagsToMedia(selectedItems.map { it.mediaKey }, ids, addOnly = false)
                showTagDialog = false
            }
        )
    }

    if (showMoveDialog || showCopyDialog) {
        val isMove = showMoveDialog
        val folders = remember(state.allMedia) { vm.repo.getMediaFoldersForPicker(state.allMedia) }
        FolderPickerDialog(
            title = if (isMove) "Переместить в папку" else "Скопировать в папку",
            folders = folders,
            onDismiss = {
                showMoveDialog = false
                showCopyDialog = false
            },
            onPick = { folderPath ->
                vm.moveOrCopyItems(selectedItems, folderPath, move = isMove)
                showMoveDialog = false
                showCopyDialog = false
            }
        )
    }
}

@Composable
private fun ActionChipBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 10.sp, color = tint, maxLines = 1)
    }
}
