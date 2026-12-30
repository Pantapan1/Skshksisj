package com.rl.fastgallery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

data class CleanerScanResult(
    val exactGroups: List<DuplicateGroup>,
    val similarGroups: List<DuplicateGroup>,
    val largeFiles: List<GalleryMedia>
)

object DuplicateFinder {

    suspend fun scan(
        context: Context,
        items: List<GalleryMedia>,
        onProgress: (Float, String) -> Unit
    ): CleanerScanResult = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext CleanerScanResult(emptyList(), emptyList(), emptyList())
        }

        // 1. Exact duplicates (size bucket -> quick head+tail hash -> full SHA-256)
        onProgress(0.05f, "Группировка по размеру…")
        val sizeBuckets = items.filter { it.sizeBytes > 0L }.groupBy { it.sizeBytes }.filter { it.value.size > 1 }
        val exactGroups = mutableListOf<DuplicateGroup>()
        val totalBucketFiles = sizeBuckets.values.sumOf { it.size }.coerceAtLeast(1)
        var processed = 0

        sizeBuckets.forEach { (size, bucket) ->
            val quickBuckets = bucket.groupBy { item ->
                processed++
                if (processed % 15 == 0) {
                    onProgress(0.05f + 0.40f * (processed.toFloat() / totalBucketFiles), "Быстрый хэш ($processed/$totalBucketFiles)…")
                }
                quickHash(context, item)
            }.filter { it.key != null && it.value.size > 1 }

            quickBuckets.values.forEach { candidates ->
                val fullBuckets = candidates.groupBy { fullSha256(context, it) }
                    .filter { it.key != null && it.value.size > 1 }
                fullBuckets.forEach { (hash, dupes) ->
                    exactGroups.add(
                        DuplicateGroup(
                            id = "exact_${hash?.take(12)}",
                            label = "Точная копия · ${formatBytes(size)} · ${dupes.size} шт.",
                            items = dupes.sortedByDescending { it.sortTimestampMs }
                        )
                    )
                }
            }
        }
        exactGroups.sortByDescending { g -> (g.items.size - 1) * (g.items.firstOrNull()?.sizeBytes ?: 0L) }

        // 2. Similar images via 8x8 dHash (skipping videos & already-exact duplicates)
        val exactMemberKeys = exactGroups.flatMap { g -> g.items.drop(1).map { it.mediaKey } }.toSet()
        val images = items.filter { !it.isVideo && !it.isGif && !exactMemberKeys.contains(it.mediaKey) }.take(1200)
        val dHashes = mutableListOf<Pair<GalleryMedia, Long>>()

        images.forEachIndexed { idx, img ->
            if (idx % 12 == 0) {
                onProgress(0.45f + 0.48f * (idx.toFloat() / images.size.coerceAtLeast(1)), "Анализ похожих фото ($idx/${images.size})…")
            }
            computeDHash(context, img)?.let { h -> dHashes.add(img to h) }
        }

        val visited = BooleanArray(dHashes.size)
        val similarGroups = mutableListOf<DuplicateGroup>()
        for (i in dHashes.indices) {
            if (visited[i]) continue
            val cluster = mutableListOf(dHashes[i].first)
            val baseHash = dHashes[i].second
            visited[i] = true
            for (j in i + 1 until dHashes.size) {
                if (visited[j]) continue
                val dist = java.lang.Long.bitCount(baseHash xor dHashes[j].second)
                if (dist <= 6) {
                    visited[j] = true
                    cluster.add(dHashes[j].first)
                }
            }
            if (cluster.size > 1) {
                similarGroups.add(
                    DuplicateGroup(
                        id = "sim_${i}_${cluster.first().id}",
                        label = "Похожие · ${cluster.size} шт.",
                        items = cluster.sortedByDescending { it.width * it.height }
                    )
                )
            }
        }

        // 3. Large files
        onProgress(0.96f, "Сортировка тяжёлых файлов…")
        val largeFiles = items.sortedByDescending { it.sizeBytes }.take(80)

        onProgress(1f, "Готово")
        CleanerScanResult(
            exactGroups = exactGroups,
            similarGroups = similarGroups,
            largeFiles = largeFiles
        )
    }

    private fun quickHash(context: Context, item: GalleryMedia): String? {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val chunk = 32 * 1024
            val f = if (item.path.isNotBlank()) File(item.path) else null
            if (f != null && f.exists() && f.canRead() && f.length() > chunk * 2L) {
                RandomAccessFile(f, "r").use { raf ->
                    val buf = ByteArray(chunk)
                    val read1 = raf.read(buf)
                    if (read1 > 0) md.update(buf, 0, read1)
                    raf.seek(f.length() - chunk)
                    val read2 = raf.read(buf)
                    if (read2 > 0) md.update(buf, 0, read2)
                }
            } else {
                val stream: InputStream = context.contentResolver.openInputStream(item.uri) ?: return null
                stream.use { s ->
                    val buf = ByteArray(chunk)
                    val read = s.read(buf)
                    if (read > 0) md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun fullSha256(context: Context, item: GalleryMedia): String? {
        return runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val f = if (item.path.isNotBlank()) File(item.path) else null
            val stream: InputStream = if (f != null && f.exists() && f.canRead()) {
                f.inputStream()
            } else {
                context.contentResolver.openInputStream(item.uri) ?: return null
            }
            stream.use { s ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val read = s.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private fun computeDHash(context: Context, item: GalleryMedia): Long? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(item.uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 64 && bounds.outHeight / (sample * 2) >= 64) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = context.contentResolver.openInputStream(item.uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val scaled = Bitmap.createScaledBitmap(decoded, 9, 8, true)
            if (scaled !== decoded) decoded.recycle()

            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val p1 = scaled.getPixel(x, y)
                    val p2 = scaled.getPixel(x + 1, y)
                    val l1 = (((p1 shr 16) and 0xFF) * 299 + ((p1 shr 8) and 0xFF) * 587 + (p1 and 0xFF) * 114)
                    val l2 = (((p2 shr 16) and 0xFF) * 299 + ((p2 shr 8) and 0xFF) * 587 + (p2 and 0xFF) * 114)
                    if (l1 > l2) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            scaled.recycle()
            hash
        }.getOrNull()
    }
}
