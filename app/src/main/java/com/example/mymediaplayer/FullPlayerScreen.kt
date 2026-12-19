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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
        .putString(lyricsKeyFor(item), rawLyrics.trim())
        .apply()
}

private fun formatTimeMs(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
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

    if (item.isVideo && isLandscape) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer; useController = true } },
                update = { it.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                        OutlinedButton(onClick = {
                            val clip = clipboardManager.getText()?.text
                            if (!clip.isNullOrBlank()) { draftLyrics = clip; statusMessage = "تم لصق Lyrics من الحافظة" }
                            else statusMessage = "الحافظة فارغة حالياً"
                        }) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("لصق من الحافظة", maxLines = 1, softWrap = false)
                        }
                        OutlinedTextField(
                            value = draftLyrics,
                            onValueChange = { draftLyrics = it },
                            placeholder = { Text("الصق أو اكتب Lyrics هنا...") },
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
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().clickable { onBackToList() }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color(0xFF7DD3FC))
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
                                    SmoothLyricsSection(hasLyrics, parsedLyrics, activeLineIndex, lyricsOffsetMs, { lyricsOffsetMs += it }, statusMessage, { searchLyricsOnline(context, item.title) }, {
                                        val clip = clipboardManager.getText()?.text
                                        draftLyrics = if (!clip.isNullOrBlank()) clip else (savedLyricsText ?: "")
                                        showPasteDialog = true
                                    }, {
                                        context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE).edit().remove(lyricsKeyFor(item)).apply()
                                        savedLyricsText = null
                                        lyricsOffsetMs = DEFAULT_INTRO_OFFSET_MS
                                        statusMessage = "تم حذف Lyrics المحفوظة"
                                    })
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
                            SmoothLyricsSection(hasLyrics, parsedLyrics, activeLineIndex, lyricsOffsetMs, { lyricsOffsetMs += it }, statusMessage, { searchLyricsOnline(context, item.title) }, {
                                val clip = clipboardManager.getText()?.text
                                draftLyrics = if (!clip.isNullOrBlank()) clip else (savedLyricsText ?: "")
                                showPasteDialog = true
                            }, {
                                context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE).edit().remove(lyricsKeyFor(item)).apply()
                                savedLyricsText = null
                                lyricsOffsetMs = DEFAULT_INTRO_OFFSET_MS
                                statusMessage = "تم حذف Lyrics المحفوظة"
                            })
                        }
                    }
                }

                val handleTopPadding = if (isLandscape) 24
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
        .putString(lyricsKeyFor(item), rawLyrics.trim())
        .apply()
}

private fun formatTimeMs(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.US, "%02d:%02d", totalSeconds / 60L, totalSeconds % 60L)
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

    if (item.isVideo && isLandscape) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx -> PlayerView(ctx).apply { player = exoPlayer; useController = true } },
                update = { it.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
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
                        OutlinedButton(onClick = {
                            val clip = clipboardManager.getText()?.text
                            if (!clip.isNullOrBlank()) { draftLyrics = clip; statusMessage = "تم لصق Lyrics من الحافظة" }
                            else statusMessage = "الحافظة فارغة حالياً"
                        }) {
                            Icon(Icons.Default.ContentPaste, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("لصق من الحافظة", maxLines = 1, softWrap = false)
                        }
                        OutlinedTextField(
                            value = draftLyrics,
                            onValueChange = { draftLyrics = it },
                            placeholder = { Text("الصق أو اكتب Lyrics هنا...") },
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
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().clickable { onBackToList() }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color(0xFF7DD3FC))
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
                                    SmoothLyricsSection(hasLyrics, parsedLyrics, activeLineIndex, lyricsOffsetMs, { lyricsOffsetMs += it }, statusMessage, { searchLyricsOnline(context, item.title) }, {
                                        val clip = clipboardManager.getText()?.text
                                        draftLyrics = if (!clip.isNullOrBlank()) clip else (savedLyricsText ?: "")
                                        showPasteDialog = true
                                    }, {
                                        context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE).edit().remove(lyricsKeyFor(item)).apply()
                                        savedLyricsText = null
                                        lyricsOffsetMs = DEFAULT_INTRO_OFFSET_MS
                                        statusMessage = "تم حذف Lyrics المحفوظة"
                                    })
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
                            SmoothLyricsSection(hasLyrics, parsedLyrics, activeLineIndex, lyricsOffsetMs, { lyricsOffsetMs += it }, statusMessage, { searchLyricsOnline(context, item.title) }, {
                                val clip = clipboardManager.getText()?.text
                                draftLyrics = if (!clip.isNullOrBlank()) clip else (savedLyricsText ?: "")
                                showPasteDialog = true
                            }, {
                                context.getSharedPreferences(LYRICS_PREFS_NAME, Context.MODE_PRIVATE).edit().remove(lyricsKeyFor(item)).apply()
                                savedLyricsText = null
                                lyricsOffsetMs = DEFAULT_INTRO_OFFSET_MS
                                statusMessage = "تم حذف Lyrics المحفوظة"
                            })
                        }
                    }
                }

                val handleTopPadding = if (isLandscape) 24
