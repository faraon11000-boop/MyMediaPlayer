package com.example.mymediaplayer

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer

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

private fun searchLyricsOnline(context: Context, songTitle: String) {
    val query = Uri.encode("$songTitle lyrics كلمات")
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

    var savedLyricsText by remember(item.uri) {
        mutableStateOf(loadSavedLyrics(context, item))
    }
    var showPasteDialog by remember { mutableStateOf(false) }
    var draftLyrics by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val parsedLyrics = remember(savedLyricsText) {
        savedLyricsText?.takeIf { it.isNotBlank() }?.let { LyricsParser.parse(it) } ?: emptyList()
    }
    val hasLyrics = parsedLyrics.isNotEmpty()
    val activeLineIndex = remember(currentPositionMs, parsedLyrics) {
        if (hasLyrics) LyricsParser.getCurrentLineIndex(parsedLyrics, currentPositionMs) else -1
    }

    val durationMs = remember(exoPlayer.duration, isPlaying, currentPositionMs) {
        exoPlayer.duration.coerceAtLeast(1L)
    }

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

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = Color(0xFF0C2342),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("إضافة وحفظ كلمات الأغنية") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val clip = clipboardManager.getText()?.text
                            if (!clip.isNullOrBlank()) {
                                draftLyrics = clip
                                statusMessage = "تم لصق الكلمات من الحافظة"
                            } else {
                                statusMessage = "الحافظة فارغة حالياً"
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("لصق من الحافظة")
                    }

                    OutlinedTextField(
                        value = draftLyrics,
                        onValueChange = { draftLyrics = it },
                        placeholder = { Text("الصق أو اكتب كلمات الأغنية هنا...") },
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
                            statusMessage = "تم حفظ الكلمات بنجاح"
                        }
                    }
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("إلغاء", color = Color(0xFF94A3B8))
                }
            }
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0x9907172E),
                    titleContentColor = Color(0xFFF8FAFC),
                    navigationIconContentColor = Color(0xFF7DD3FC),
                    actionIconContentColor = Color(0xFF7DD3FC)
                ),
                title = {
                    Text(
                        text = item.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackToList) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "العودة للقائمة"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val clip = clipboardManager.getText()?.text
                            draftLyrics = if (!clip.isNullOrBlank() && savedLyricsText.isNullOrBlank()) {
                                clip
                            } else {
                                savedLyricsText ?: ""
                            }
                            showPasteDialog = true
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "لصق وحفظ الكلمات")
                    }
                    IconButton(onClick = { searchLyricsOnline(context, item.title) }) {
                        Icon(Icons.Default.Search, contentDescription = "بحث عن الكلمات")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .padding(innerPadding)
        ) {
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        RotatingVinylDisc(
                            context = context,
                            uri = item.uri,
                            rotationDegrees = effectiveRotation,
                            discSize = 160.dp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        PlaybackControlsBlock(
                            exoPlayer = exoPlayer,
                            isPlaying = isPlaying,
                            currentPositionMs = currentPositionMs,
                            durationMs = durationMs,
                            boostPercent = boostPercent,
                            onBoostPercentChange = onBoostPercentChange,
                            onTogglePlayPause = onTogglePlayPause,
                            onPlayPrevious = onPlayPrevious,
                            onPlayNext = onPlayNext,
                            onClosePlayer = onClosePlayer,
                            compact = true
                        )
                    }

                    Surface(
                        color = Color(0x800A2242),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        LyricsOrEmptyActionsSection(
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
                                statusMessage = "تم حذف الكلمات المحفوظة"
                            }
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SongArtworkView(
                        context = context,
                        uri = item.uri,
                        size = 185.dp,
                        cornerRadius = 22.dp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF8FAFC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.folderName,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    PlaybackControlsBlock(
                        exoPlayer = exoPlayer,
                        isPlaying = isPlaying,
                        currentPositionMs = currentPositionMs,
                        durationMs = durationMs,
                        boostPercent = boostPercent,
                        onBoostPercentChange = onBoostPercentChange,
                        onTogglePlayPause = onTogglePlayPause,
                        onPlayPrevious = onPlayPrevious,
                        onPlayNext = onPlayNext,
                        onClosePlayer = onClosePlayer,
                        compact = false
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0x800A2242),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        LyricsOrEmptyActionsSection(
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
                                statusMessage = "تم حذف الكلمات المحفوظة"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RotatingVinylDisc(
    context: Context,
    uri: Uri,
    rotationDegrees: Float,
    discSize: Dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(discSize)
            .rotate(rotationDegrees)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0A192F),
                        Color(0xFF112D54),
                        Color(0xFF06101E)
                    )
                )
            )
            .border(3.dp, Color(0xFF38BDF8), CircleShape)
    ) {
        SongArtworkView(
            context = context,
            uri = uri,
            size = discSize * 0.62f,
            cornerRadius = discSize * 0.31f
        )
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(Color(0xFF071324))
                .border(1.5.dp, Color(0xFFE0F2FE), CircleShape)
        )
    }
}

@Composable
private fun PlaybackControlsBlock(
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    boostPercent: Int,
    onBoostPercentChange: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayPrevious: () -> Unit,
    onPlayNext: () -> Unit,
    onClosePlayer: () -> Unit,
    compact: Boolean
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val clampedPos = currentPositionMs.coerceIn(0L, safeDuration)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Slider(
            value = clampedPos.toFloat(),
            onValueChange = { newPos -> exoPlayer.seekTo(newPos.toLong()) },
            valueRange = 0f..safeDuration.toFloat(),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPlayPrevious) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "السابق", tint = Color(0xFF7DD3FC))
            }

            IconButton(onClick = { exoPlayer.seekTo((clampedPos - 10_000L).coerceAtLeast(0L)) }) {
                Icon(Icons.Default.Replay10, contentDescription = "رجوع 10 ثوانٍ", tint = Color(0xFF7DD3FC))
            }

            FilledIconButton(
                onClick = onTogglePlayPause,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color(0xFF38BDF8),
                    contentColor = Color(0xFF04101E)
                ),
                modifier = Modifier.size(if (compact) 46.dp else 54.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "تشغيل/إيقاف"
                )
            }

            IconButton(onClick = { exoPlayer.seekTo((clampedPos + 10_000L).coerceAtMost(safeDuration)) }) {
                Icon(Icons.Default.Forward10, contentDescription = "تقديم 10 ثوانٍ", tint = Color(0xFF7DD3FC))
            }

            IconButton(onClick = onPlayNext) {
                Icon(Icons.Default.SkipNext, contentDescription = "التالي", tint = Color(0xFF7DD3FC))
            }

            IconButton(onClick = onClosePlayer) {
                Icon(Icons.Default.Close, contentDescription = "إيقاف وإغلاق", tint = Color(0xFFF87171))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = "${boostPercent}%",
                style = MaterialTheme.typography.labelMedium,
                color = if (boostPercent > 100) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
            )
            Slider(
                value = boostPercent.toFloat(),
                onValueChange = { onBoostPercentChange(it.toInt()) },
                valueRange = 100f..300f,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            TextButton(
                onClick = { onBoostPercentChange(if (boostPercent == 300) 100 else 300) }
            ) {
                Text(
                    text = if (boostPercent == 300) "100%" else "300%",
                    color = Color(0xFF7DD3FC),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LyricsOrEmptyActionsSection(
    hasLyrics: Boolean,
    parsedLyrics: List<LyricLine>,
    activeLineIndex: Int,
    statusMessage: String?,
    onSearchOnline: () -> Unit,
    onOpenPasteDialog: () -> Unit,
    onClearSavedLyrics: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "كلمات الأغنية",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF7DD3FC),
                modifier = Modifier.weight(1f)
            )
            if (hasLyrics) {
                IconButton(onClick = onOpenPasteDialog, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "تعديل الكلمات", tint = Color(0xFF7DD3FC))
                }
                IconButton(onClick = onClearSavedLyrics, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "حذف الكلمات", tint = Color(0xFFF87171))
                }
            }
        }

        if (statusMessage != null) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF38BDF8),
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        if (hasLyrics) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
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
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "لا توجد كلمات محفوظة لهذه الأغنية",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFCBD5E1),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onSearchOnline,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF0284C7),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("بحث عن الكلمات")
                    }

                    FilledTonalButton(
                        onClick = onOpenPasteDialog,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFF133B6E),
                            contentColor = Color(0xFFE0F2FE)
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "لصق الكلمات")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("لصق وحفظ")
                    }
                }
            }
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
    onClosePlayer: () -> Unit,
    onBackToList: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val clipboardManager = LocalClipboardManager.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    var savedLyricsText by remember(item.uri) {
        mutableStateOf(loadSavedLyrics(context, item))
    }
    var showPasteDialog by remember { mutableStateOf(false) }
    var draftLyrics by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val parsedLyrics = remember(savedLyricsText) {
        savedLyricsText?.takeIf { it.isNotBlank() }?.let { LyricsParser.parse(it) } ?: emptyList()
    }
    val hasLyrics = parsedLyrics.isNotEmpty()
    val activeLineIndex = remember(currentPositionMs, parsedLyrics) {
        if (hasLyrics) LyricsParser.getCurrentLineIndex(parsedLyrics, currentPositionMs) else -1
    }

    val durationMs = remember(exoPlayer.duration, isPlaying, currentPositionMs) {
        exoPlayer.duration.coerceAtLeast(1L)
    }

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

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = Color(0xFF0C2342),
            titleContentColor = Color(0xFFF8FAFC),
            textContentColor = Color(0xFFE2E8F0),
            title = { Text("إضافة وحفظ كلمات الأغنية") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val clip = clipboardManager.getText()?.text
                            if (!clip.isNullOrBlank()) {
                                draftLyrics = clip
                                statusMessage = "تم لصق الكلمات من الحافظة"
                            } else {
                                statusMessage = "الحافظة فارغة حالياً"
                            }
                        }
                    ) {
                        Icon(Icons.Default.ContentPaste, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("لصق من الحافظة")
                    }

                    OutlinedTextField(
                        value = draftLyrics,
                        onValueChange = { draftLyrics = it },
                        placeholder = { Text("الصق أو اكتب كلمات الأغنية هنا...") },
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
                            statusMessage = "تم حفظ الكلمات بنجاح"
                        }
                    }
                ) {
                    Text("حفظ")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("إلغاء", color = Color(0xFF94A3B8))
                }
            }
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0x9907172E),
                    titleContentColor = Color(0xFFF8FAFC),
                    navigationIconContentColor = Color(0xFF7DD3FC),
                    actionIconContentColor = Color(0xFF7DD3FC)
                ),
                title = {
                    Text(
                        text = item.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackToList) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "العودة للقائمة"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val clip = clipboardManager.getText()?.text
                            draftLyrics = if (!clip.isNullOrBlank() && savedLyricsText.isNullOrBlank()) {
                                clip
                            } else {
                                savedLyricsText ?: ""
                            }
                            showPasteDialog = true
                        }
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "لصق وحفظ الكلمات")
                    }
                    IconButton(onClick = { searchLyricsOnline(context, item.title) }) {
                        Icon(Icons.Default.Search, contentDescription = "بحث عن الكلمات")
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .padding(innerPadding)
        ) {
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        RotatingVinylDisc(
                            context = context,
                            uri = item.uri,
                            rotationDegrees = effectiveRotation,
                            discSize = 165.dp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        PlaybackControlsBlock(
                            exoPlayer = exoPlayer,
                            isPlaying = isPlaying,
                            currentPositionMs = currentPositionMs,
                            durationMs = durationMs,
                            boostPercent = boostPercent,
                            onBoostPercentChange = onBoostPercentChange,
                            onTogglePlayPause = onTogglePlayPause,
                            onClosePlayer = onClosePlayer,
                            compact = true
                        )
                    }

                    Surface(
                        color = Color(0x800A2242),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        LyricsOrEmptyActionsSection(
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
                                statusMessage = "تم حذف الكلمات المحفوظة"
                            }
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    SongArtworkView(
                        context = context,
                        uri = item.uri,
                        size = 190.dp,
                        cornerRadius = 22.dp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF8FAFC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.folderName,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    PlaybackControlsBlock(
                        exoPlayer = exoPlayer,
                        isPlaying = isPlaying,
                        currentPositionMs = currentPositionMs,
                        durationMs = durationMs,
                        boostPercent = boostPercent,
                        onBoostPercentChange = onBoostPercentChange,
                        onTogglePlayPause = onTogglePlayPause,
                        onClosePlayer = onClosePlayer,
                        compact = false
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = Color(0x800A2242),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        LyricsOrEmptyActionsSection(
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
                                statusMessage = "تم حذف الكلمات المحفوظة"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RotatingVinylDisc(
    context: Context,
    uri: Uri,
    rotationDegrees: Float,
    discSize: Dp
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(discSize)
            .rotate(rotationDegrees)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0A192F),
                        Color(0xFF112D54),
                        Color(0xFF06101E)
                    )
                )
            )
            .border(3.dp, Color(0xFF38BDF8), CircleShape)
    ) {
        SongArtworkView(
            context = context,
            uri = uri,
            size = discSize * 0.62f,
            cornerRadius = discSize * 0.31f
        )
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(Color(0xFF071324))
                .border(1.5.dp, Color(0xFFE0F2FE), CircleShape)
        )
    }
}

@Composable
private fun PlaybackControlsBlock(
    exoPlayer: ExoPlayer,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    boostPercent: Int,
    onBoostPercentChange: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onClosePlayer: () -> Unit,
    compact: Boolean
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val clampedPos = currentPositionMs.coerceIn(0L, safeDuration)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Slider(
            value = clampedPos.toFloat(),
            onValueChange = { newPos -> exoPlayer.seekTo(newPos.toLong()) },
            valueRange = 0f..safeDuration.toFloat(),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(if (compact) 14.dp else 22.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { exoPlayer.seekTo((clampedPos - 10_000L).coerceAtLeast(0L)) }) {
                Icon(Icons.Default.Replay10, contentDescription = "رجوع 10 ثوانٍ", tint = Color(0xFF7DD3FC))
            }

            FilledIconButton(
                onClick = onTogglePlayPause,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color(0xFF38BDF8),
                    contentColor = Color(0xFF04101E)
                ),
                modifier = Modifier.size(if (compact) 48.dp else 56.dp)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "تشغيل/إيقاف"
                )
            }

            IconButton(onClick = { exoPlayer.seekTo((clampedPos + 10_000L).coerceAtMost(safeDuration)) }) {
                Icon(Icons.Default.Forward10, contentDescription = "تقديم 10 ثوانٍ", tint = Color(0xFF7DD3FC))
            }

            IconButton(onClick = onClosePlayer) {
                Icon(Icons.Default.Close, contentDescription = "إيقاف وإغلاق", tint = Color(0xFFF87171))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            Text(
                text = "${boostPercent}%",
                style = MaterialTheme.typography.labelMedium,
                color = if (boostPercent > 100) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
            )
            Slider(
                value = boostPercent.toFloat(),
                onValueChange = { onBoostPercentChange(it.toInt()) },
                valueRange = 100f..300f,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )
            TextButton(
                onClick = { onBoostPercentChange(if (boostPercent == 300) 100 else 300) }
            ) {
                Text(
                    text = if (boostPercent == 300) "100%" else "300%",
                    color = Color(0xFF7DD3FC),
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun LyricsOrEmptyActionsSection(
    hasLyrics: Boolean,
    parsedLyrics: List<LyricLine>,
    activeLineIndex: Int,
    statusMessage: String?,
    onSearchOnline: () -> Unit,
    onOpenPasteDialog: () -> Unit,
    onClearSavedLyrics: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "كلمات الأغنية",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF7DD3FC),
                modifier = Modifier.weight(1f)
            )
            if (hasLyrics) {
                IconButton(onClick = onOpenPasteDialog, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "تعديل الكلمات", tint = Color(0xFF7DD3FC))
                }
                IconButton(onClick = onClearSavedLyrics, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "حذف الكلمات", tint = Color(0xFFF87171))
                }
            }
        }

        if (statusMessage != null) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF38BDF8),
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        if (hasLyrics) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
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
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "لا توجد كلمات محفوظة لهذه الأغنية",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFCBD5E1),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onSearchOnline,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF0284C7),
                            contentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("بحث عن الكلمات")
                    }

                    FilledTonalButton(
                        onClick = onOpenPasteDialog,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFF133B6E),
                            contentColor = Color(0xFFE0F2FE)
                        )
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "لصق الكلمات")
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("لصق وحفظ")
                    }
                }
            }
        }
    }
}
