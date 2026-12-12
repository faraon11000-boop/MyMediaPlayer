package com.example.mymediaplayer

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class MediaItemModel(
    val id: Long,
    val title: String,
    val uri: Uri,
    val folderName: String,
    val duration: Long,
    val isVideo: Boolean
)

class MediaRepository(private val context: Context) {

    fun getAllMedia(): List<MediaItemModel> {
        val mediaList = mutableListOf<MediaItemModel>()
        mediaList.addAll(queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, isVideo = false))
        mediaList.addAll(queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, isVideo = true))
        return mediaList
    }

    private fun queryMediaStore(collection: Uri, isVideo: Boolean): List<MediaItemModel> {
        val list = mutableListOf<MediaItemModel>()
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.DURATION
        )

        context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val folderCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val durCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val name = cursor.getString(nameCol) ?: "Unknown"
                val folder = cursor.getString(folderCol) ?: "Internal Storage"
                val duration = cursor.getLong(durCol)
                val contentUri = ContentUris.withAppendedId(collection, id)

                list.add(MediaItemModel(id, name, contentUri, folder, duration, isVideo))
            }
        }
        return list
    }

    fun getMediaGroupedByFolder(allMedia: List<MediaItemModel>): Map<String, List<MediaItemModel>> {
        return allMedia.groupBy { it.folderName }
    }
}
package com.example.mymediaplayer

import android.net.Uri

data class MediaItemModel(
    val id: Long,
    val title: String,
    val folderName: String,
    val uri: Uri,
    val isVideo: Boolean
)
