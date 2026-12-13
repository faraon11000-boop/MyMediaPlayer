package com.example.mymediaplayer

import android.net.Uri

data class MediaItemModel(
    val id: Long,
    val title: String,
    val uri: Uri,
    val folderName: String,
    val duration: Long,
    val isVideo: Boolean
)
