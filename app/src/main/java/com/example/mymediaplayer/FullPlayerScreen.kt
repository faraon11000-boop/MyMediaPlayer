package com.example.mymediaplayer

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
            LyricLine(timeMs = idx * 4_000L, text = lineText)
        }
}

private fun findCurrentLyricLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    val timedIndex = try {
        LyricsParser.getCurrentLineIndex(lines, positionMs)
    } catch (_: Exception) {
        -1
    }
    if (timedIndex >= 0) return timedIndex
    return (positionMs / 4_000L).toInt().coerceIn(0, lines.lastIndex)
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
            delay(1600L)
            showRightBoostIndicator = false
        }
    }

    fun adjustBoostFromRightGesture(deltaY: Float) {
        dragAccumulatedY += (-deltaY)
        val stepPx = 18f
        if (kotlin.math.abs(dragAccumulatedY) >= stepPx) {
            val steps = (dragAccumulatedY / stepPx).toInt()
            dragAccumulatedY -= steps * stepPx
            val nextPercent = (boostPercent + steps * 5).coerceIn(100, 200)
            onBoostPercentChange(nextPercent)
            showRightBoostIndicator = true
            boostHideCounter += 1
        }
    }

    if (item.isVideo && isLandscape) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                update = { playerView ->
                    playerView.player = exoPlayer
                },
                modifier = Modifier.fillMaxSize()
            )

            IconButton(
                onClick = onBackToList,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(14.dp)
                    .background(Color(0x99000000), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "العودة",
                    tint = Color.White
                )
            }
        }
        return
    }

    var savedLyricsText by remember(item.uri) {
        mutableStateOf(loadSavedLyrics(context, item))
    }

    LaunchedEffect(item.uri) {
        if (savedLyricsText.isNullOrBlank() && !item.isVideo) {
            val embedded = extractEmbeddedLyrics(context, item.uri)
            if (!embedded.isNullOrBlank()) {
                savedLyricsText = embedded
            }
        }
    }

    var showPasteDialog by remember { mutableStateOf(false) }
    var draftLyrics by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val parsedLyrics = remember(savedLyricsText) {
        if (item.isVideo) emptyList()
        else savedLyricsText?.takeIf { it.isNotBlank() }?.let { parseLyricsFallback(it) } ?: emptyList()
    }
    val hasLyrics = parsedLyrics.isNotEmpty()
    val activeLineIndex = remember(currentPositionMs, parsedLyrics) {
        if (hasLyrics) findCurrentLyricLineIndex(parsedLyrics, currentPositionMs) else -1
    }

    val rawDuration = exoPlayer.duration
    val durationMs = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) rawDuration else 0L

    val infiniteTransition = rememberInfiniteTransition(label = "disc_rotation")
    val discAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "disc_angle"
    )
    val effectiveRotation = if (isPlaying) discAngle else 0f

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF071B36),
            Color(0xFF0B2952),
            Color(0xFF050E1C)
        )
    )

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
                                if (!clip.isNullOrBlank()) {
                                    draftLyrics = clip
                                    statusMessage = "تم لصق Lyrics من الحافظة"
                                } else {
                                    statusMessage = "الحافظة فارغة حالياً"
                                }
                            }
                        ) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("لصق من الحافظة", maxLines = 1, softWrap = false)
                        }

                        OutlinedTextField(
                            value = draftLyrics,
                            onValueChange = { draftLyrics = it },
                            placeholder = { Text("الصق أو اكتب Lyrics هنا...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (draftLyrics.isNotBlank()) {
                                saveLyricsForSong(context, item, draftLyrics)
                                savedLyricsText = draftLyrics.trim()
                                showPasteDialog = false
                                statusMessage = "تم حفظ Lyrics بنجاح"
                            }
                        }
                    ) {
                        Text("حفظ", maxLines = 1, softWrap = false)
                    }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .clickable { onBackToList() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color(0xFF7DD3FC)
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgBrush)
                    .padding(innerPadding)
            ) {
                if (item.isVideo) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = true
                                }
                            },
                            update = { playerView ->
                                playerView.player = exoPlayer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF8FAFC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        SimplePlaybackBlock(
                            exoPlayer = exoPlayer,
                            isPlaying = isPlaying,
                            currentPositionMs = currentPositionMs,
                            durationMs = durationMs,
                            onTogglePlayPause = onTogglePlayPause,
                            onPlayPrevious = onPlayPrevious,
                            onPlayNext = onPlayNext
                        )
                    }
                } else if (isLandscape) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1.1f)
                                    .fillMaxHeight(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                RotatingVinylDisc(
                                    context = context,
                                    uri = item.uri,
                                    rotationDegrees = effectiveRotation,
                                    discSize = 195.dp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFF8FAFC),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                SimplePlaybackBlock(
                                    exoPlayer = exoPlayer,
                                    isPlaying = isPlaying,
                                    currentPositionMs = currentPositionMs,
                                    durationMs = durationMs,
                                    onTogglePlayPause = onTogglePlayPause,
                                    onPlayPrevious = onPlayPrevious,
                                    onPlayNext = onPlayNext
                                )
                            }

                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                Surface(
                                    color = Color(0x800A2242),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                ) {
                                    SmoothLyricsSection(
                                        hasLyrics = hasLyrics,
                                        parsedLyrics = parsedLyrics,
                                        activeLineIndex = activeLineIndex,
                                        statusMessage = statusMessage,
                                        onSearchOnline = { searchLyricsOnline(context, item.title) },
                                        onOpenPasteDialog = {
                                            val clip = clipboardManager.getText()?.text
                                            draftLyrics = if (!clip.isNullOrBlank()) clip else (savedLyricsText ?: "")
                                            showPasteDialog = true
                                        },
                                        onClearSavedLyrics = {
                                            val prefs = context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE)
                                            prefs.edit().remove(lyricsKeyFor(item)).apply()
                                            savedLyricsText = null
                                            statusMessage = "تم حذف Lyrics المحفوظة"
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SongArtworkView(
                            context = context,
                            uri = item.uri,
                            size = 285.dp,
                            cornerRadius = 18.dp,
                            fullWidth = true
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF8FAFC),
                            maxLines = 1,
                            
