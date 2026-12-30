package com.rl.fastgallery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsHubScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalMediaSize = remember(state.allMedia) { state.allMedia.sumOf { it.sizeBytes } }
    val trashSize = remember(state.trashEntries) { state.trashEntries.sumOf { it.sizeBytes } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            title = { Text("Инструменты", fontWeight = FontWeight.Bold) }
        )

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Медиатека", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${state.allMedia.size} файлов",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            formatBytes(totalMediaSize),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            item {
                ToolCard(
                    icon = Icons.Rounded.CleaningServices,
                    title = "Очистка и дубликаты",
                    subtitle = "Поиск точных копий, похожих фото и тяжёлых видео",
                    badge = state.cleanerResult?.let { "${it.exactGroups.size} гр." }
                ) { vm.pushScreen(AppScreen.Cleaner) }
            }

            item {
                ToolCard(
                    icon = Icons.Rounded.Lock,
                    title = "Сейф (скрытая папка)",
                    subtitle = "Защита по отпечатку / PIN и скрытие через .nomedia",
                    badge = "${state.vaultEntries.size}"
                ) { vm.pushScreen(AppScreen.Vault) }
            }

            item {
                ToolCard(
                    icon = Icons.Rounded.RestoreFromTrash,
                    title = "Корзина",
                    subtitle = "Занимает ${formatBytes(trashSize)} · автоочистка ${state.settings.trashRetentionDays} дн.",
                    badge = "${state.trashEntries.size}"
                ) { vm.pushScreen(AppScreen.Trash) }
            }

            item {
                ToolCard(
                    icon = Icons.Rounded.FolderOff,
                    title = "Чёрный список папок",
                    subtitle = "Скрытие кэша, стикеров и служебных каталогов из ленты",
                    badge = "${state.blacklist.size}"
                ) { vm.pushScreen(AppScreen.Blacklist) }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Резервное копирование настроек",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onExportBackup)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Icon(Icons.Rounded.CloudUpload, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            Text("Экспорт JSON", fontWeight = FontWeight.SemiBold)
                            Text("Теги, избранное, темы", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClick = onImportBackup)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Icon(Icons.Rounded.CloudDownload, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(8.dp))
                            Text("Импорт JSON", fontWeight = FontWeight.SemiBold)
                            Text("Восстановить копию", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String?,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (badge != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanerScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    onBack: () -> Unit
) {
    var activeTab by remember { mutableStateOf(CleanerTab.EXACT) }
    var selectedKeys by remember { mutableStateOf(setOf<String>()) }

    val result = state.cleanerResult
    val allItemsByKey = remember(state.allMedia) { state.allMedia.associateBy { it.mediaKey } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад")
                }
            },
            title = { Text("Очистка", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(
                    enabled = !state.isScanningCleaner,
                    onClick = {
                        selectedKeys = emptySet()
                        vm.startCleanerScan()
                    }
                ) {
                    Icon(Icons.Rounded.Refresh, "Сканировать заново")
                }
            }
        )

        if (state.isScanningCleaner) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(state.cleanerStatus, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { state.cleanerProgress },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else if (result == null) {
            EmptyStateView(
                icon = Icons.Rounded.CleaningServices,
                title = "Найти дубликаты и тяжёлые файлы",
                subtitle = "Проверим размер, SHA-256 и визуальное сходство фото (локально, без интернета)",
                actionLabel = "Начать сканирование",
                onAction = { vm.startCleanerScan() },
                modifier = Modifier.weight(1f)
            )
        } else {
            TabRow(selectedTabIndex = activeTab.ordinal) {
                CleanerTab.entries.forEach { tab ->
                    val count = when (tab) {
                        CleanerTab.EXACT -> result.exactGroups.size
                        CleanerTab.SIMILAR -> result.similarGroups.size
                        CleanerTab.LARGE -> result.largeFiles.size
                    }
                    Tab(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        text = { Text("${tab.title} ($count)", maxLines = 1) }
                    )
                }
            }

            if (activeTab == CleanerTab.EXACT && result.exactGroups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            selectedKeys = result.exactGroups.flatMap { g -> g.items.drop(1).map { it.mediaKey } }.toSet()
                        }
                    ) {
                        Text("Выбрать все копии (кроме 1 оригинала)")
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                when (activeTab) {
                    CleanerTab.EXACT -> {
                        if (result.exactGroups.isEmpty()) {
                            item {
                                EmptyStateView(Icons.Rounded.CleaningServices, "Точных дубликатов нет", "Отлично, лишних копий не найдено!")
                            }
                        } else {
                            items(result.exactGroups, key = { it.id }) { group ->
                                DuplicateGroupCard(group, selectedKeys) { key ->
                                    selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
                                }
                            }
                        }
                    }
                    CleanerTab.SIMILAR -> {
                        if (result.similarGroups.isEmpty()) {
                            item {
                                EmptyStateView(Icons.Rounded.CleaningServices, "Похожих фото не найдено", "Либо коллекция уникальна, либо мало фото")
                            }
                        } else {
                            items(result.similarGroups, key = { it.id }) { group ->
                                DuplicateGroupCard(group, selectedKeys) { key ->
                                    selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
                                }
                            }
                        }
                    }
                    CleanerTab.LARGE -> {
                        items(result.largeFiles, key = { it.mediaKey }) { item ->
                            val checked = item.mediaKey in selectedKeys
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.clickable {
                                    selectedKeys = if (checked) selectedKeys - item.mediaKey else selectedKeys + item.mediaKey
                                }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = {
                                            selectedKeys = if (checked) selectedKeys - item.mediaKey else selectedKeys + item.mediaKey
                                        }
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    ) {
                                        AsyncImage(
                                            model = item.uri,
                                            contentDescription = item.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (item.isVideo) {
                                            Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.Center))
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                        Text(
                                            "${formatBytes(item.sizeBytes)} · ${item.folderName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (selectedKeys.isNotEmpty()) {
                val chosen = selectedKeys.mapNotNull { allItemsByKey[it] }
                val totalSelectedSize = chosen.sumOf { it.sizeBytes }
                Surface(
                    tonalElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Выбрано: ${chosen.size} (${formatBytes(totalSelectedSize)})", fontWeight = FontWeight.SemiBold)
                        Button(
                            onClick = {
                                vm.deleteMediaItems(chosen)
                                selectedKeys = emptySet()
                            }
                        ) {
                            Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Удалить")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    selectedKeys: Set<String>,
    onToggleKey: (String) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(group.label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                group.items.forEachIndexed { idx, item ->
                    val checked = item.mediaKey in selectedKeys
                    Column(
                        modifier = Modifier
                            .width(96.dp)
                            .clickable { onToggleKey(item.mediaKey) },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(10.dp))
                        ) {
                            AsyncImage(
                                model = item.uri,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleKey(item.mediaKey) },
                                modifier = Modifier.align(Alignment.TopEnd)
                            )
                            if (idx == 0) {
                                Surface(
                                    color = Color(0xFF10B981).copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                                ) {
                                    Text(
                                        "Лучший",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text(item.folderName, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlacklistScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    onBack: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var customPattern by remember { mutableStateOf("") }

    val presets = listOf(
        "WhatsApp Stickers" to "WhatsApp/Media/WhatsApp Stickers",
        "Telegram Documents" to "Telegram/Telegram Documents",
        "Android/data" to "Android/data",
        ".thumbnails" to ".thumbnails",
        "cache" to "cache"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад")
                }
            },
            title = { Text("Чёрный список папок", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = { showAddDialog = true }) {
                    Icon(Icons.Rounded.Add, "Добавить шаблон")
                }
            }
        )

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text(
                    "Быстрое скрытие мусора",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEach { (label, pattern) ->
                        val active = pattern in state.blacklist
                        FilterChip(
                            selected = active,
                            onClick = {
                                if (active) vm.removeBlacklistPattern(pattern)
                                else vm.addBlacklistPattern(pattern)
                            },
                            label = { Text(label) }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Активные исключения (${state.blacklist.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (state.blacklist.isEmpty()) {
                item {
                    EmptyStateView(
                        icon = Icons.Rounded.FolderOff,
                        title = "Список пуст",
                        subtitle = "Удерживайте любой альбом во вкладке «Альбомы» или выберите шаблон выше"
                    )
                }
            } else {
                items(state.blacklist.toList().sorted(), key = { it }) { pattern ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.FolderOff, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(pattern, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            IconButton(onClick = { vm.removeBlacklistPattern(pattern) }) {
                                Icon(Icons.Rounded.Delete, "Убрать", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Скрыть папку по имени или пути") },
            text = {
                OutlinedTextField(
                    value = customPattern,
                    onValueChange = { customPattern = it },
                    label = { Text("Например: Stickers или /storage/emulated/0/Games") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.addBlacklistPattern(customPattern)
                        customPattern = ""
                        showAddDialog = false
                    },
                    enabled = customPattern.isNotBlank()
                ) { Text("Добавить") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Отмена") }
            }
        )
    }
}
