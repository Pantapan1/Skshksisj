package com.rl.fastgallery

import android.net.Uri
import androidx.compose.ui.graphics.Color

data class GalleryMedia(
    val id: Long,
    val uri: Uri,
    val name: String,
    val path: String,
    val folderPath: String,
    val folderName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val dateTakenMs: Long
) {
    val isGif: Boolean
        get() = mimeType.equals("image/gif", ignoreCase = true) ||
            name.endsWith(".gif", ignoreCase = true)

    val isHeic: Boolean
        get() = mimeType.contains("heic", ignoreCase = true) ||
            mimeType.contains("heif", ignoreCase = true) ||
            name.endsWith(".heic", ignoreCase = true) ||
            name.endsWith(".heif", ignoreCase = true)

    val sortTimestampMs: Long
        get() = when {
            dateTakenMs > 0L -> dateTakenMs
            dateModifiedSec > 0L -> dateModifiedSec * 1000L
            else -> dateAddedSec * 1000L
        }

    val extension: String
        get() = name.substringAfterLast('.', "").uppercase()

    val mediaKey: String
        get() = if (path.isNotBlank()) path else uri.toString()
}

data class AlbumItem(
    val folderPath: String,
    val name: String,
    val coverUri: Uri,
    val coverIsVideo: Boolean,
    val count: Int,
    val totalBytes: Long,
    val latestMs: Long,
    val isHidden: Boolean
)

data class TagItem(
    val id: String,
    val name: String,
    val colorHex: Long
)

data class TrashEntry(
    val id: String,
    val storedFileName: String,
    val originalPath: String,
    val originalName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val trashedAtMs: Long
)

data class VaultEntry(
    val id: String,
    val storedFileName: String,
    val originalPath: String,
    val originalName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val hiddenAtMs: Long
)

data class DuplicateGroup(
    val id: String,
    val label: String,
    val items: List<GalleryMedia>
)

data class ExifMetadata(
    val name: String,
    val path: String,
    val resolution: String,
    val sizeFormatted: String,
    val mimeType: String,
    val dateFormatted: String,
    val camera: String?,
    val exposure: String?,
    val aperture: String?,
    val iso: String?,
    val focalLength: String?,
    val gps: String?,
    val durationFormatted: String?
)

enum class AppThemeMode(val title: String) {
    AMOLED("AMOLED"),
    DARK("Тёмная"),
    LIGHT("Светлая"),
    SYSTEM("Системная")
}

enum class AccentPreset(val title: String, val color: Color) {
    INDIGO("Индиго", Color(0xFF6366F1)),
    CYAN("Бирюза", Color(0xFF06B6D4)),
    EMERALD("Изумруд", Color(0xFF10B981)),
    CORAL("Коралл", Color(0xFFF43F5E)),
    AMBER("Янтарь", Color(0xFFF59E0B)),
    VIOLET("Лаванда", Color(0xFFA855F7))
}

enum class FilterChipType(val title: String) {
    ALL("Все"),
    CAMERA("Камера"),
    SCREENSHOTS("Скриншоты"),
    DOWNLOADS("Загрузки"),
    VIDEO("Видео"),
    GIF("GIF"),
    FAVORITES("Избранное")
}

enum class SortOrder(val title: String) {
    DATE_DESC("Сначала новые"),
    DATE_ASC("Сначала старые"),
    SIZE_DESC("Сначала большие"),
    NAME_ASC("По имени А–Я")
}

enum class MainTab(val title: String) {
    PHOTOS("Фото"),
    ALBUMS("Альбомы"),
    TOOLS("Инструменты"),
    SETTINGS("Настройки")
}

enum class CleanerTab(val title: String) {
    EXACT("Дубликаты"),
    SIMILAR("Похожие"),
    LARGE("Тяжёлые")
}

data class GallerySettings(
    val themeMode: AppThemeMode = AppThemeMode.AMOLED,
    val useDynamicColors: Boolean = true,
    val accentPreset: AccentPreset = AccentPreset.INDIGO,
    val gridColumns: Int = 3,
    val tileCornerRadiusDp: Int = 4,
    val gridSpacingDp: Int = 2,
    val showBadges: Boolean = true,
    val showExtensionBadge: Boolean = false,
    val sortOrder: SortOrder = SortOrder.DATE_DESC,
    val deleteToTrash: Boolean = true,
    val trashRetentionDays: Int = 30,
    val showHiddenAlbumsInAlbumsTab: Boolean = false,
    val slideshowIntervalSec: Int = 4,
    val vaultUseBiometric: Boolean = true,
    val videoAutoLoop: Boolean = true,
    val videoRememberMute: Boolean = false
)

sealed interface AppScreen {
    data object Main : AppScreen
    data class AlbumDetail(val folderPath: String, val albumName: String) : AppScreen
    data class Viewer(
        val items: List<GalleryMedia>,
        val initialIndex: Int,
        val isFromVault: Boolean = false,
        val externalUriMode: Boolean = false
    ) : AppScreen
    data class Editor(val media: GalleryMedia) : AppScreen
    data object Trash : AppScreen
    data object Vault : AppScreen
    data object Cleaner : AppScreen
    data object Blacklist : AppScreen
}
