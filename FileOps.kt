package com.rl.fastgallery

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

object FileOps {

    fun trashDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "trash")
        if (!dir.exists()) dir.mkdirs()
        ensureNoMedia(dir)
        return dir
    }

    fun vaultDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "vault")
        if (!dir.exists()) dir.mkdirs()
        ensureNoMedia(dir)
        return dir
    }

    private fun ensureNoMedia(dir: File) {
        val nm = File(dir, ".nomedia")
        if (!nm.exists()) runCatching { nm.createNewFile() }
    }

    fun fileUriForAppFile(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    fun scanPaths(context: Context, paths: List<String>) {
        val clean = paths.filter { it.isNotBlank() }.toTypedArray()
        if (clean.isNotEmpty()) {
            MediaScannerConnection.scanFile(context, clean, null, null)
        }
    }

    suspend fun moveToTrash(context: Context, item: GalleryMedia): TrashEntry? = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString().take(10)
        val ext = item.name.substringAfterLast('.', if (item.isVideo) "mp4" else "jpg")
        val storedName = "tr_${id}.$ext"
        val destFile = File(trashDir(context), storedName)

        val copied = copyMediaToFile(context, item, destFile)
        if (!copied || !destFile.exists() || destFile.length() == 0L) {
            destFile.delete()
            return@withContext null
        }

        val deleted = deleteOriginal(context, item)
        if (!deleted) {
            destFile.delete()
            return@withContext null
        }

        TrashEntry(
            id = id,
            storedFileName = storedName,
            originalPath = item.path,
            originalName = item.name,
            mimeType = item.mimeType,
            isVideo = item.isVideo,
            sizeBytes = destFile.length(),
            trashedAtMs = System.currentTimeMillis()
        )
    }

    suspend fun restoreFromTrash(context: Context, entry: TrashEntry): Boolean = withContext(Dispatchers.IO) {
        val src = File(trashDir(context), entry.storedFileName)
        if (!src.exists()) return@withContext true
        val target = resolveRestoreTarget(entry.originalPath, entry.originalName)
        val ok = runCatching {
            target.parentFile?.mkdirs()
            if (!src.renameTo(target)) {
                src.inputStream().use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
                src.delete()
            }
            true
        }.getOrDefault(false)
        if (ok) scanPaths(context, listOf(target.absolutePath))
        ok
    }

    fun deleteTrashFile(context: Context, entry: TrashEntry): Boolean {
        val f = File(trashDir(context), entry.storedFileName)
        return !f.exists() || f.delete()
    }

    suspend fun moveToVault(context: Context, item: GalleryMedia): VaultEntry? = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString().take(10)
        val ext = item.name.substringAfterLast('.', if (item.isVideo) "mp4" else "jpg")
        val storedName = "vt_${id}.$ext"
        val destFile = File(vaultDir(context), storedName)

        val copied = copyMediaToFile(context, item, destFile)
        if (!copied || !destFile.exists() || destFile.length() == 0L) {
            destFile.delete()
            return@withContext null
        }

        val deleted = deleteOriginal(context, item)
        if (!deleted) {
            destFile.delete()
            return@withContext null
        }

        VaultEntry(
            id = id,
            storedFileName = storedName,
            originalPath = item.path,
            originalName = item.name,
            mimeType = item.mimeType,
            isVideo = item.isVideo,
            sizeBytes = destFile.length(),
            hiddenAtMs = System.currentTimeMillis()
        )
    }

    suspend fun restoreFromVault(context: Context, entry: VaultEntry): Boolean = withContext(Dispatchers.IO) {
        val src = File(vaultDir(context), entry.storedFileName)
        if (!src.exists()) return@withContext true
        val target = resolveRestoreTarget(entry.originalPath, entry.originalName)
        val ok = runCatching {
            target.parentFile?.mkdirs()
            if (!src.renameTo(target)) {
                src.inputStream().use { input ->
                    FileOutputStream(target).use { output -> input.copyTo(output) }
                }
                src.delete()
            }
            true
        }.getOrDefault(false)
        if (ok) scanPaths(context, listOf(target.absolutePath))
        ok
    }

    fun deleteVaultFile(context: Context, entry: VaultEntry): Boolean {
        val f = File(vaultDir(context), entry.storedFileName)
        return !f.exists() || f.delete()
    }

    fun vaultEntryToMedia(context: Context, entry: VaultEntry): GalleryMedia {
        val file = File(vaultDir(context), entry.storedFileName)
        val uri = fileUriForAppFile(context, file)
        return GalleryMedia(
            id = entry.id.hashCode().toLong(),
            uri = uri,
            name = entry.originalName,
            path = file.absolutePath,
            folderPath = file.parent ?: "",
            folderName = "Сейф",
            mimeType = entry.mimeType,
            isVideo = entry.isVideo,
            sizeBytes = if (file.exists()) file.length() else entry.sizeBytes,
            width = 0,
            height = 0,
            durationMs = 0L,
            dateAddedSec = entry.hiddenAtMs / 1000L,
            dateModifiedSec = entry.hiddenAtMs / 1000L,
            dateTakenMs = entry.hiddenAtMs
        )
    }

    suspend fun deletePermanent(context: Context, item: GalleryMedia): Boolean = withContext(Dispatchers.IO) {
        deleteOriginal(context, item)
    }

    private fun deleteOriginal(context: Context, item: GalleryMedia): Boolean {
        val oldPath = item.path
        // Try ContentResolver delete first (keeps MediaStore in sync immediately)
        val crDeleted = runCatching {
            context.contentResolver.delete(item.uri, null, null) > 0
        }.getOrDefault(false)
        if (crDeleted) {
            if (oldPath.isNotBlank()) {
                val f = File(oldPath)
                if (f.exists()) runCatching { f.delete() }
            }
            return true
        }
        // Fallback direct file deletion (works with MANAGE_EXTERNAL_STORAGE)
        if (oldPath.isNotBlank()) {
            val f = File(oldPath)
            if (f.exists() && f.delete()) {
                scanPaths(context, listOf(oldPath))
                return true
            }
        }
        return false
    }

    private fun copyMediaToFile(context: Context, item: GalleryMedia, dest: File): Boolean {
        return runCatching {
            val srcFile = if (item.path.isNotBlank()) File(item.path) else null
            if (srcFile != null && srcFile.exists() && srcFile.canRead()) {
                srcFile.inputStream().use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
            } else {
                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                } ?: return false
            }
            true
        }.getOrDefault(false)
    }

    suspend fun renameMedia(context: Context, item: GalleryMedia, newNameRaw: String): Boolean =
        withContext(Dispatchers.IO) {
            val cleanBase = newNameRaw.trim().replace(Regex("[/\\:*?\"<>|]"), "_")
            if (cleanBase.isBlank()) return@withContext false
            val oldExt = item.name.substringAfterLast('.', "")
            val finalName = if (cleanBase.contains('.') || oldExt.isBlank()) cleanBase else "$cleanBase.$oldExt"

            val src = File(item.path)
            if (item.path.isNotBlank() && src.exists()) {
                val dest = uniqueFile(src.parentFile ?: return@withContext false, finalName)
                if (src.renameTo(dest)) {
                    scanPaths(context, listOf(src.absolutePath, dest.absolutePath))
                    return@withContext true
                }
            }
            false
        }

    suspend fun moveOrCopyMedia(
        context: Context,
        item: GalleryMedia,
        destFolderPath: String,
        move: Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        val dir = File(destFolderPath)
        if (!dir.exists() && !dir.mkdirs()) return@withContext false
        val target = uniqueFile(dir, item.name)
        val ok = copyMediaToFile(context, item, target)
        if (!ok) {
            target.delete()
            return@withContext false
        }
        val toScan = mutableListOf(target.absolutePath)
        if (move) {
            deleteOriginal(context, item)
            if (item.path.isNotBlank()) toScan.add(item.path)
        }
        scanPaths(context, toScan)
        true
    }

    fun createFolder(parentPath: String, name: String): File? {
        val safeName = name.trim().replace(Regex("[/\\:*?\"<>|]"), "_")
        if (safeName.isBlank()) return null
        val dir = File(parentPath, safeName)
        return if (dir.exists() || dir.mkdirs()) dir else null
    }

    fun shareMedia(context: Context, items: List<GalleryMedia>) {
        if (items.isEmpty()) return
        val uris = ArrayList<Uri>()
        items.forEach { uris.add(it.uri) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = items.first().mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val allImages = items.all { !it.isVideo }
            val allVideos = items.all { it.isVideo }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = when {
                    allImages -> "image/*"
                    allVideos -> "video/*"
                    else -> "*/*"
                }
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(intent, "Поделиться").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(chooser) }
    }

    suspend fun setWallpaper(context: Context, uri: Uri, targetFlags: Int): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val bmp = decodeBitmapWithExif(context, uri, maxSide = 2560) ?: return@withContext false
                val wm = WallpaperManager.getInstance(context)
                wm.setBitmap(bmp, null, true, targetFlags)
                bmp.recycle()
                true
            }.getOrDefault(false)
        }

    suspend fun readExifMetadata(context: Context, item: GalleryMedia): ExifMetadata =
        withContext(Dispatchers.IO) {
            var camera: String? = null
            var exposure: String? = null
            var aperture: String? = null
            var iso: String? = null
            var focal: String? = null
            var gps: String? = null
            var dateStr = formatFullDate(item.sortTimestampMs)
            var width = item.width
            var height = item.height

            if (!item.isVideo) {
                runCatching {
                    context.contentResolver.openInputStream(item.uri)?.use { stream ->
                        val exif = ExifInterface(stream)
                        val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim()
                        val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim()
                        camera = listOfNotNull(make, model)
                            .filter { it.isNotBlank() }
                            .joinToString(" ")
                            .ifBlank { null }

                        exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let { exp ->
                            exposure = if (exp >= 1.0) "${"%.1f".format(exp)} с" else "1/${(1.0 / exp).toInt()} с"
                        }
                        exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { f ->
                            if (f.isNotBlank()) aperture = "f/$f"
                        }
                        exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { i ->
                            if (i.isNotBlank()) iso = "ISO $i"
                        }
                        exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0).takeIf { it > 0 }?.let { fl ->
                            focal = "${"%.1f".format(fl)} мм"
                        }
                        exif.latLong?.let { coords ->
                            gps = "${"%.5f".format(coords[0])}, ${"%.5f".format(coords[1])}"
                        }
                        exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.let { d ->
                            if (d.isNotBlank()) dateStr = d
                        }
                        if (width <= 0 || height <= 0) {
                            width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                            height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                        }
                    }
                }
            }

            ExifMetadata(
                name = item.name,
                path = item.path.ifBlank { item.uri.toString() },
                resolution = if (width > 0 && height > 0) "$width × $height" else "Неизвестно",
                sizeFormatted = formatBytes(item.sizeBytes),
                mimeType = item.mimeType,
                dateFormatted = dateStr,
                camera = camera,
                exposure = exposure,
                aperture = aperture,
                iso = iso,
                focalLength = focal,
                gps = gps,
                durationFormatted = if (item.isVideo && item.durationMs > 0L) formatDuration(item.durationMs) else null
            )
        }

    fun decodeBitmapWithExif(context: Context, uri: Uri, maxSide: Int = 2048): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest > maxSide && maxSide > 0) {
                while (longest / (sample * 2) >= maxSide) {
                    sample *= 2
                }
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val orientation = runCatching {
                context.contentResolver.openInputStream(uri)?.use { s ->
                    ExifInterface(s).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: ExifInterface.ORIENTATION_NORMAL
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> return raw
            }
            val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
            if (rotated !== raw) raw.recycle()
            rotated
        }.getOrNull()
    }

    fun compressFormatForExt(ext: String, quality: Int): Bitmap.CompressFormat {
        return when (ext.lowercase()) {
            "png" -> Bitmap.CompressFormat.PNG
            "webp" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                if (quality >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS
                else Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            else -> Bitmap.CompressFormat.JPEG
        }
    }

    suspend fun estimateCompressedBytes(bitmap: Bitmap, formatExt: String, quality: Int): Int =
        withContext(Dispatchers.Default) {
            val baos = ByteArrayOutputStream()
            bitmap.compress(compressFormatForExt(formatExt, quality), quality.coerceIn(10, 100), baos)
            baos.size()
        }

    suspend fun saveEditedBitmap(
        context: Context,
        bitmap: Bitmap,
        originalItem: GalleryMedia,
        formatExt: String,
        quality: Int,
        overwriteOriginal: Boolean
    ): File? = withContext(Dispatchers.IO) {
        val ext = formatExt.lowercase()
        val targetFile: File = if (overwriteOriginal && originalItem.path.isNotBlank() &&
            originalItem.extension.equals(ext, ignoreCase = true)
        ) {
            File(originalItem.path)
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "FastGallery"
            ).apply { mkdirs() }
            val base = originalItem.name.substringBeforeLast('.')
            uniqueFile(dir, "${base}_edit.$ext")
        }

        val ok = runCatching {
            FileOutputStream(targetFile).use { fos ->
                bitmap.compress(compressFormatForExt(ext, quality), quality.coerceIn(10, 100), fos)
            }
            true
        }.getOrDefault(false)

        if (!ok) return@withContext null
        scanPaths(context, listOf(targetFile.absolutePath))
        targetFile
    }

    private fun resolveRestoreTarget(originalPath: String, originalName: String): File {
        if (originalPath.isNotBlank()) {
            val parent = File(originalPath).parentFile
            if (parent != null && (parent.exists() || parent.mkdirs())) {
                return uniqueFile(parent, originalName)
            }
        }
        val fallbackDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "Restored"
        ).apply { mkdirs() }
        return uniqueFile(fallbackDir, originalName)
    }

    fun uniqueFile(dir: File, desiredName: String): File {
        var candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$i$ext")
            i++
        }
        return candidate
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes Б"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${"%.1f".format(kb)} КБ"
    val mb = kb / 1024.0
    if (mb < 1024.0) return "${"%.1f".format(mb)} МБ"
    val gb = mb / 1024.0
    return "${"%.2f".format(gb)} ГБ"
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatFullDate(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Неизвестно"
    return SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("ru", "RU")).format(Date(timestampMs))
}
