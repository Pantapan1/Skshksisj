package com.rl.fastgallery

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import java.io.File

class MediaRepository(private val context: Context) {

    fun observeMediaChanges(): Flow<Unit> = callbackFlow {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val cr = context.contentResolver
        cr.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        cr.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
        trySend(Unit)
        awaitClose {
            cr.unregisterContentObserver(observer)
        }
    }.conflate()

    suspend fun loadAllMedia(): List<GalleryMedia> = withContext(Dispatchers.IO) {
        val images = queryCollection(
            collectionUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            isVideo = false
        )
        val videos = queryCollection(
            collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            isVideo = true
        )
        val all = ArrayList<GalleryMedia>(images.size + videos.size)
        all.addAll(images)
        all.addAll(videos)
        all.sortByDescending { it.sortTimestampMs }
        all
    }

    private fun queryCollection(collectionUri: Uri, isVideo: Boolean): List<GalleryMedia> {
        val result = mutableListOf<GalleryMedia>()
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.MIME_TYPE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add("datetaken")
            add(MediaStore.MediaColumns.DATA)
            if (isVideo) {
                add(MediaStore.Video.VideoColumns.DURATION)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        val appExternalPrefix = context.getExternalFilesDir(null)?.absolutePath ?: ""

        runCatching {
            context.contentResolver.query(
                collectionUri,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val addedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val takenCol = cursor.getColumnIndex("datetaken")
                val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val durCol = if (isVideo) cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    if (appExternalPrefix.isNotBlank() && path.startsWith(appExternalPrefix)) {
                        continue
                    }
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (size <= 0L && path.isNotBlank() && !File(path).exists()) {
                        continue
                    }
                    val name = cursor.getString(nameCol)
                        ?: path.substringAfterLast('/', if (isVideo) "video_$id.mp4" else "image_$id.jpg")
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                        ?: if (isVideo) "video/*" else "image/*"
                    val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val addedSec = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val modSec = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val takenMs = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                    val durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L

                    val folderPath = if (path.contains('/')) path.substringBeforeLast('/') else ""
                    val folderName = folderPath.substringAfterLast('/').ifBlank { "Память" }
                    val contentUri = ContentUris.withAppendedId(collectionUri, id)

                    result.add(
                        GalleryMedia(
                            id = id,
                            uri = contentUri,
                            name = name,
                            path = path,
                            folderPath = folderPath,
                            folderName = folderName,
                            mimeType = mime,
                            isVideo = isVideo,
                            sizeBytes = size,
                            width = width,
                            height = height,
                            durationMs = durationMs,
                            dateAddedSec = addedSec,
                            dateModifiedSec = modSec,
                            dateTakenMs = takenMs
                        )
                    )
                }
            }
        }
        return result
    }

    fun isBlacklisted(folderPath: String, blacklist: Set<String>): Boolean {
        if (blacklist.isEmpty() || folderPath.isBlank()) return false
        val normalized = folderPath.lowercase()
        return blacklist.any { pattern ->
            val p = pattern.trim().lowercase().trimEnd('/')
            p.isNotBlank() && (normalized == p || normalized.startsWith("$p/") || normalized.contains("/$p/") || normalized.endsWith("/$p"))
        }
    }

    fun buildAlbums(
        allMedia: List<GalleryMedia>,
        blacklist: Set<String>,
        includeHidden: Boolean
    ): List<AlbumItem> {
        val grouped = allMedia.groupBy { it.folderPath }
        return grouped.mapNotNull { (folderPath, items) ->
            val hidden = isBlacklisted(folderPath, blacklist)
            if (hidden && !includeHidden) return@mapNotNull null
            val sorted = items.sortedByDescending { it.sortTimestampMs }
            val cover = sorted.first()
            AlbumItem(
                folderPath = folderPath,
                name = cover.folderName,
                coverUri = cover.uri,
                coverIsVideo = cover.isVideo,
                count = items.size,
                totalBytes = items.sumOf { it.sizeBytes },
                latestMs = cover.sortTimestampMs,
                isHidden = hidden
            )
        }.sortedWith(
            compareBy<AlbumItem> { it.isHidden }
                .thenByDescending { it.name.equals("Camera", true) }
                .thenByDescending { it.name.equals("Screenshots", true) }
                .thenByDescending { it.latestMs }
        )
    }

    fun filterAndSort(
        allMedia: List<GalleryMedia>,
        blacklist: Set<String>,
        favorites: Set<String>,
        tagAssignments: Map<String, Set<String>>,
        chip: FilterChipType,
        activeTagId: String?,
        searchQuery: String,
        sortOrder: SortOrder,
        folderFilter: String? = null
    ): List<GalleryMedia> {
        val q = searchQuery.trim().lowercase()
        val filtered = allMedia.asSequence().filter { item ->
            if (folderFilter != null) {
                item.folderPath == folderFilter
            } else {
                !isBlacklisted(item.folderPath, blacklist)
            }
        }.filter { item ->
            if (activeTagId != null) {
                tagAssignments[item.mediaKey]?.contains(activeTagId) == true
            } else {
                when (chip) {
                    FilterChipType.ALL -> true
                    FilterChipType.CAMERA -> item.folderPath.contains("/DCIM/Camera", true) ||
                        item.folderName.equals("Camera", true)
                    FilterChipType.SCREENSHOTS -> item.folderPath.contains("Screenshot", true) ||
                        item.name.contains("Screenshot", true)
                    FilterChipType.DOWNLOADS -> item.folderPath.contains("/Download", true) ||
                        item.folderName.equals("Download", true)
                    FilterChipType.VIDEO -> item.isVideo
                    FilterChipType.GIF -> item.isGif
                    FilterChipType.FAVORITES -> favorites.contains(item.mediaKey)
                }
            }
        }.filter { item ->
            if (q.isBlank()) true
            else item.name.lowercase().contains(q) ||
                item.folderName.lowercase().contains(q) ||
                item.extension.lowercase().contains(q)
        }.toList()

        return when (sortOrder) {
            SortOrder.DATE_DESC -> filtered.sortedByDescending { it.sortTimestampMs }
            SortOrder.DATE_ASC -> filtered.sortedBy { it.sortTimestampMs }
            SortOrder.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            SortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
        }
    }

    fun getMediaFoldersForPicker(allMedia: List<GalleryMedia>): List<Pair<String, String>> {
        val base = android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_PICTURES
        ).absolutePath
        val dcim = android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DCIM
        ).absolutePath
        val defaults = listOf(
            "$base" to "Pictures",
            "$dcim/Camera" to "Camera",
            "$base/Screenshots" to "Screenshots",
            "$base/FastGallery" to "FastGallery"
        )
        val existing = allMedia
            .filter { it.folderPath.isNotBlank() }
            .distinctBy { it.folderPath }
            .map { it.folderPath to it.folderName }
        return (defaults + existing)
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
    }

    fun resolveExternalUriToMedia(uri: Uri): GalleryMedia {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = 0L
        val mime = context.contentResolver.getType(uri) ?: "image/*"
        val isVideo = mime.startsWith("video/")
        var width = 0
        var height = 0
        var path = if (uri.scheme == "file") uri.path ?: "" else ""

        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE,
                    MediaStore.MediaColumns.WIDTH,
                    MediaStore.MediaColumns.HEIGHT,
                    MediaStore.MediaColumns.DATA
                ),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    val wi = c.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                    val hi = c.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                    val di = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (ni >= 0) c.getString(ni)?.let { name = it }
                    if (si >= 0) size = c.getLong(si)
                    if (wi >= 0) width = c.getInt(wi)
                    if (hi >= 0) height = c.getInt(hi)
                    if (di >= 0) c.getString(di)?.let { if (it.isNotBlank()) path = it }
                }
            }
        }
        val folderPath = if (path.contains('/')) path.substringBeforeLast('/') else ""
        return GalleryMedia(
            id = System.nanoTime(),
            uri = uri,
            name = name,
            path = path,
            folderPath = folderPath,
            folderName = folderPath.substringAfterLast('/').ifBlank { "Внешний файл" },
            mimeType = mime,
            isVideo = isVideo,
            sizeBytes = size,
            width = width,
            height = height,
            durationMs = 0L,
            dateAddedSec = System.currentTimeMillis() / 1000L,
            dateModifiedSec = System.currentTimeMillis() / 1000L,
            dateTakenMs = System.currentTimeMillis()
        )
    }
}
