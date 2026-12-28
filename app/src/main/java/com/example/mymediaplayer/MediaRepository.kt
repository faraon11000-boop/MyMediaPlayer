package com.example.mymediaplayer

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MediaItemModel(
    val id: Long,
    val title: String,
    val uri: Uri,
    val folderName: String,
    val durationMs: Long,
    val isVideo: Boolean
)

data class PlaylistModel(
    val id: String,
    val name: String,
    val itemKeys: List<String>
)

fun mediaItemKey(item: MediaItemModel): String = "${item.isVideo}_${item.id}"

fun toExoMediaItem(item: MediaItemModel): MediaItem {
    val metadata = MediaMetadata.Builder()
        .setTitle(item.title)
        .setArtist(item.folderName)
        .build()
    return MediaItem.Builder()
        .setMediaId(mediaItemKey(item))
        .setUri(item.uri)
        .setMediaMetadata(metadata)
        .build()
}

object FolderOrderRepository {
    private const val PREFS_NAME = "folder_orders_prefs"
    private const val KEY_PREFIX = "folder_order_"

    fun loadOrder(context: Context, folderName: String): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("$KEY_PREFIX$folderName", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveOrder(context: Context, folderName: String, orderedKeys: List<String>) {
        val arr = JSONArray()
        orderedKeys.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("$KEY_PREFIX$folderName", arr.toString())
            .apply()
    }

    fun sortItemsForFolder(
        context: Context,
        folderName: String,
        items: List<MediaItemModel>
    ): List<MediaItemModel> {
        val savedOrder = loadOrder(context, folderName)
        if (savedOrder.isEmpty()) return items
        val rank = savedOrder.withIndex().associate { (idx, key) -> key to idx }
        return items.sortedWith(compareBy { rank[mediaItemKey(it)] ?: Int.MAX_VALUE })
    }
}

object PlaylistRepository {
    private const val PREFS_NAME = "playlists_prefs"
    private const val KEY_PLAYLISTS_JSON = "playlists_json"

    fun loadPlaylists(context: Context): List<PlaylistModel> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PLAYLISTS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: "قائمة"
                    val keysArr = obj.optJSONArray("items") ?: JSONArray()
                    val keys = buildList {
                        for (j in 0 until keysArr.length()) {
                            keysArr.optString(j).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                    add(PlaylistModel(id = id, name = name, itemKeys = keys))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun savePlaylists(context: Context, playlists: List<PlaylistModel>) {
        val arr = JSONArray()
        playlists.forEach { pl ->
            val keysArr = JSONArray()
            pl.itemKeys.forEach { keysArr.put(it) }
            val obj = JSONObject().apply {
                put("id", pl.id)
                put("name", pl.name)
                put("items", keysArr)
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PLAYLISTS_JSON, arr.toString())
            .apply()
    }

    fun createPlaylist(context: Context, name: String): List<PlaylistModel> {
        val trimmed = name.trim()
        val current = loadPlaylists(context)
        if (trimmed.isEmpty()) return current
        val updated = current + PlaylistModel(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            itemKeys = emptyList()
        )
        savePlaylists(context, updated)
        return updated
    }

    fun renamePlaylist(context: Context, playlistId: String, newName: String): List<PlaylistModel> {
        val trimmed = newName.trim()
        val current = loadPlaylists(context)
        if (trimmed.isEmpty()) return current
        val updated = current.map { if (it.id == playlistId) it.copy(name = trimmed) else it }
        savePlaylists(context, updated)
        return updated
    }

    fun deletePlaylist(context: Context, playlistId: String): List<PlaylistModel> {
        val updated = loadPlaylists(context).filterNot { it.id == playlistId }
        savePlaylists(context, updated)
        return updated
    }

    fun toggleItemInPlaylist(context: Context, playlistId: String, itemKey: String): List<PlaylistModel> {
        val updated = loadPlaylists(context).map { pl ->
            if (pl.id != playlistId) {
                pl
            } else {
                val nextKeys = if (itemKey in pl.itemKeys) {
                    pl.itemKeys - itemKey
                } else {
                    pl.itemKeys + itemKey
                }
                pl.copy(itemKeys = nextKeys)
            }
        }
        savePlaylists(context, updated)
        return updated
    }

    fun removeItemFromPlaylist(context: Context, playlistId: String, itemKey: String): List<PlaylistModel> {
        val updated = loadPlaylists(context).map { pl ->
            if (pl.id == playlistId) pl.copy(itemKeys = pl.itemKeys - itemKey) else pl
        }
        savePlaylists(context, updated)
        return updated
    }

    fun reorderPlaylistItems(
        context: Context,
        playlistId: String,
        orderedKeys: List<String>
    ): List<PlaylistModel> {
        val updated = loadPlaylists(context).map { pl ->
            if (pl.id == playlistId) pl.copy(itemKeys = orderedKeys) else pl
        }
        savePlaylists(context, updated)
        return updated
    }
}

object MediaRepository {

    fun loadAllMedia(context: Context): List<MediaItemModel> {
        val result = mutableListOf<MediaItemModel>()
        result.addAll(queryMedia(context, isVideo = false))
        result.addAll(queryMedia(context, isVideo = true))
        return result.sortedBy { it.title.lowercase() }
    }

    private fun queryMedia(context: Context, isVideo: Boolean): List<MediaItemModel> {
        val list = mutableListOf<MediaItemModel>()
        val collectionUri = if (isVideo) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
        }

        val idColumn = MediaStore.MediaColumns._ID
        val titleColumn = MediaStore.MediaColumns.TITLE
        val displayNameColumn = MediaStore.MediaColumns.DISPLAY_NAME
        val durationColumn = MediaStore.MediaColumns.DURATION
        val bucketColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
        } else {
            MediaStore.MediaColumns.DATA
        }

        val projection = arrayOf(
            idColumn,
            titleColumn,
            displayNameColumn,
            durationColumn,
            bucketColumn
        )

        try {
            context.contentResolver.query(
                collectionUri,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(idColumn)
                val titleIdx = cursor.getColumnIndexOrThrow(titleColumn)
                val nameIdx = cursor.getColumnIndexOrThrow(displayNameColumn)
                val durationIdx = cursor.getColumnIndexOrThrow(durationColumn)
                val bucketIdx = cursor.getColumnIndexOrThrow(bucketColumn)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val rawTitle = cursor.getString(titleIdx)
                    val displayName = cursor.getString(nameIdx)
                    val title = when {
                        !rawTitle.isNullOrBlank() -> rawTitle
                        !displayName.isNullOrBlank() -> displayName.substringBeforeLast('.')
                        else -> "ملف بدون اسم"
                    }

                    val durationMs = cursor.getLong(durationIdx).coerceAtLeast(0L)
                    val rawBucket = cursor.getString(bucketIdx)
                    val folderName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        rawBucket?.takeIf { it.isNotBlank() } ?: if (isVideo) "فيديو" else "صوت"
                    } else {
                        rawBucket
                            ?.substringBeforeLast('/')
                            ?.substringAfterLast('/')
                            ?.takeIf { it.isNotBlank() }
                            ?: if (isVideo) "فيديو" else "صوت"
                    }

                    val contentUri = ContentUris.withAppendedId(collectionUri, id)
                    list.add(
                        MediaItemModel(
                            id = id,
                            title = title,
                            uri = contentUri,
                            folderName = folderName,
                            durationMs = durationMs,
                            isVideo = isVideo
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }

        return list
    }
}
