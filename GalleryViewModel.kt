package com.rl.fastgallery

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class GalleryUiState(
    val settings: GallerySettings = GallerySettings(),
    val allMedia: List<GalleryMedia> = emptyList(),
    val isLoadingMedia: Boolean = true,
    val favorites: Set<String> = emptySet(),
    val blacklist: Set<String> = emptySet(),
    val tags: List<TagItem> = emptyList(),
    val tagAssignments: Map<String, Set<String>> = emptyMap(),
    val trashEntries: List<TrashEntry> = emptyList(),
    val vaultEntries: List<VaultEntry> = emptyList(),
    val hasVaultPin: Boolean = false,
    val isVaultUnlocked: Boolean = false,
    val activeChip: FilterChipType = FilterChipType.ALL,
    val activeTagId: String? = null,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val currentTab: MainTab = MainTab.PHOTOS,
    val screenStack: List<AppScreen> = listOf(AppScreen.Main),
    val selectedKeys: Set<String> = emptySet(),
    val snackbarMessage: String? = null,
    val isScanningCleaner: Boolean = false,
    val cleanerProgress: Float = 0f,
    val cleanerStatus: String = "",
    val cleanerResult: CleanerScanResult? = null
) {
    val currentScreen: AppScreen get() = screenStack.lastOrNull() ?: AppScreen.Main
    val isSelectionMode: Boolean get() = selectedKeys.isNotEmpty()
}

@OptIn(kotlinx.coroutines.FlowPreview::class)
class GalleryViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    val store = GalleryStore(ctx)
    val repo = MediaRepository(ctx)

    private val _state = MutableStateFlow(
        GalleryUiState(
            settings = store.loadSettings(),
            favorites = store.loadFavorites(),
            blacklist = store.loadBlacklist(),
            tags = store.loadTags(),
            tagAssignments = store.loadTagAssignments(),
            trashEntries = store.loadTrashEntries(),
            vaultEntries = store.loadVaultEntries(),
            hasVaultPin = store.hasVaultPin()
        )
    )
    val state: StateFlow<GalleryUiState> = _state.asStateFlow()

    private var observing = false

    init {
        autoPurgeExpiredTrash()
    }

    fun startObservingIfPermitted() {
        if (observing) {
            refreshMedia()
            return
        }
        observing = true
        viewModelScope.launch {
            repo.observeMediaChanges()
                .debounce(350)
                .collect {
                    refreshMedia()
                }
        }
    }

    fun refreshMedia() {
        viewModelScope.launch {
            _state.update { it.copy(isLoadingMedia = it.allMedia.isEmpty()) }
            val loaded = repo.loadAllMedia()
            _state.update { it.copy(allMedia = loaded, isLoadingMedia = false) }
        }
    }

    fun visiblePhotos(): List<GalleryMedia> {
        val s = _state.value
        return repo.filterAndSort(
            allMedia = s.allMedia,
            blacklist = s.blacklist,
            favorites = s.favorites,
            tagAssignments = s.tagAssignments,
            chip = s.activeChip,
            activeTagId = s.activeTagId,
            searchQuery = s.searchQuery,
            sortOrder = s.settings.sortOrder,
            folderFilter = null
        )
    }

    fun albumPhotos(folderPath: String): List<GalleryMedia> {
        val s = _state.value
        return repo.filterAndSort(
            allMedia = s.allMedia,
            blacklist = emptySet(),
            favorites = s.favorites,
            tagAssignments = s.tagAssignments,
            chip = FilterChipType.ALL,
            activeTagId = null,
            searchQuery = "",
            sortOrder = s.settings.sortOrder,
            folderFilter = folderPath
        )
    }

    fun tagPhotos(tagId: String): List<GalleryMedia> {
        val s = _state.value
        return s.allMedia.filter { s.tagAssignments[it.mediaKey]?.contains(tagId) == true }
    }

    fun albumsList(): List<AlbumItem> {
        val s = _state.value
        return repo.buildAlbums(
            allMedia = s.allMedia,
            blacklist = s.blacklist,
            includeHidden = s.settings.showHiddenAlbumsInAlbumsTab
        )
    }

    // --- Navigation ---

    fun selectTab(tab: MainTab) {
        clearSelection()
        _state.update { it.copy(currentTab = tab, isSearchActive = false) }
    }

    fun pushScreen(screen: AppScreen) {
        clearSelection()
        _state.update { it.copy(screenStack = it.screenStack + screen) }
    }

    fun popScreen(): Boolean {
        val s = _state.value
        if (s.isSelectionMode) {
            clearSelection()
            return true
        }
        if (s.isSearchActive && s.screenStack.size == 1) {
            _state.update { it.copy(isSearchActive = false, searchQuery = "") }
            return true
        }
        if (s.screenStack.size > 1) {
            val popped = s.screenStack.last()
            _state.update {
                it.copy(
                    screenStack = it.screenStack.dropLast(1),
                    isVaultUnlocked = if (popped is AppScreen.Vault) false else it.isVaultUnlocked
                )
            }
            return true
        }
        return false
    }

    fun openExternalUri(uri: Uri) {
        val media = repo.resolveExternalUriToMedia(uri)
        _state.update {
            it.copy(
                screenStack = listOf(
                    AppScreen.Main,
                    AppScreen.Viewer(listOf(media), 0, isFromVault = false, externalUriMode = true)
                )
            )
        }
    }

    // --- Filters & Search ---

    fun selectChip(chip: FilterChipType) {
        _state.update { it.copy(activeChip = chip, activeTagId = null) }
    }

    fun selectTagFilter(tagId: String?) {
        _state.update { it.copy(activeTagId = tagId, activeChip = FilterChipType.ALL) }
    }

    fun setSearchActive(active: Boolean) {
        _state.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery
            )
        }
    }

    fun setSearchQuery(q: String) {
        _state.update { it.copy(searchQuery = q) }
    }

    // --- Selection ---

    fun toggleSelection(mediaKey: String) {
        _state.update { s ->
            val next = s.selectedKeys.toMutableSet()
            if (!next.add(mediaKey)) next.remove(mediaKey)
            s.copy(selectedKeys = next)
        }
    }

    fun selectAll(items: List<GalleryMedia>) {
        _state.update { it.copy(selectedKeys = items.map { m -> m.mediaKey }.toSet()) }
    }

    fun clearSelection() {
        _state.update { it.copy(selectedKeys = emptySet()) }
    }

    // --- Settings ---

    fun updateSettings(transform: (GallerySettings) -> GallerySettings) {
        val next = transform(_state.value.settings)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun showMessage(msg: String) {
        _state.update { it.copy(snackbarMessage = msg) }
    }

    fun clearMessage() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    // --- Favorites ---

    fun toggleFavorite(mediaKey: String) {
        _state.update { s ->
            val next = s.favorites.toMutableSet()
            if (!next.add(mediaKey)) next.remove(mediaKey)
            store.saveFavorites(next)
            s.copy(favorites = next)
        }
    }

    fun setFavoritesBatch(keys: Collection<String>, favorite: Boolean) {
        _state.update { s ->
            val next = s.favorites.toMutableSet()
            if (favorite) next.addAll(keys) else next.removeAll(keys.toSet())
            store.saveFavorites(next)
            s.copy(favorites = next)
        }
        showMessage(if (favorite) "Добавлено в избранное" else "Убрано из избранного")
    }

    // --- Folder Blacklist ---

    fun toggleBlacklistFolder(folderPath: String) {
        val normalized = folderPath.trim().trimEnd('/')
        if (normalized.isBlank()) return
        _state.update { s ->
            val next = s.blacklist.toMutableSet()
            val added = next.add(normalized)
            if (!added) next.remove(normalized)
            store.saveBlacklist(next)
            s.copy(
                blacklist = next,
                snackbarMessage = if (added) "Папка скрыта из ленты" else "Папка снова видна в ленте"
            )
        }
    }

    fun addBlacklistPattern(pattern: String) {
        val p = pattern.trim().trimEnd('/')
        if (p.isBlank()) return
        _state.update { s ->
            val next = s.blacklist + p
            store.saveBlacklist(next)
            s.copy(blacklist = next, snackbarMessage = "Добавлено в чёрный список")
        }
    }

    fun removeBlacklistPattern(pattern: String) {
        _state.update { s ->
            val next = s.blacklist - pattern
            store.saveBlacklist(next)
            s.copy(blacklist = next)
        }
    }

    // --- Virtual Tags ---

    fun createTag(name: String, colorHex: Long) {
        if (name.isBlank()) return
        val newTag = store.createTag(name, colorHex)
        _state.update { s ->
            val next = s.tags + newTag
            store.saveTags(next)
            s.copy(tags = next, snackbarMessage = "Тег «${newTag.name}» создан")
        }
    }

    fun deleteTag(tagId: String) {
        _state.update { s ->
            val nextTags = s.tags.filterNot { it.id == tagId }
            val nextAssign = s.tagAssignments.mapValues { (_, set) -> set - tagId }
                .filterValues { it.isNotEmpty() }
            store.saveTags(nextTags)
            store.saveTagAssignments(nextAssign)
            s.copy(
                tags = nextTags,
                tagAssignments = nextAssign,
                activeTagId = if (s.activeTagId == tagId) null else s.activeTagId
            )
        }
    }

    fun applyTagsToMedia(mediaKeys: Collection<String>, tagIds: Set<String>, addOnly: Boolean = false) {
        _state.update { s ->
            val next = s.tagAssignments.toMutableMap()
            mediaKeys.forEach { key ->
                val current = next[key]?.toMutableSet() ?: mutableSetOf()
                if (addOnly) current.addAll(tagIds) else {
                    current.clear()
                    current.addAll(tagIds)
                }
                if (current.isEmpty()) next.remove(key) else next[key] = current
            }
            store.saveTagAssignments(next)
            s.copy(tagAssignments = next, snackbarMessage = "Теги обновлены")
        }
    }

    // --- File operations ---

    fun deleteMediaItems(items: List<GalleryMedia>, forcePermanent: Boolean = false) {
        if (items.isEmpty()) return
        val useTrash = !forcePermanent && _state.value.settings.deleteToTrash
        viewModelScope.launch {
            var success = 0
            val newTrash = _state.value.trashEntries.toMutableList()
            items.forEach { item ->
                if (useTrash) {
                    val entry = FileOps.moveToTrash(ctx, item)
                    if (entry != null) {
                        newTrash.add(0, entry)
                        success++
                    }
                } else {
                    if (FileOps.deletePermanent(ctx, item)) {
                        success++
                    }
                }
            }
            if (useTrash) {
                store.saveTrashEntries(newTrash)
                _state.update { it.copy(trashEntries = newTrash) }
            }
            clearSelection()
            refreshMedia()
            showMessage(
                when {
                    success == 0 -> "Не удалось удалить (проверьте доступ к файлам в Настройках)"
                    useTrash -> "В корзину: $success"
                    else -> "Удалено навсегда: $success"
                }
            )
        }
    }

    fun renameItem(item: GalleryMedia, newName: String) {
        viewModelScope.launch {
            val ok = FileOps.renameMedia(ctx, item, newName)
            refreshMedia()
            showMessage(if (ok) "Переименовано" else "Не удалось переименовать (нужен полный доступ к файлам)")
        }
    }

    fun moveOrCopyItems(items: List<GalleryMedia>, destFolder: String, move: Boolean) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            var okCount = 0
            items.forEach { item ->
                if (FileOps.moveOrCopyMedia(ctx, item, destFolder, move)) okCount++
            }
            clearSelection()
            refreshMedia()
            showMessage(
                if (okCount > 0) "${if (move) "Перемещено" else "Скопировано"}: $okCount"
                else "Операция не выполнена"
            )
        }
    }

    // --- Trash ---

    private fun autoPurgeExpiredTrash() {
        val days = _state.value.settings.trashRetentionDays
        if (days <= 0) return
        val cutoff = System.currentTimeMillis() - days.toLong() * 24L * 3600L * 1000L
        viewModelScope.launch(Dispatchers.IO) {
            val current = store.loadTrashEntries()
            val (keep, expired) = current.partition { it.trashedAtMs >= cutoff }
            if (expired.isNotEmpty()) {
                expired.forEach { FileOps.deleteTrashFile(ctx, it) }
                store.saveTrashEntries(keep)
                _state.update { it.copy(trashEntries = keep) }
            }
        }
    }

    fun restoreTrashEntry(entry: TrashEntry) {
        viewModelScope.launch {
            if (FileOps.restoreFromTrash(ctx, entry)) {
                val next = _state.value.trashEntries.filterNot { it.id == entry.id }
                store.saveTrashEntries(next)
                _state.update { it.copy(trashEntries = next) }
                refreshMedia()
                showMessage("Восстановлено")
            } else {
                showMessage("Ошибка восстановления")
            }
        }
    }

    fun deleteTrashPermanently(entry: TrashEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            FileOps.deleteTrashFile(ctx, entry)
            val next = _state.value.trashEntries.filterNot { it.id == entry.id }
            store.saveTrashEntries(next)
            _state.update { it.copy(trashEntries = next, snackbarMessage = "Удалено навсегда") }
        }
    }

    fun emptyTrash() {
        viewModelScope.launch(Dispatchers.IO) {
            _state.value.trashEntries.forEach { FileOps.deleteTrashFile(ctx, it) }
            store.saveTrashEntries(emptyList())
            _state.update { it.copy(trashEntries = emptyList(), snackbarMessage = "Корзина очищена") }
        }
    }

    // --- Vault ---

    fun unlockVault() {
        _state.update { it.copy(isVaultUnlocked = true) }
    }

    fun lockVault() {
        _state.update { it.copy(isVaultUnlocked = false) }
    }

    fun setVaultPin(pin: String) {
        store.setVaultPin(pin)
        _state.update { it.copy(hasVaultPin = true, isVaultUnlocked = true, snackbarMessage = "PIN-код сохранён") }
    }

    fun verifyVaultPin(pin: String): Boolean {
        val ok = store.verifyVaultPin(pin)
        if (ok) _state.update { it.copy(isVaultUnlocked = true) }
        return ok
    }

    fun moveItemsToVault(items: List<GalleryMedia>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            var moved = 0
            val nextVault = _state.value.vaultEntries.toMutableList()
            items.forEach { item ->
                val entry = FileOps.moveToVault(ctx, item)
                if (entry != null) {
                    nextVault.add(0, entry)
                    moved++
                }
            }
            store.saveVaultEntries(nextVault)
            _state.update { it.copy(vaultEntries = nextVault) }
            clearSelection()
            refreshMedia()
            showMessage(if (moved > 0) "Скрыто в сейф: $moved" else "Не удалось переместить в сейф")
        }
    }

    fun restoreVaultEntry(entry: VaultEntry) {
        viewModelScope.launch {
            if (FileOps.restoreFromVault(ctx, entry)) {
                val next = _state.value.vaultEntries.filterNot { it.id == entry.id }
                store.saveVaultEntries(next)
                _state.update { it.copy(vaultEntries = next) }
                refreshMedia()
                showMessage("Возвращено в галерею")
            } else {
                showMessage("Ошибка восстановления")
            }
        }
    }

    fun deleteVaultEntry(entry: VaultEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            FileOps.deleteVaultFile(ctx, entry)
            val next = _state.value.vaultEntries.filterNot { it.id == entry.id }
            store.saveVaultEntries(next)
            _state.update { it.copy(vaultEntries = next, snackbarMessage = "Удалено из сейфа") }
        }
    }

    // --- Duplicate Cleaner ---

    fun startCleanerScan() {
        if (_state.value.isScanningCleaner) return
        val items = _state.value.allMedia
        viewModelScope.launch {
            _state.update { it.copy(isScanningCleaner = true, cleanerProgress = 0f, cleanerStatus = "Запуск сканирования…") }
            val result = DuplicateFinder.scan(ctx, items) { progress, status ->
                _state.update { it.copy(cleanerProgress = progress, cleanerStatus = status) }
            }
            _state.update { it.copy(isScanningCleaner = false, cleanerResult = result, cleanerProgress = 1f) }
        }
    }

    // --- Backup / Restore JSON ---

    fun exportBackup(targetUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val s = _state.value
            val json = store.exportBackupJson(s.settings, s.favorites, s.blacklist, s.tags, s.tagAssignments)
            val ok = runCatching {
                ctx.contentResolver.openOutputStream(targetUri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                showMessage(if (ok) "Резервная копия сохранена" else "Не удалось сохранить файл")
            }
        }
    }

    fun importBackup(sourceUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val raw = ctx.contentResolver.openInputStream(sourceUri)?.bufferedReader()?.use { it.readText() }
                    ?: return@runCatching false
                val data = store.parseBackupJson(raw)
                val s = _state.value
                val newSettings = data.settings ?: s.settings
                val newFavs = s.favorites + data.favorites
                val newBlack = s.blacklist + data.blacklist
                val existingTagIds = s.tags.map { it.id }.toSet()
                val mergedTags = s.tags + data.tags.filterNot { it.id in existingTagIds }
                val mergedAssign = s.tagAssignments.toMutableMap()
                data.assignments.forEach { (k, v) ->
                    mergedAssign[k] = (mergedAssign[k] ?: emptySet()) + v
                }

                store.saveSettings(newSettings)
                store.saveFavorites(newFavs)
                store.saveBlacklist(newBlack)
                store.saveTags(mergedTags)
                store.saveTagAssignments(mergedAssign)

                _state.update {
                    it.copy(
                        settings = newSettings,
                        favorites = newFavs,
                        blacklist = newBlack,
                        tags = mergedTags,
                        tagAssignments = mergedAssign
                    )
                }
                true
            }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                showMessage(if (ok) "Настройки и теги восстановлены" else "Неверный формат файла бэкапа")
            }
        }
    }
}
