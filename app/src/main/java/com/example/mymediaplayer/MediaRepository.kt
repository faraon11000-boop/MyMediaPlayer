package com.example.mymediaplayer

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class MediaItemModel(
    val id: Long,
    val title: String,
    val uri: Uri,
    val folderName: String,
    val durationMs: Long,
    val isVideo: Boolean
)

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
