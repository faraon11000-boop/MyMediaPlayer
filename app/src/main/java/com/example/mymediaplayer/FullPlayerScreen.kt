package com.example.mymediaplayer

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale

private const val LYRICS_PREFS_NAME = "saved_song_lyrics_prefs"
private const val UNTIMED_LINE_STEP_MS = 6_500L

private fun lyricsKeyFor(item: MediaItemModel): String = "lyrics_${item.uri}"

private fun loadSavedLyrics(context: Context, item: MediaItemModel): String? {
    val prefs = context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getString(lyricsKeyFor(item), null)?.takeIf { it.isNotBlank() }
}

private fun saveLyricsForSong(context: Context, item: MediaItemModel, rawLyrics: String) {
    val prefs = context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putString(lyricsKeyFor(item), rawLyrics.trim()).apply()
}

private fun formatTimeMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

private fun parseLyricsFallback(raw: String): List<LyricLine> {
    val parsed = try {
        LyricsParser.parse(raw)
    } catch (_: Exception) {
        emptyList()
    }
    if (parsed.isNotEmpty()) return parsed

    return raw.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .mapIndexed { idx, lineText ->
            LyricLine(timeMs = idx * UNTIMED_LINE_STEP_MS, text = lineText)
        }
}

private fun findCurrentLyricLineIndex(lines: List<LyricLine>, effectivePositionMs: Long): Int {
    if (lines.isEmpty()) return -1
    val hasExplicitTimestamps = lines.zipWithNext().any { (a, b) -> b.timeMs - a.timeMs != UNTIMED_LINE_STEP_MS }
    if (hasExplicitTimestamps) {
        val timedIndex = try {
            LyricsParser.getCurrentLineIndex(lines, effectivePositionMs)
        } catch (_: Exception) {
            -1
        }
        if (timedIndex >= 0) return timedIndex
    }
    return (effectivePositionMs.coerceAtLeast(0L) / UNTIMED_LINE_STEP_MS)
        .toInt()
        .coerceIn(0, lines.lastIndex)
}

private fun decodeId3Text(bytes: ByteArray, offset: Int, length: Int, encoding: Int): String {
    if (length <= 0 || offset < 0 || offset + length > bytes.size) return ""
    return when (encoding) {
        0 -> String(bytes, offset, length, Charset.forName("ISO-8859-1"))
        1 -> String(bytes, offset, length, Charsets.UTF_16)
        2 -> String(bytes, offset, length, Charsets.UTF_16BE)
        else -> String(bytes, offset, length, Charsets.UTF_8)
    }.trim('\u0000', ' ', '\r', '\n')
}

private fun findDescriptionTerminator(bytes: ByteArray, start: Int, endExclusive: Int, encoding: Int): Int {
    val isTwoByte = encoding == 1 || encoding == 2
    var i = start
    while (i < endExclusive) {
        if (!isTwoByte) {
            if (bytes[i] == 0.toByte()) return i + 1
            i += 1
        } else {
            if (i + 1 < endExclusive && bytes[i] == 0.toByte() && bytes[i + 1] == 0.toByte()) {
                return i + 2
            }
            i += 2
        }
    }
    return endExclusive
}

private fun extractUslltFromMp3Stream(input: InputStream): String? {
    val header = ByteArray(10)
    if (input.read(header) != 10) return null
    if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
        return null
    }
    val majorVersion = header[3].toInt() and 0xFF
    val flags = header[5].toInt() and 0xFF
    val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
        ((header[7].toInt() and 0x7F) shl 14) or
        ((header[8].toInt() and 0x7F) shl 7) or
        (header[9].toInt() and 0x7F)

    if (tagSize <= 0 || tagSize > 10 * 1024 * 1024) return null

    val tagBytes = ByteArray(tagSize)
    var totalRead = 0
    while (totalRead < tagSize) {
        val read = input.read(tagBytes, totalRead, tagSize - totalRead)
        if (read <= 0) break
        totalRead += read
    }
    if (totalRead < 10) return null

    var pos = 0
    if ((flags and 0x40) != 0 && pos + 4 <= totalRead) {
        val extSize = if (majorVersion == 4) {
            ((tagBytes[pos].toInt() and 0x7F) shl 21) or
                ((tagBytes[pos + 1].toInt() and 0x7F) shl 14) or
                ((tagBytes[pos + 2].toInt() and 0x7F) shl 7) or
                (tagBytes[pos + 3].toInt() and 0x7F)
        } else {
            ((tagBytes[pos].toInt() and 0xFF) shl 24) or
                ((tagBytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((tagBytes[pos + 2].toInt() and 0xFF) shl 8) or
                (tagBytes[pos + 3].toInt() and 0xFF)
        }
        pos += extSize.coerceAtLeast(0)
    }

    while (pos + 10 <= totalRead) {
        val frameId = String(tagBytes, pos, 4, Charsets.ISO_8859_1)
        if (frameId.all { it == '\u0000' }) break

        val frameSize = if (majorVersion == 4) {
            ((tagBytes[pos + 4].toInt() and 0x7F) shl 21) or
                ((tagBytes[pos + 5].toInt() and 0x7F) shl 14) or
                ((tagBytes[pos + 6].toInt() and 0x7F) shl 7) or
                (tagBytes[pos + 7].toInt() and 0x7F)
        } else {
            ((tagBytes[pos + 4].toInt() and 0xFF) shl 24) or
                ((tagBytes[pos + 5].toInt() and 0xFF) shl 16) or
                ((tagBytes[pos + 6].toInt() and 0xFF) shl 8) or
                (tagBytes[pos + 7].toInt() and 0xFF)
        }

        val frameDataStart = pos + 10
        val frameDataEnd = (frameDataStart + frameSize).coerceAtMost(totalRead)
        if (frameSize <= 0 || frameDataEnd <= frameDataStart) {
            pos += 10
            continue
        }

        if (frameId == "USLT" && frameDataEnd - frameDataStart > 5) {
            val encoding = tagBytes[frameDataStart].toInt() and 0xFF
            val descStart = frameDataStart + 4
            val lyricsStart = findDescriptionTerminator(tagBytes, descStart, frameDataEnd, encoding)
            val extracted = decodeId3Text(
                tagBytes,
                lyricsStart,
                frameDataEnd - lyricsStart,
                encoding
            )
            if (extracted.isNotBlank()) {
                return extracted
            }
        }

        pos = frameDataEnd
    }

    return null
}

private suspend fun extractEmbeddedLyrics(context: Context, uri: Uri): String? {
    return withContext(Dispatchers.IO) {
        try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val uslt = extractUslltFromMp3Stream(stream)
                if (!uslt.isNullOrBlank()) return@withContext uslt
            }
        } catch (_: Exception) {
        }

        try {
            val projection = arrayOf(MediaStore.Audio.Media.DATA)
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val dataIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (dataIdx >= 0 && cursor.moveToFirst()) {
                    val filePath = cursor.getString(dataIdx)
                    if (!filePath.isNullOrBlank()) {
                        val basePath = filePath.substringBeforeLast('.')
                        val sidecarFile = listOf(File("$basePath.lrc"), File("$basePath.txt"))
                            .firstOrNull { it.exists() && it.canRead() }
                        if (sidecarFile != null) {
                            val content = sidecarFile.readText().trim()
                            if (content.isNotBlank()) return@withContext content
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val candidateKeys = buildList {
                add(MediaMetadataRetriever.METADATA_KEY_WRITER)
                add(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
                add(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    add(MediaMetadataRetriever.METADATA_KEY_GENRE)
                }
            }
            candidateKeys.firstNotNullOfOrNull { key ->
                val value = retriever.extractMetadata(key)?.trim()
                if (!value.isNullOrBlank() && (value.contains('\n') || value.contains('['))) {
                    value
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}

private fun searchLyricsOnline(context: Context, songTitle: String) {
    val query = Uri.encode("$songTitle Lyrics")
    val searchUri = Uri.parse("https://www.google.com/search?q=$query")
    val intent = Intent(Intent.ACTION_VIEW, searchUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
    }
}

@Composable
fun SongArtworkView(
    context: Context,
    uri: Uri,
    size: Dp,
    cornerRadius: Dp,
    isVideo: Boolean = false,
    fullWidth: Boolean = false
) {
    var bitmap by remember(uri, isVideo) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri, isVideo) {
        bitmap = withContext(Dispatchers.IO) {
            try {
                if (isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.loadThumbnail(uri, Size(512, 512), null)
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        val art = retriever.embeddedPicture
                        if (art != null) {
                            BitmapFactory.decodeByteArray(art, 0, art.size)
                        } else if (isVideo) {
                            retriever.frameAtTime
                        } else {
                            null
                        }
                    } finally {
                        try {
                            retriever.release()
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val mod = if (fullWidth) {
        Modifier
            .fillMaxWidth()
            .height(size)
            .clip(shape)
    } else {
        Modifier
            .size(size)
            .clip(shape)
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = mod
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = mod.background(Color(0xFF102A4C))
        ) {
            Icon(
                imageVector = if (isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                contentDescription = null,
                tint = Color(0xFF7DD3FC),
                modifier = Modifier.size(if (size < 70.dp) 24.dp else 56.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    item: MediaItemModel,
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    currentPositionMs: Long,
    boostPercent: Int,
    onBoostPercentChange: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onClosePlayer: () -> Unit,
    onBackToList: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val clipboardManager = LocalClipboardManager.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var showRightBoostIndicator by remember { mutableStateOf(false) }
    var boostHideCounter by remember { mutableIntStateOf(0) }
    var dragAccumulatedY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(boostHideCounter, showRightBoostIndicator) {
        if (showRightBoostIndicator) {
            delay(3200L)
            showRightBoostIndicator = false
        }
    }

    fun adjustBoostFromRightGesture(deltaY: Float) {
        dragAccumulatedY += (-deltaY)
        val stepPx = 18
