package com.example.mymediaplayer

import android.Manifest
import android.content.ContentUris
import android.content.pm.PackageManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private const val MIN_BOOST_PERCENT = 100
private const val MAX_BOOST_PERCENT = 250
private const val BOOST_PREFS_NAME = "audio_boost_prefs"
private const val KEY_BOOST_PERCENT = "boost_percent"

class MainActivity : ComponentActivity() {

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var activeAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(BOOST_PREFS_NAME, MODE_PRIVATE)
        val initialBoost = prefs.getInt(KEY_BOOST_PERCENT, MIN_BOOST_PERCENT)
            .coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)

        setContent {
            var boostPercent by remember { mutableIntStateOf(initialBoost) }
            var hasPermission by remember { mutableStateOf(hasMediaPermissions()) }
            var mediaItems by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
            var currentIndex by remember { mutableIntStateOf(-1) }
            var showFullPlayer by remember { mutableStateOf(false) }
            var isPlaying by remember { mutableStateOf(false) }
            var currentPositionMs by remember { mutableLongStateOf(0L) }

            val exoPlayer = remember {
                ExoPlayer.Builder(this@MainActivity).build()
            }

            fun applyStereoBoost(sessionId: Int, percent: Int) {
                val clamped = percent.coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)
                prefs.edit().putInt(KEY_BOOST_PERCENT, clamped).apply()

                if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return

                try {
                    if (loudnessEnhancer == null || activeAudioSessionId != sessionId) {
                        loudnessEnhancer?.release()
                        loudnessEnhancer = LoudnessEnhancer(sessionId)
                        activeAudioSessionId = sessionId
                    }
                    // تضخيم متوازن يحافظ على قنوات Stereo دون تحويل إلى Mono
                    val extraPercent = (clamped - MIN_BOOST_PERCENT).coerceAtLeast(0)
                    val gainMilliBels = (extraPercent * 24).coerceIn(0, 3600)
                    loudnessEnhancer?.setTargetGain(gainMilliBels)
                    loudnessEnhancer?.enabled = extraPercent > 0
                } catch (_: Exception) {
                }
            }

            DisposableEffect(exoPlayer) {
                val listener = object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        applyStereoBoost(audioSessionId, boostPercent)
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                        applyStereoBoost(exoPlayer.audioSessionId, boostPercent)
                    }
                }
                exoPlayer.addListener(listener)

                onDispose {
                    exoPlayer.removeListener(listener)
                    try {
                        loudnessEnhancer?.release()
                    } catch (_: Exception) {
                    }
                    loudnessEnhancer = null
                    exoPlayer.release()
                }
            }

            LaunchedEffect(boostPercent, exoPlayer.audioSessionId) {
                applyStereoBoost(exoPlayer.audioSessionId, boostPercent)
            }

            LaunchedEffect(hasPermission) {
                if (hasPermission) {
                    mediaItems = loadLocalMedia(this@MainActivity)
                }
            }

            LaunchedEffect(isPlaying, showFullPlayer) {
                while (isPlaying || showFullPlayer) {
                    currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    delay(250L)
                }
            }

            fun playAtIndex(index: Int, openFull: Boolean) {
                if (index !in mediaItems.indices) return
                val target = mediaItems[index]
                currentIndex = index
                exoPlayer.setMediaItem(MediaItem.fromUri(target.uri))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
                applyStereoBoost(exoPlayer.audioSessionId, boostPercent)
                if (openFull) {
                    showFullPlayer = true
                }
            }

            val currentItem = mediaItems.getOrNull(currentIndex)

            if (showFullPlayer && currentItem != null) {
                BackHandler {
                    showFullPlayer = false
                }

                FullPlayerScreen(
                    item = currentItem,
                    exoPlayer = exoPlayer,
                    isPlaying = isPlaying,
                    currentPositionMs = currentPositionMs,
                    boostPercent = boostPercent,
                    onBoostPercentChange = { nextBoost ->
                        val clamped = nextBoost.coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)
                        boostPercent = clamped
                        applyStereoBoost(exoPlayer.audioSessionId, clamped)
                    },
                    onTogglePlayPause = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    },
                    onPlayPrevious = {
                        if (mediaItems.isNotEmpty()) {
                            val prev = if (currentIndex <= 0) mediaItems.lastIndex else currentIndex - 1
                            playAtIndex(prev, openFull = true)
                        }
                    },
                    onPlayNext = {
                        if (mediaItems.isNotEmpty()) {
                            val next = if (currentIndex >= mediaItems.lastIndex) 0 else currentIndex + 1
                            playAtIndex(next, openFull = true)
                        }
                    },
                    onClosePlayer = {
                        exoPlayer.pause()
                        showFullPlayer = false
                    },
                    onBackToList = {
                        showFullPlayer = false
                    }
                )
            } else {
                MediaLibraryScreen(
                    hasPermission = hasPermission,
                    items = mediaItems,
                    currentIndex = currentIndex,
                    onRequestPermission = {
                        requestMediaPermissions()
                        hasPermission = hasMediaPermissions()
                    },
                    onSelectItem = { idx ->
                        playAtIndex(idx, openFull = true)
                    }
                )
            }
        }
    }

    private fun hasMediaPermissions(): Boolean {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return required.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestMediaPermissions() {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(required)
    }
}

@Composable
private fun MediaLibraryScreen(
    hasPermission: Boolean,
    items: List<MediaItemModel>,
    currentIndex: Int,
    onRequestPermission: () -> Unit,
    onSelectItem: (Int) -> Unit
) {
    val context = LocalContext.current

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050E1C))
            .navigationBarsPadding(),
        color = Color(0xFF050E1C)
    ) {
        if (!hasPermission) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "يلزم منح صلاحية الوصول للملفات الصوتية والفيديو",
                    color = Color(0xFFF8FAFC),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(14.dp))
                Button(onClick = onRequestPermission) {
                    Text("منح الصلاحية")
                }
            }
            return@Surface
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(items) { index, item ->
                val isSelected = index == currentIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            color = if (isSelected) Color(0xFF123561) else Color(0xFF0B2242),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(10.dp)
                ) {
                    SongArtworkView(
                        context = context,
                        uri = item.uri,
                        size = 52.dp,
                        cornerRadius = 10.dp,
                        isVideo = item.isVideo
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.title,
                            color = Color(0xFFF8FAFC),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.folderName,
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = { onSelectItem(index) }) {
                        Icon(
                            imageVector = if (item.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("تشغيل")
                    }
                }
            }
        }
    }
}

private suspend fun loadLocalMedia(activity: ComponentActivity): List<MediaItemModel> {
    return withContext(Dispatchers.IO) {
        val results = mutableListOf<MediaItemModel>()

        val audioProjection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA
        )
        activity.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            audioProjection,
            null,
            null,
            "${MediaStore.Audio.Media.TITLE} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
            val titleIdx = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val durationIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else "Audio"
                val durationMs = if (durationIdx >= 0) cursor.getLong(durationIdx).coerceAtLeast(0L) else 0L
                val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                val folder = path.takeIf { it.isNotBlank() }?.let { File(it).parentFile?.name } ?: "Audio"
                results.add(
                    MediaItemModel(
                        id = id,
                        uri = uri,
                        title = title.ifBlank { "Audio" },
                        folderName = folder,
                        durationMs = durationMs,
                        isVideo = false
                    )
                )
            }
        }

        val videoProjection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATA
        )
        activity.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            videoProjection,
            null,
            null,
            "${MediaStore.Video.Media.TITLE} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(MediaStore.Video.Media._ID)
            val titleIdx = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
            val durationIdx = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
            val dataIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
            while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else "Video"
                val durationMs = if (durationIdx >= 0) cursor.getLong(durationIdx).coerceAtLeast(0L) else 0L
                val path = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                val folder = path.takeIf { it.isNotBlank() }?.let { File(it).parentFile?.name } ?: "Video"
                results.add(
                    MediaItemModel(
                        id = id,
                        uri = uri,
                        title = title.ifBlank { "Video" },
                        folderName = folder,
                        durationMs = durationMs,
                        isVideo = true
                    )
                )
            }
        }

        results
    }
}
