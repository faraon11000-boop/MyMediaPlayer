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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale

private const val LYRICS_PREFS_NAME = "saved_song_lyrics_prefs"
private const val UNTIMED_LINE_STEP_MS = 7_200L
private const val DEFAULT_INTRO_OFFSET_MS = -12_000L
private const val MIN_BOOST_PERCENT = 100
private const val MAX_BOOST_PERCENT = 250

private fun lyricsKeyFor(item: MediaItemModel): String = "lyrics_${item.uri}"

private fun loadSavedLyrics(context: Context, item: MediaItemModel): String? =
    context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(lyricsKeyFor(item), null)
        ?.takeIf { it.isNotBlank() }

private fun saveLyricsForSong(context: Context, item: MediaItemModel, rawLyrics: String) {
    context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(lyricsKeyFor(item), rawLyrics.trim('\u0000', ' ', '\r', '\n'))
        .apply()
}

fun formatTimeMs(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
}

fun formatCountdownSeconds(sec: Int): String {
    val safe = sec.coerceAtLeast(0)
    val mins = safe / 60
    val rem = safe % 60
    return String.format(Locale.US, "%02d:%02d", mins, rem)
}

fun syncQueueMoveInPlayer(
    exoPlayer: Player?,
    oldKeys: List<String>,
    fromIndex: Int,
    toIndex: Int
) {
    if (exoPlayer == null || fromIndex == toIndex) return
    val isLoaded = exoPlayer.mediaItemCount == oldKeys.size &&
        oldKeys.indices.all { idx -> exoPlayer.getMediaItemAt(idx).mediaId == oldKeys[idx] }
    if (isLoaded &&
        fromIndex in 0 until exoPlayer.mediaItemCount &&
        toIndex in 0 until exoPlayer.mediaItemCount
    ) {
        exoPlayer.moveMediaItem(fromIndex, toIndex)
    }
}

@Composable
fun whiteTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    cursorColor = Color(0xFF38BDF8),
    focusedBorderColor = Color(0xFF38BDF8),
    unfocusedBorderColor = Color(0xFF64748B),
    focusedLabelColor = Color(0xFF38BDF8),
    unfocusedLabelColor = Color(0xFFCBD5E1),
    focusedPlaceholderColor = Color(0xFF94A3B8),
    unfocusedPlaceholderColor = Color(0xFF94A3B8)
)

@Composable
fun DraggableMediaItemsColumn(
    context: Context,
    items: List<MediaItemModel>,
    currentMediaKey: String?,
    dragEnabled: Boolean = true,
    showActionButtons: Boolean = true,
    isPlaylistMode: Boolean = false,
    onItemClick: (MediaItemModel) -> Unit = {},
    onAddToPlaylist: ((MediaItemModel) -> Unit)? = null,
    onRemoveFromPlaylist: ((MediaItemModel) -> Unit)? = null,
    onMoveItem: (oldKeys: List<String>, fromIndex: Int, toIndex: Int) -> Unit,
    onReorderFinished: (orderedItems: List<MediaItemModel>) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var localItems by remember { mutableStateOf(items) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var draggingOffsetY by remember { mutableFloatStateOf(0f) }

    val latestOnMoveItem by rememberUpdatedState(onMoveItem)
    val latestOnReorderFinished by rememberUpdatedState(onReorderFinished)
    val latestDragEnabled by rememberUpdatedState(dragEnabled)

    LaunchedEffect(items, draggingKey) {
        if (draggingKey == null) {
            localItems = items
        }
    }

    fun trySwap(key: String) {
        val currentInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        val centerY = currentInfo.offset + currentInfo.size / 2f + draggingOffsetY
        val targetInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { other ->
            other.key != key && centerY >= other.offset && centerY <= other.offset + other.size
        } ?: return

        val fromIdx = currentInfo.index
        val toIdx = targetInfo.index
        if (fromIdx !in localItems.indices || toIdx !in localItems.indices || fromIdx == toIdx) return

        val oldKeys = localItems.map { mediaItemKey(it) }
        val firstIdx = listState.firstVisibleItemIndex
        val firstOffset = listState.firstVisibleItemScrollOffset

        localItems = localItems.toMutableList().apply {
            add(toIdx, removeAt(fromIdx))
        }
        draggingOffsetY -= (targetInfo.offset - currentInfo.offset)

        if (fromIdx == firstIdx || toIdx == firstIdx) {
            listState.requestScrollToItem(firstIdx, firstOffset)
        }
        latestOnMoveItem(oldKeys, fromIdx, toIdx)
    }

    LaunchedEffect(draggingKey) {
        while (draggingKey != null) {
            val key = draggingKey ?: break
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
            if (info != null) {
                val top = info.offset + draggingOffsetY
                val bottom = top + info.size
                val viewportStart = listState.layoutInfo.viewportStartOffset
                val viewportEnd = listState.layoutInfo.viewportEndOffset
                val scrollDelta = when {
                    top < viewportStart + 48f && listState.canScrollBackward -> -14f
                    bottom > viewportEnd - 48f && listState.canScrollForward -> 14f
                    else -> 0f
                }
                if (scrollDelta != 0f) {
                    val consumed = listState.scrollBy(scrollDelta)
                    if (consumed != 0f) {
                        draggingOffsetY += consumed
                        trySwap(key)
                    }
                }
            }
            delay(16L)
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 2.dp, bottom = 12.dp),
            modifier = modifier.pointerInput(listState) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        if (!latestDragEnabled) return@detectDragGesturesAfterLongPress
                        val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                            offset.y.toInt() in info.offset..(info.offset + info.size)
                        }
                        if (hit != null) {
                            draggingKey = hit.key as? String
                            draggingOffsetY = 0f
                        }
                    },
                    onDragEnd = {
                        if (draggingKey != null) {
                            draggingKey = null
                            draggingOffsetY = 0f
                            latestOnReorderFinished(localItems)
                        }
                    },
                    onDragCancel = {
                        if (draggingKey != null) {
                            draggingKey = null
                            draggingOffsetY = 0f
                            latestOnReorderFinished(localItems)
                        }
                    },
                    onDrag = { change, dragAmount ->
                        if (!latestDragEnabled) return@detectDragGesturesAfterLongPress
                        val key = draggingKey ?: return@detectDragGesturesAfterLongPress
                        change.consume()
                        draggingOffsetY += dragAmount.y
                        trySwap(key)
                    }
                )
            }
        ) {
            itemsIndexed(localItems, key = { _, item -> mediaItemKey(item) }) { _, item ->
                val key = mediaItemKey(item)
                val isDragging = key == draggingKey
                val isSelected = key == currentMediaKey

                Surface(
                    color = when {
                        isDragging -> Color(0xFF174B87)
                        isSelected -> Color(0xB3133B6E)
                        else -> Color(0x660B2242)
                    },
                    tonalElevation = if (isDragging) 10.dp else 0.dp,
                    shadowElevation = if (isDragging) 8.dp else 0.dp,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) draggingOffsetY else 0f
                            scaleX = if (isDragging) 1.02f else 1f
                            scaleY = if (isDragging) 1.02f else 1f
                        }
                        .clickable(enabled = draggingKey == null) {
                            onItemClick(item)
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = if (showActionButtons) 9.dp else 8.dp)
                    ) {
                        SongArtworkView(
                            context = context,
                            uri = item.uri,
                            size = if (showActionButtons) 52.dp else 44.dp,
                            cornerRadius = if (showActionButtons) 11.dp else 10.dp,
                            isVideo = item.isVideo
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = if (showActionButtons) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFF8FAFC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Start
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (item.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = Color(0xFF7DD3FC),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "${item.folderName} • ${formatTimeMs(item.durationMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (showActionButtons) {
                            if (isPlaylistMode && onRemoveFromPlaylist != null) {
                                IconButton(
                                    onClick = { onRemoveFromPlaylist(item) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "إزالة من القائمة",
                                        tint = Color(0xFFF87171)
                                    )
                                }
                            } else if (onAddToPlaylist != null) {
                                IconButton(
                                    onClick = { onAddToPlaylist(item) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                        contentDescription = "إضافة لقائمة",
                                        tint = Color(0xFF7DD3FC)
                                    )
                                }
                            }
                        }

                        if (dragEnabled) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(width = 32.dp, height = 44.dp)
                                    .pointerInput(key) {
                                        detectDragGestures(
                                            onDragStart = {
                                                draggingKey = key
                                                draggingOffsetY = 0f
                                            },
                                            onDragEnd = {
                                                if (draggingKey == key) {
                                                    draggingKey = null
                                                    draggingOffsetY = 0f
                                                    latestOnReorderFinished(localItems)
                                                }
                                            },
                                            onDragCancel = {
                                                if (draggingKey == key) {
                                                    draggingKey = null
                                                    draggingOffsetY = 0f
                                                    latestOnReorderFinished(localItems)
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                if (draggingKey == key) {
                                                    draggingOffsetY += dragAmount.y
                                                    trySwap(key)
                                                }
                                            }
                                        )
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DragHandle,
                                    contentDescription = "اسحب لإعادة الترتيب",
                                    tint = if (isDragging) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReorderPlaylistDialog(
    context: Context,
    playlist: PlaylistModel,
    allMedia: List<MediaItemModel>,
    exoPlayer: Player?,
    onPlaylistsChanged: (List<PlaylistModel>) -> Unit,
    onDismiss: () -> Unit
) {
    val mediaByKey = remember(allMedia) {
        allMedia.associateBy { mediaItemKey(it) }
    }
    val playlistItems = remember(playlist, mediaByKey) {
        playlist.itemKeys.mapNotNull { mediaByKey[it] }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Color(0xFF0C2342),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(
                    text = "ترتيب: ${playlist.name}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "اسحب من علامة ≡ للأعلى أو الأسفل لتغيير ترتيب التشغيل",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF7DD3FC)
                    )
                    if (playlistItems.isEmpty()) {
                        Text(
                            text = "لا توجد ملفات في هذه القائمة",
                            color = Color(0xFF94A3B8),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        DraggableMediaItemsColumn(
                            context = context,
                            items = playlistItems,
                            currentMediaKey = exoPlayer?.currentMediaItem?.mediaId,
                            dragEnabled = true,
                            showActionButtons = false,
                            onMoveItem = { oldKeys, fromIdx, toIdx ->
                                syncQueueMoveInPlayer(exoPlayer, oldKeys, fromIdx, toIdx)
                            },
                            onReorderFinished = { orderedItems ->
                                val orderedKeys = orderedItems.map { mediaItemKey(it) }
                                onPlaylistsChanged(
                                    PlaylistRepository.reorderPlaylistItems(context, playlist.id, orderedKeys)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = onDismiss) {
                    Text("تم")
                }
            }
        )
    }
}

private fun parseLyricsFallback(raw: String): List<LyricLine> {
    val parsed = runCatching { LyricsParser.parse(raw) }.getOrDefault(emptyList())
    if (parsed.isNotEmpty()) return parsed
    return raw.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .mapIndexed { idx, lineText -> LyricLine(timeMs = idx * UNTIMED_LINE_STEP_MS, text = lineText) }
}

private fun findCurrentLyricLineIndex(lines: List<LyricLine>, effectivePositionMs: Long): Int {
    if (lines.isEmpty()) return -1
    val hasExplicitTimestamps = lines.zipWithNext().any { (a, b) -> b.timeMs - a.timeMs != UNTIMED_LINE_STEP_MS }
    if (hasExplicitTimestamps) {
        val timedIndex = runCatching { LyricsParser.getCurrentLineIndex(lines, effectivePositionMs) }.getOrDefault(-1)
        if (timedIndex >= 0) return timedIndex
    }
    return (effectivePositionMs.coerceAtLeast(0L) / UNTIMED_LINE_STEP_MS).toInt().coerceIn(0, lines.lastIndex)
}

private fun decodeId3Text(bytes: ByteArray, offset: Int, length: Int, encoding: Int): String {
    if (length <= 0 || offset < 0 || offset + length > bytes.size) return ""
    val charset = when (encoding) {
        0 -> Charset.forName("ISO-8859-1")
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }
    return String(bytes, offset, length, charset).trim('\u0000', ' ', '\r', '\n')
}

private fun findDescriptionTerminator(bytes: ByteArray, start: Int, endExclusive: Int, encoding: Int): Int {
    val isTwoByte = encoding == 1 || encoding == 2
    var i = start
    while (i < endExclusive) {
        if (!isTwoByte) {
            if (bytes[i] == 0.toByte()) return i + 1
            i += 1
        } else {
            if (i + 1 < endExclusive && bytes[i] == 0.toByte() && bytes[i + 1] == 0.toByte()) return i + 2
            i += 2
        }
    }
    return endExclusive
}

private fun extractUslltFromMp3Stream(input: InputStream): String? {
    val header = ByteArray(10)
    if (input.read(header) != 10) return null
    if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) return null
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
            ((tagBytes[pos].toInt() and 0x7F) shl 21) or ((tagBytes[pos + 1].toInt() and 0x7F) shl 14) or
                ((tagBytes[pos + 2].toInt() and 0x7F) shl 7) or (tagBytes[pos + 3].toInt() and 0x7F)
        } else {
            ((tagBytes[pos].toInt() and 0xFF) shl 24) or ((tagBytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((tagBytes[pos + 2].toInt() and 0xFF) shl 8) or (tagBytes[pos + 3].toInt() and 0xFF)
        }
        pos += extSize.coerceAtLeast(0)
    }

    while (pos + 10 <= totalRead) {
        val frameId = String(tagBytes, pos, 4, Charsets.ISO_8859_1)
        if (frameId.all { it == '\u0000' }) break
        val frameSize = if (majorVersion == 4) {
            ((tagBytes[pos + 4].toInt() and 0x7F) shl 21) or ((tagBytes[pos + 5].toInt() and 0x7F) shl 14) or
                ((tagBytes[pos + 6].toInt() and 0x7F) shl 7) or (tagBytes[pos + 7].toInt() and 0x7F)
        } else {
            ((tagBytes[pos + 4].toInt() and 0xFF) shl 24) or ((tagBytes[pos + 5].toInt() and 0xFF) shl 16) or
                ((tagBytes[pos + 6].toInt() and 0xFF) shl 8) or (tagBytes[pos + 7].toInt() and 0xFF)
        }
        val frameDataStart = pos + 10
        val frameDataEnd = (frameDataStart + frameSize).coerceAtMost(totalRead)
        if (frameSize <= 0 || frameDataEnd <= frameDataStart) {
            pos += 10
            continue
        }
        if (frameId == "USLT" && frameDataEnd - frameDataStart > 5) {
            val encoding = tagBytes[frameDataStart].toInt() and 0xFF
            val lyricsStart = findDescriptionTerminator(tagBytes, frameDataStart + 4, frameDataEnd, encoding)
            val extracted = decodeId3Text(tagBytes, lyricsStart, frameDataEnd - lyricsStart, encoding)
            if (extracted.isNotBlank()) return extracted
        }
        pos = frameDataEnd
    }
    return null
}

private suspend fun extractEmbeddedLyrics(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { extractUslltFromMp3Stream(it) }
    }.getOrNull()?.let { if (it.isNotBlank()) return@withContext it }

    runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            if (idx >= 0 && cursor.moveToFirst()) {
                val basePath = cursor.getString(idx)?.substringBeforeLast('.')
                val sidecar = basePath?.let { p -> listOf(File("$p.lrc"), File("$p.txt")).firstOrNull { it.exists() && it.canRead() } }
                val text = sidecar?.readText()?.trim()
                if (!text.isNullOrBlank()) return@withContext text
            }
        }
    }

    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        val keys = buildList {
            add(MediaMetadataRetriever.METADATA_KEY_WRITER)
            add(MediaMetadataRetriever.METADATA_KEY_AUTHOR)
            add(MediaMetadataRetriever.METADATA_KEY_COMPOSER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) add(MediaMetadataRetriever.METADATA_KEY_GENRE)
        }
        keys.firstNotNullOfOrNull { key ->
            retriever.extractMetadata(key)?.trim()?.takeIf { it.isNotBlank() && ('\n' in it || '[' in it) }
        }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

private fun searchLyricsOnline(context: Context, songTitle: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode("$songTitle Lyrics")}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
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
                        retriever.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                            ?: if (isVideo) retriever.frameAtTime else null
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val mod = if (fullWidth) Modifier.fillMaxWidth().height(size).clip(shape) else Modifier.size(size).clip(shape)
    val bmp = bitmap
    if (bmp != null) {
        Image(bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = mod)
    } else {
        Box(contentAlignment = Alignment.Center, modifier = mod.background(Color(0xFF102A4C))) {
            Icon(
                imageVector = if (isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                contentDescription = null,
                tint = Color(0xFF7DD3FC),
                modifier = Modifier.size(if (size < 70.dp) 24.dp else 56.dp)
            )
        }
    }
}

@Composable
fun SleepTimerDialog(
    remainingSec: Int?,
    onDismiss: () -> Unit
) {
    var customMinutesText by remember { mutableStateOf("") }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Color(0xFF0C2342),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text("مؤقت إيقاف المشغل", fontWeight = FontWeight.Bold)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (remainingSec != null) {
                        Text(
                            text = "الوقت المتبقي: ${formatCountdownSeconds(remainingSec)}",
                            color = Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(5, 10, 15).forEach { min ->
                            OutlinedButton(
                                onClick = {
                                    PlaybackStateBridge.startSleepTimer(min)
                                    onDismiss()
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("$min د", maxLines = 1, softWrap = false, color = Color.White)
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(30, 45, 60).forEach { min ->
                            OutlinedButton(
                                onClick = {
                                    PlaybackStateBridge.startSleepTimer(min)
                                    onDismiss()
                                },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("$min د", maxLines = 1, softWrap = false, color = Color.White)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = customMinutesText,
                        onValueChange = { input ->
                            customMinutesText = input.filter { it.isDigit() }.take(3)
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("أو اكتب عدد الدقائق") },
                        colors = whiteTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val customMin = customMinutesText.toIntOrNull()
                        if (customMin != null && customMin > 0) {
                            PlaybackStateBridge.startSleepTimer(customMin)
                        }
                        onDismiss()
                    },
                    enabled = (customMinutesText.toIntOrNull() ?: 0) > 0
                ) {
                    Text("تشغيل المؤقت")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (remainingSec != null) {
                        TextButton(onClick = {
                            PlaybackStateBridge.cancelSleepTimer()
                            onDismiss()
                        }) {
                            Text("إلغاء المؤقت", color = Color(0xFFF87171))
                        }
                    }
                    TextButton(onClick = onDismiss) {
                        Text("إغلاق", color = Color(0xFF94A3B8))
                    }
                }
            }
        )
    }
}

@Composable
fun AddToPlaylistDialog(
    context: Context,
    item: MediaItemModel,
    playlists: List<PlaylistModel>,
    allMedia: List<MediaItemModel> = emptyList(),
    exoPlayer: Player? = null,
    onPlaylistsChanged: (List<PlaylistModel>) -> Unit,
    onDismiss: () -> Unit
) {
    var newPlaylistName by remember { mutableStateOf("") }
    var reorderTargetPlaylistId by remember { mutableStateOf<String?>(null) }
    val itemKey = mediaItemKey(item)

    val reorderTarget = remember(playlists, reorderTargetPlaylistId) {
        playlists.firstOrNull { it.id == reorderTargetPlaylistId }
    }

    if (reorderTarget != null) {
        ReorderPlaylistDialog(
            context = context,
            playlist = reorderTarget,
            allMedia = allMedia,
            exoPlayer = exoPlayer,
            onPlaylistsChanged = onPlaylistsChanged,
            onDismiss = { reorderTargetPlaylistId = null }
        )
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = Color(0xFF0C2342),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFE2E8F0),
            title = {
                Text(
                    text = "إضافة إلى قائمة تشغيل",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = newPlaylistName,
                            onValueChange = { newPlaylistName = it },
                            singleLine = true,
                            placeholder = { Text("اسم قائمة جديدة...") },
                            colors = whiteTextFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        FilledIconButton(
                            onClick = {
                                if (newPlaylistName.isNotBlank()) {
                                    val createdList = PlaylistRepository.createPlaylist(context, newPlaylistName)
                                    val newest = createdList.lastOrNull()
                                    val finalList = if (newest != null) {
                                        PlaylistRepository.toggleItemInPlaylist(context, newest.id, itemKey)
                                    } else {
                                        createdList
                                    }
                                    onPlaylistsChanged(finalList)
                                    newPlaylistName = ""
                                }
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = Color(0xFF38BDF8),
                                contentColor = Color(0xFF04101E)
                            )
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "إنشاء")
                        }
                    }

                    if (playlists.isEmpty()) {
                        Text(
                            text = "لا توجد قوائم بعد. أنشئ قائمة جديدة بالأعلى.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(playlists, key = { _, pl -> pl.id }) { _, pl ->
                                val isAdded = itemKey in pl.itemKeys
                                Surface(
                                    color = Color(0x660B2242),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onPlaylistsChanged(
                                                PlaylistRepository.toggleItemInPlaylist(context, pl.id, itemKey)
                                            )
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 6.dp)
                                    ) {
                                        Checkbox(
                                            checked = isAdded,
                                            onCheckedChange = {
                                                onPlaylistsChanged(
                                                    PlaylistRepository.toggleItemInPlaylist(context, pl.id, itemKey)
                                                )
                                            }
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pl.name,
                                                color = Color(0xFFF8FAFC),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${pl.itemKeys.size} ملف",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF94A3B8)
                                            )
                                        }
                                        if (pl.itemKeys.size >= 2 && allMedia.isNotEmpty()) {
                                            IconButton(
                                                onClick = { reorderTargetPlaylistId = pl.id },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DragHandle,
                                                    contentDescription = "ترتيب القائمة",
                                                    tint = Color(0xFF7DD3FC)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = onDismiss) {
                    Text("تم")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayerScreen(
    item: MediaItemModel,
    exoPlayer: Player,
    isPlaying: Boolean,
    currentPositionMs: Long,
    boostPercent: Int,
    onBoostPercentChange: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onClosePlayer: () -> Unit,
    onBackToList: () -> Unit,
    allMedia: List<MediaItemModel> = emptyList(),
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val clipboardManager = LocalClipboardManager.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val timerRemainingSec by PlaybackStateBridge.sleepTimerRemainingSec.collectAsState()
    var showTimerDialog by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf(PlaylistRepository.loadPlaylists(context)) }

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
        dragAccumulatedY += -deltaY
        val stepPx = 18f
        if (kotlin.math.abs(dragAccumulatedY) >= stepPx) {
            val steps = (dragAccumulatedY / stepPx).toInt()
            dragAccumulatedY -= steps * stepPx
            onBoostPercentChange((boostPercent + steps * 5).coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT))
            showRightBoostIndicator = true
            boostHideCounter += 1
        }
    }

    if (showTimerDialog) {
        SleepTimerDialog(
            remainingSec = timerRemainingSec,
            onDismiss = { showTimerDialog = false }
        )
    }

    if (showPlaylistDialog) {
        AddToPlaylistDialog(
            context = context,
            item = item,
            playlists = playlists,
            allMedia = allMedia,
            exoPlayer = exoPlayer,
            onPlaylistsChanged = { playlists = it },
            onDismiss = { showPlaylistDialog = false }
        )
    }

    if (item.isVideo && isLandscape) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer; useController = true } },
                update = { it.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 14.dp)
                    .background(Color(0x99071B36), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                IconButton(onClick = onBackToList) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "العودة", tint = Color.White)
                }
                IconButton(onClick = onPlayPrevious) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "السابق", tint = Color(0xFF7DD3FC))
                }
                FilledIconButton(
                    onClick = onTogglePlayPause,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF04101E)),
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "تشغيل/إيقاف")
                }
                IconButton(onClick = onPlayNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "التالي", tint = Color(0xFF7DD3FC))
                }
                if (onToggleFavorite != null) {
                    IconButton(onClick = onToggleFavorite) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "مفضلة",
                            tint = if (isFavorite) Color(0xFFF43F5E) else Color.White
                        )
                    }
                }
                IconButton(onClick = { showTimerDialog = true }) {
                    Icon(
                        Icons.Default.Timer,
                        contentDescription = "المؤقت",
                        tint = if (timerRemainingSec != null) Color(0xFF38BDF8) else Color.White
                    )
                }
            }
        }
        return
    }

    var savedLyricsText by remember(item.uri) { mutableStateOf(loadSavedLyrics(context, item)) }
    var lyricsOffsetMs by remember(item.uri) { mutableLongStateOf(DEFAULT_INTRO_OFFSET_MS) }

    LaunchedEffect(item.uri) {
        if (savedLyricsText.isNullOrBlank() && !item.isVideo) {
            extractEmbeddedLyrics(context, item.uri)?.let { savedLyricsText = it }
        }
    }

    var showPasteDialog by remember { mutableStateOf(false) }
    var draftLyrics by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val parsedLyrics = remember(savedLyricsText) {
        if (item.isVideo) emptyList() else savedLyricsText?.takeIf { it.isNotBlank() }?.let { parseLyricsFallback(it) } ?: emptyList()
    }
    val hasLyrics = parsedLyrics.isNotEmpty()
    val activeLineIndex = remember((currentPositionMs + lyricsOffsetMs).coerceAtLeast(0L), parsedLyrics) {
        if (hasLyrics) findCurrentLyricLineIndex(parsedLyrics, (currentPositionMs + lyricsOffsetMs).coerceAtLeast(0L)) else -1
    }
    val durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L

    val infiniteTransition = rememberInfiniteTransition(label = "disc_rotation")
    val discAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart),
        label = "disc_angle"
    )
    val bgBrush = Brush.verticalGradient(listOf(Color(0xFF071B36), Color(0xFF0B2952), Color(0xFF050E1C)))

    if (showPasteDialog && !item.isVideo) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            AlertDialog(
                onDismissRequest = { showPasteDialog = false },
                containerColor = Color(0xFF0C2342),
                titleContentColor = Color(0xFFF8FAFC),
                textContentColor = Color(0xFFE2E8F0),
                title = { Text("إضافة وحفظ Lyrics", textAlign = TextAlign.Right) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val clip = clipboardManager.getText()?.text
                                if (!clip.isNullOrBlank()) { draftLyrics = clip; statusMessage = "تم لصق Lyrics من الحافظة" }
                                else statusMessage = "الحافظة فارغة حالياً"
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("لصق من الحافظة", maxLines = 1, softWrap = false)
                        }
                        OutlinedTextField(
                            value = draftLyrics,
                            onValueChange = { draftLyrics = it },
                            placeholder = { Text("الصق أو اكتب Lyrics هنا...") },
                            colors = whiteTextFieldColors(),
                            modifier = Modifier.fillMaxWidth().height(190.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        if (draftLyrics.isNotBlank()) {
                            saveLyricsForSong(context, item, draftLyrics)
                            savedLyricsText = draftLyrics.trim()
                            lyricsOffsetMs = DEFAULT_INTRO_OFFSET_MS
                            showPasteDialog = false
                            statusMessage = "تم حفظ Lyrics بنجاح"
                        }
                    }) { Text("حفظ", maxLines = 1, softWrap = false) }
                },
                dismissButton = {
                    TextButton(onClick = { showPasteDialog = false }) {
                        Text("إلغاء", color = Color(0xFF94A3B8), maxLines = 1, softWrap = false)
                    }
                }
            )
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                Surface(
                    color = Color(0xE60B2242),
                    contentColor = Color(0xFFF8FAFC),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        IconButton(
                            onClick = onBackToList,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color(0xFF7DD3FC))
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TextButton(
                                onClick = { showTimerDialog = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Timer,
                                    contentDescription = "مؤقت",
                                    tint = if (timerRemainingSec != null) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = timerRemainingSec?.let { formatCountdownSeconds(it) } ?: "المؤقت",
                                    color = if (timerRemainingSec != null) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }

                            if (onToggleFavorite != null) {
                                IconButton(
                                    onClick = onToggleFavorite,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = "مفضلة",
                                        tint = if (isFavorite) Color(0xFFF43F5E) else Color(0xFFCBD5E1)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    playlists = PlaylistRepository.loadPlaylists(context)
                                    showPlaylistDialog = true
                                },
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                    contentDescription = "إضافة لقائمة",
                                    tint = Color(0xFF7DD3FC)
                                )
                            }

                            IconButton(
                                onClick = onClosePlayer,
                                modifier = Modifier.size(38.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "إغلاق المشغل",
                                    tint = Color(0xFFF87171)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().background(bgBrush).padding(innerPadding)) {
                if (item.isVideo) {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AndroidView(
                            factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer; useController = true } },
                            update = { it.player = exoPlayer },
                            modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        SimplePlaybackBlock(exoPlayer, isPlaying, currentPositionMs, durationMs, false, onTogglePlayPause, onPlayPrevious, onPlayNext)
                    }
                } else if (isLandscape) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(modifier = Modifier.fillMaxSize().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                modifier = Modifier.weight(1.15f).fillMaxHeight().verticalScroll(rememberScrollState()),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                RotatingVinylDisc(context, item.uri, if (isPlaying) discAngle else 0f, 148.dp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                SimplePlaybackBlock(exoPlayer, isPlaying, currentPositionMs, durationMs, true, onTogglePlayPause, onPlayPrevious, onPlayNext)
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Surface(color = Color(0x800A2242), shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    SmoothLyricsSection(
                                        hasLyrics = hasLyrics,
                                        parsedLyrics = parsedLyrics,
                                        activeLineIndex = activeLineIndex,
                                        lyricsOffsetMs = lyricsOffsetMs,
                                        onAdjustOffset = { deltaMs -> lyricsOffsetMs += deltaMs },
                                        statusMessage = statusMessage,
                                        onSearchOnline = { searchLyricsOnline(context, item.title) },
                                        onOpenPasteDialog = {
                                            val clip = clipboardManager.getText()?.text
                                            draftLyrics = if (!clip.isNullOrBlank()) clip else (savedLyricsText ?: "")
                                            showPasteDialog = true
                                        },
                                        onClearSavedLyrics = {
                                            context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE).edit().remove(lyricsKeyFor(item)).apply()
                                            savedLyricsText = null
                                            lyricsOffsetMs = DEFAULT_INTRO_OFFSET_MS
                                            statusMessage = "تم حذف Lyrics المحفوظة"
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        SongArtworkView(context, item.uri, 285.dp, 18.dp, fullWidth = true)
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.folderName, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
                        Spacer(modifier = Modifier.height(4.dp))
                        SimplePlaybackBlock(exoPlayer, isPlaying, currentPositionMs, durationMs, false, onTogglePlayPause, onPlayPrevious, onPlayNext)
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(color = Color(0x800A2242), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                            SmoothLyricsSection(
                                hasLyrics = hasLyrics,
                                parsedLyrics = parsedLyrics,
                                activeLineIndex = activeLineIndex,
                                lyricsOffsetMs = lyricsOffsetMs,
                                onAdjustOffset = { deltaMs -> lyricsOffsetMs += deltaMs },
                                statusMessage = statusMessage,
                                onSearchOnline = { searchLyricsOnline(context, item.title) },
                                onOpenPasteDialog = {
                                    val clip = clipboardManager.getText()?.text
                                    draftLyrics = if (!clip.isNullOrBlank()) clip else (savedLyricsText ?: "")
                                    showPasteDialog = true
                                },
                                onClearSavedLyrics = {
                                    context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE).edit().remove(lyricsKeyFor(item)).apply()
                                    savedLyricsText = null
                                    lyricsOffsetMs = DEFAULT_INTRO_OFFSET_MS
                                    statusMessage = "تم حذف Lyrics المحفوظة"
                                }
                            )
                        }
                    }
                }

                val handleTopPadding = if (isLandscape) 24.dp else 235.dp
                val barTopPadding = if (isLandscape) 16.dp else 165.dp

                if (!showRightBoostIndicator) {
                    Surface(
                        color = Color(0x99081C36),
                        shape = RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = handleTopPadding)
                            .clickable { showRightBoostIndicator = true; boostHideCounter += 1 }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { dragAccumulatedY = 0f; showRightBoostIndicator = true; boostHideCounter += 1 },
                                    onDragEnd = { dragAccumulatedY = 0f; boostHideCounter += 1 },
                                    onDragCancel = { dragAccumulatedY = 0f; boostHideCounter += 1 },
                                    onDrag = { change, dragAmount -> change.consume(); adjustBoostFromRightGesture(dragAmount.y) }
                                )
                            }
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 6.dp, vertical = 14.dp)) {
                            Icon(Icons.Default.VolumeUp, contentDescription = "زيادة الصوت", tint = Color(0xFF38BDF8), modifier = Modifier.size(18.dp))
                            Text("${boostPercent.coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)}%", style = MaterialTheme.typography.labelSmall, color = Color(0xFFE2E8F0))
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showRightBoostIndicator,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(350)),
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = barTopPadding, end = 10.dp)
                ) {
                    val clampedBoost = boostPercent.coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)
                    val progress = (clampedBoost - MIN_BOOST_PERCENT) / (MAX_BOOST_PERCENT - MIN_BOOST_PERCENT).toFloat()
                    val barHeight = if (isLandscape) 170.dp else 235.dp

                    Surface(color = Color(0xF5081C36), shape = RoundedCornerShape(16.dp), tonalElevation = 8.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
                            Icon(Icons.Default.VolumeUp, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
                            Box(
                                contentAlignment = Alignment.BottomCenter,
                                modifier = Modifier
                                    .width(38.dp)
                                    .height(barHeight)
                                    .pointerInput(Unit) {
                                        detectTapGestures { offset ->
                                            val ratio = 1f - (offset.y / size.height.toFloat().coerceAtLeast(1f))
                                            onBoostPercentChange((MIN_BOOST_PERCENT + ratio.coerceIn(0f, 1f) * (MAX_BOOST_PERCENT - MIN_BOOST_PERCENT)).toInt())
                                            boostHideCounter += 1
                                        }
                                    }
                                    .pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = { boostHideCounter += 1 },
                                            onDragEnd = { boostHideCounter += 1 },
                                            onDragCancel = { boostHideCounter += 1 },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val ratio = 1f - (change.position.y / size.height.toFloat().coerceAtLeast(1f))
                                                onBoostPercentChange((MIN_BOOST_PERCENT + ratio.coerceIn(0f, 1f) * (MAX_BOOST_PERCENT - MIN_BOOST_PERCENT)).toInt())
                                                boostHideCounter += 1
                                            }
                                        )
                                    }
                            ) {
                                Box(Modifier.width(9.dp).fillMaxHeight().clip(RoundedCornerShape(4.5.dp)).background(Color(0x337DD3FC)))
                                Box(Modifier.width(9.dp).fillMaxHeight(progress.coerceIn(0.03f, 1f)).clip(RoundedCornerShape(4.5.dp)).background(Color(0xFF38BDF8)))
                            }
                            Text("$clampedBoost%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFFF8FAFC))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RotatingVinylDisc(context: Context, uri: Uri, rotationDegrees: Float, discSize: Dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(discSize)
            .rotate(rotationDegrees)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(Color(0xFF0A192F), Color(0xFF112D54), Color(0xFF06101E))))
            .border(3.dp, Color(0xFF38BDF8), CircleShape)
    ) {
        SongArtworkView(context = context, uri = uri, size = discSize * 0.65f, cornerRadius = discSize * 0.325f)
        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(0xFF071324)).border(1.5.dp, Color(0xFFE0F2FE), CircleShape))
    }
}

@Composable
private fun SimplePlaybackBlock(
    exoPlayer: Player,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    compact: Boolean = false,
    onTogglePlayPause: () -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var scrubFraction by remember { mutableStateOf<Float?>(null) }
    val liveFraction = if (durationMs > 0L) (currentPositionMs.coerceIn(0L, safeDuration).toFloat() / safeDuration).coerceIn(0f, 1f) else 0f
    val displayFraction = scrubFraction ?: liveFraction

    fun seekFromLtrX(xPx: Float, widthPx: Float) {
        val ratio = (xPx / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        scrubFraction = ratio
        exoPlayer.seekTo((ratio * safeDuration).toLong())
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 22.dp else 30.dp)
                    .pointerInput(safeDuration) {
                        detectTapGestures { offset -> seekFromLtrX(offset.x, size.width.toFloat()); scrubFraction = null }
                    }
                    .pointerInput(safeDuration) {
                        detectHorizontalDragGestures(
                            onDragStart = { seekFromLtrX(it.x, size.width.toFloat()) },
                            onDragEnd = { scrubFraction = null },
                            onDragCancel = { scrubFraction = null },
                            onHorizontalDrag = { change, _ -> change.consume(); seekFromLtrX(change.position.x, size.width.toFloat()) }
                        )
                    }
            ) {
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(2.5.dp)).background(Color(0x337DD3FC)))
                Box(Modifier.fillMaxWidth(displayFraction).height(5.dp).clip(RoundedCornerShape(2.5.dp)).background(Color(0xFF38BDF8)))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTimeMs((displayFraction * safeDuration).toLong()), style = MaterialTheme.typography.labelSmall, color = Color(0xFFCBD5E1))
                Text(formatTimeMs(durationMs), style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
            }
        }
        Spacer(modifier = Modifier.height(if (compact) 2.dp else 4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPlayPrevious, modifier = Modifier.size(if (compact) 42.dp else 48.dp)) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "السابق", tint = Color(0xFF7DD3FC))
            }
            FilledIconButton(
                onClick = onTogglePlayPause,
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFF38BDF8), contentColor = Color(0xFF04101E)),
                modifier = Modifier.size(if (compact) 44.dp else 50.dp)
            ) {
                Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "تشغيل/إيقاف")
            }
            IconButton(onClick = onPlayNext, modifier = Modifier.size(if (compact) 42.dp else 48.dp)) {
                Icon(Icons.Default.SkipNext, contentDescription = "التالي", tint = Color(0xFF7DD3FC))
            }
        }
    }
}

@Composable
private fun SmoothLyricsSection(
    hasLyrics: Boolean,
    parsedLyrics: List<LyricLine>,
    activeLineIndex: Int,
    lyricsOffsetMs: Long,
    onAdjustOffset: (Long) -> Unit,
    statusMessage: String?,
    onSearchOnline: () -> Unit,
    onOpenPasteDialog: () -> Unit,
    onClearSavedLyrics: () -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(activeLineIndex, hasLyrics) {
        if (hasLyrics && activeLineIndex in parsedLyrics.indices) {
            runCatching { listState.animateScrollToItem((activeLineIndex - 1).coerceAtLeast(0)) }
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            Text("Lyrics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color(0xFF7DD3FC), textAlign = TextAlign.Right, modifier = Modifier.weight(1f))
            if (hasLyrics) {
                TextButton(onClick = { onAdjustOffset(-1_000L) }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.height(30.dp)) {
                    Text("-1s", style = MaterialTheme.typography.labelSmall, color = Color(0xFFCBD5E1))
                }
                Text("${if (lyricsOffsetMs >= 0) "+" else ""}${lyricsOffsetMs / 1000}s", style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8))
                TextButton(onClick = { onAdjustOffset(1_000L) }, contentPadding = PaddingValues(horizontal = 6.dp), modifier = Modifier.height(30.dp)) {
                    Text("+1s", style = MaterialTheme.typography.labelSmall, color = Color(0xFFCBD5E1))
                }
                IconButton(onClick = onOpenPasteDialog, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "تعديل Lyrics", tint = Color(0xFF7DD3FC))
                }
                IconButton(onClick = onClearSavedLyrics, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "حذف Lyrics", tint = Color(0xFFF87171))
                }
            }
        }
        if (statusMessage != null) {
            Text(statusMessage, style = MaterialTheme.typography.labelSmall, color = Color(0xFF38BDF8), textAlign = TextAlign.Right, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp))
        }
        if (hasLyrics) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(parsedLyrics) { index, line ->
                    val isCurrent = index == activeLineIndex
                    Text(
                        text = line.text,
                        style = if (isCurrent) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                        color = if (isCurrent) Color(0xFF38BDF8) else Color(0xFFE2E8F0),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("لا توجد Lyrics محفوظة لهذه الأغنية", style = MaterialTheme.typography.bodyMedium, color = Color(0xFFCBD5E1), textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = onSearchOnline, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7), contentColor = Color.White)) {
                        Icon(Icons.Default.Search, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("بحث عن Lyrics", maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(onClick = onOpenPasteDialog, colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF133B6E), contentColor = Color(0xFFE0F2FE))) {
                        Icon(Icons.Default.Add, contentDescription = "لصق Lyrics")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("لصق وحفظ", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
