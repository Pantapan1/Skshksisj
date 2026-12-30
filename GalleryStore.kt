package com.rl.fastgallery

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

class GalleryStore(context: Context) {

    private val prefs = context.getSharedPreferences("fast_gallery_prefs", Context.MODE_PRIVATE)
    private val dataDir = context.filesDir
    private val trashMetaFile = File(dataDir, "trash_meta.json")
    private val vaultMetaFile = File(dataDir, "vault_meta.json")

    // --- Settings ---

    fun loadSettings(): GallerySettings {
        val themeName = prefs.getString("theme_mode", AppThemeMode.AMOLED.name)
        val accentName = prefs.getString("accent_preset", AccentPreset.INDIGO.name)
        val sortName = prefs.getString("sort_order", SortOrder.DATE_DESC.name)
        return GallerySettings(
            themeMode = runCatching { AppThemeMode.valueOf(themeName ?: "") }.getOrDefault(AppThemeMode.AMOLED),
            useDynamicColors = prefs.getBoolean("use_dynamic", true),
            accentPreset = runCatching { AccentPreset.valueOf(accentName ?: "") }.getOrDefault(AccentPreset.INDIGO),
            gridColumns = prefs.getInt("grid_columns", 3).coerceIn(2, 5),
            tileCornerRadiusDp = prefs.getInt("corner_radius", 4).coerceIn(0, 18),
            gridSpacingDp = prefs.getInt("grid_spacing", 2).coerceIn(0, 8),
            showBadges = prefs.getBoolean("show_badges", true),
            showExtensionBadge = prefs.getBoolean("show_ext_badge", false),
            sortOrder = runCatching { SortOrder.valueOf(sortName ?: "") }.getOrDefault(SortOrder.DATE_DESC),
            deleteToTrash = prefs.getBoolean("delete_to_trash", true),
            trashRetentionDays = prefs.getInt("trash_days", 30),
            showHiddenAlbumsInAlbumsTab = prefs.getBoolean("show_hidden_albums", false),
            slideshowIntervalSec = prefs.getInt("slideshow_sec", 4).coerceIn(2, 15),
            vaultUseBiometric = prefs.getBoolean("vault_bio", true),
            videoAutoLoop = prefs.getBoolean("video_loop", true),
            videoRememberMute = prefs.getBoolean("video_mute", false)
        )
    }

    fun saveSettings(s: GallerySettings) {
        prefs.edit()
            .putString("theme_mode", s.themeMode.name)
            .putBoolean("use_dynamic", s.useDynamicColors)
            .putString("accent_preset", s.accentPreset.name)
            .putInt("grid_columns", s.gridColumns.coerceIn(2, 5))
            .putInt("corner_radius", s.tileCornerRadiusDp.coerceIn(0, 18))
            .putInt("grid_spacing", s.gridSpacingDp.coerceIn(0, 8))
            .putBoolean("show_badges", s.showBadges)
            .putBoolean("show_ext_badge", s.showExtensionBadge)
            .putString("sort_order", s.sortOrder.name)
            .putBoolean("delete_to_trash", s.deleteToTrash)
            .putInt("trash_days", s.trashRetentionDays)
            .putBoolean("show_hidden_albums", s.showHiddenAlbumsInAlbumsTab)
            .putInt("slideshow_sec", s.slideshowIntervalSec.coerceIn(2, 15))
            .putBoolean("vault_bio", s.vaultUseBiometric)
            .putBoolean("video_loop", s.videoAutoLoop)
            .putBoolean("video_mute", s.videoRememberMute)
            .apply()
    }

    // --- Favorites ---

    fun loadFavorites(): Set<String> {
        return readStringSetJson("favorites_json")
    }

    fun saveFavorites(favs: Set<String>) {
        writeStringSetJson("favorites_json", favs)
    }

    // --- Folder Blacklist ---

    fun loadBlacklist(): Set<String> {
        return readStringSetJson("blacklist_json")
    }

    fun saveBlacklist(paths: Set<String>) {
        writeStringSetJson("blacklist_json", paths)
    }

    // --- Virtual Tags & Assignments ---

    fun loadTags(): List<TagItem> {
        val raw = prefs.getString("tags_json", null) ?: return defaultTags()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TagItem(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            colorHex = o.optLong("color", 0xFF6366F1L)
                        )
                    )
                }
            }
        }.getOrElse { defaultTags() }
    }

    private fun defaultTags(): List<TagItem> {
        val seeded = listOf(
            TagItem("tag_ref", "Референсы", 0xFF38BDF8L),
            TagItem("tag_work", "Работа", 0xFF10B981L),
            TagItem("tag_save", "Сохранить", 0xFFF59E0BL)
        )
        saveTags(seeded)
        return seeded
    }

    fun saveTags(tags: List<TagItem>) {
        val arr = JSONArray()
        tags.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("color", t.colorHex)
                }
            )
        }
        prefs.edit().putString("tags_json", arr.toString()).apply()
    }

    fun createTag(name: String, colorHex: Long): TagItem {
        return TagItem(
            id = "tag_" + UUID.randomUUID().toString().take(8),
            name = name.trim(),
            colorHex = colorHex
        )
    }

    fun loadTagAssignments(): Map<String, Set<String>> {
        val raw = prefs.getString("tag_assign_json", null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val arr = obj.getJSONArray(k)
                    val set = mutableSetOf<String>()
                    for (i in 0 until arr.length()) set.add(arr.getString(i))
                    if (set.isNotEmpty()) put(k, set)
                }
            }
        }.getOrDefault(emptyMap())
    }

    fun saveTagAssignments(map: Map<String, Set<String>>) {
        val obj = JSONObject()
        map.forEach { (mediaKey, tagIds) ->
            if (tagIds.isNotEmpty()) {
                val arr = JSONArray()
                tagIds.forEach { arr.put(it) }
                obj.put(mediaKey, arr)
            }
        }
        prefs.edit().putString("tag_assign_json", obj.toString()).apply()
    }

    // --- Trash Metadata ---

    fun loadTrashEntries(): List<TrashEntry> {
        if (!trashMetaFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(trashMetaFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TrashEntry(
                            id = o.getString("id"),
                            storedFileName = o.getString("storedFileName"),
                            originalPath = o.getString("originalPath"),
                            originalName = o.getString("originalName"),
                            mimeType = o.optString("mimeType", "image/*"),
                            isVideo = o.optBoolean("isVideo", false),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            trashedAtMs = o.optLong("trashedAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveTrashEntries(list: List<TrashEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("storedFileName", e.storedFileName)
                    put("originalPath", e.originalPath)
                    put("originalName", e.originalName)
                    put("mimeType", e.mimeType)
                    put("isVideo", e.isVideo)
                    put("sizeBytes", e.sizeBytes)
                    put("trashedAtMs", e.trashedAtMs)
                }
            )
        }
        writeAtomic(trashMetaFile, arr.toString())
    }

    // --- Vault Metadata & PIN Security ---

    fun loadVaultEntries(): List<VaultEntry> {
        if (!vaultMetaFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(vaultMetaFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        VaultEntry(
                            id = o.getString("id"),
                            storedFileName = o.getString("storedFileName"),
                            originalPath = o.getString("originalPath"),
                            originalName = o.getString("originalName"),
                            mimeType = o.optString("mimeType", "image/*"),
                            isVideo = o.optBoolean("isVideo", false),
                            sizeBytes = o.optLong("sizeBytes", 0L),
                            hiddenAtMs = o.optLong("hiddenAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveVaultEntries(list: List<VaultEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("storedFileName", e.storedFileName)
                    put("originalPath", e.originalPath)
                    put("originalName", e.originalName)
                    put("mimeType", e.mimeType)
                    put("isVideo", e.isVideo)
                    put("sizeBytes", e.sizeBytes)
                    put("hiddenAtMs", e.hiddenAtMs)
                }
            )
        }
        writeAtomic(vaultMetaFile, arr.toString())
    }

    fun hasVaultPin(): Boolean = !prefs.getString("vault_pin_hash", null).isNullOrBlank()

    fun setVaultPin(pin: String) {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val salt = Base64.getEncoder().encodeToString(saltBytes)
        val hash = sha256Hex("$salt:$pin")
        prefs.edit()
            .putString("vault_pin_salt", salt)
            .putString("vault_pin_hash", hash)
            .apply()
    }

    fun verifyVaultPin(pin: String): Boolean {
        val salt = prefs.getString("vault_pin_salt", null) ?: return false
        val savedHash = prefs.getString("vault_pin_hash", null) ?: return false
        return sha256Hex("$salt:$pin") == savedHash
    }

    // --- Backup / Restore JSON ---

    fun exportBackupJson(
        settings: GallerySettings,
        favorites: Set<String>,
        blacklist: Set<String>,
        tags: List<TagItem>,
        assignments: Map<String, Set<String>>
    ): String {
        val root = JSONObject()
        root.put("app", "FastGallery")
        root.put("schemaVersion", 1)
        root.put("exportedAtMs", System.currentTimeMillis())

        root.put("settings", JSONObject().apply {
            put("themeMode", settings.themeMode.name)
            put("useDynamicColors", settings.useDynamicColors)
            put("accentPreset", settings.accentPreset.name)
            put("gridColumns", settings.gridColumns)
            put("tileCornerRadiusDp", settings.tileCornerRadiusDp)
            put("gridSpacingDp", settings.gridSpacingDp)
            put("showBadges", settings.showBadges)
            put("showExtensionBadge", settings.showExtensionBadge)
            put("sortOrder", settings.sortOrder.name)
            put("deleteToTrash", settings.deleteToTrash)
            put("trashRetentionDays", settings.trashRetentionDays)
            put("showHiddenAlbumsInAlbumsTab", settings.showHiddenAlbumsInAlbumsTab)
            put("slideshowIntervalSec", settings.slideshowIntervalSec)
            put("vaultUseBiometric", settings.vaultUseBiometric)
            put("videoAutoLoop", settings.videoAutoLoop)
            put("videoRememberMute", settings.videoRememberMute)
        })

        root.put("favorites", JSONArray().apply { favorites.forEach { put(it) } })
        root.put("blacklist", JSONArray().apply { blacklist.forEach { put(it) } })
        root.put("tags", JSONArray().apply {
            tags.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("name", t.name)
                    put("color", t.colorHex)
                })
            }
        })
        root.put("tagAssignments", JSONObject().apply {
            assignments.forEach { (k, v) ->
                put(k, JSONArray().apply { v.forEach { put(it) } })
            }
        })
        return root.toString(2)
    }

    data class BackupData(
        val settings: GallerySettings?,
        val favorites: Set<String>,
        val blacklist: Set<String>,
        val tags: List<TagItem>,
        val assignments: Map<String, Set<String>>
    )

    fun parseBackupJson(rawJson: String): BackupData {
        val root = JSONObject(rawJson)
        val sObj = root.optJSONObject("settings")
        val settings = sObj?.let { o ->
            GallerySettings(
                themeMode = runCatching { AppThemeMode.valueOf(o.optString("themeMode")) }.getOrDefault(AppThemeMode.AMOLED),
                useDynamicColors = o.optBoolean("useDynamicColors", true),
                accentPreset = runCatching { AccentPreset.valueOf(o.optString("accentPreset")) }.getOrDefault(AccentPreset.INDIGO),
                gridColumns = o.optInt("gridColumns", 3).coerceIn(2, 5),
                tileCornerRadiusDp = o.optInt("tileCornerRadiusDp", 4).coerceIn(0, 18),
                gridSpacingDp = o.optInt("gridSpacingDp", 2).coerceIn(0, 8),
                showBadges = o.optBoolean("showBadges", true),
                showExtensionBadge = o.optBoolean("showExtensionBadge", false),
                sortOrder = runCatching { SortOrder.valueOf(o.optString("sortOrder")) }.getOrDefault(SortOrder.DATE_DESC),
                deleteToTrash = o.optBoolean("deleteToTrash", true),
                trashRetentionDays = o.optInt("trashRetentionDays", 30),
                showHiddenAlbumsInAlbumsTab = o.optBoolean("showHiddenAlbumsInAlbumsTab", false),
                slideshowIntervalSec = o.optInt("slideshowIntervalSec", 4).coerceIn(2, 15),
                vaultUseBiometric = o.optBoolean("vaultUseBiometric", true),
                videoAutoLoop = o.optBoolean("videoAutoLoop", true),
                videoRememberMute = o.optBoolean("videoRememberMute", false)
            )
        }

        val favorites = mutableSetOf<String>()
        root.optJSONArray("favorites")?.let { arr ->
            for (i in 0 until arr.length()) favorites.add(arr.getString(i))
        }

        val blacklist = mutableSetOf<String>()
        root.optJSONArray("blacklist")?.let { arr ->
            for (i in 0 until arr.length()) blacklist.add(arr.getString(i))
        }

        val tags = mutableListOf<TagItem>()
        root.optJSONArray("tags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                tags.add(TagItem(o.getString("id"), o.getString("name"), o.optLong("color", 0xFF6366F1L)))
            }
        }

        val assignments = mutableMapOf<String, Set<String>>()
        root.optJSONObject("tagAssignments")?.let { obj ->
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val arr = obj.getJSONArray(k)
                val set = mutableSetOf<String>()
                for (i in 0 until arr.length()) set.add(arr.getString(i))
                if (set.isNotEmpty()) assignments[k] = set
            }
        }

        return BackupData(settings, favorites, blacklist, tags, assignments)
    }

    // --- Helpers ---

    private fun readStringSetJson(key: String): Set<String> {
        val raw = prefs.getString(key, null) ?: return emptySet()
        return runCatching {
            val arr = JSONArray(raw)
            buildSet {
                for (i in 0 until arr.length()) add(arr.getString(i))
            }
        }.getOrDefault(emptySet())
    }

    private fun writeStringSetJson(key: String, set: Set<String>) {
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(target)) {
            target.writeText(content)
            tmp.delete()
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
