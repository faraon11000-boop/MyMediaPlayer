package com.example.mymediaplayer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    allMedia: List<MediaItemModel>,
    exoPlayer: ExoPlayer,
    onRequestPermission: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var favoriteIds by remember { mutableStateOf(setOf<Long>()) }
    var currentMedia by remember { mutableStateOf<MediaItemModel?>(null) }
    var showLyrics by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }

    val sampleLrc = remember {
        """
        [00:02.00] أهلاً بك في مشغل الوسائط المتكامل
        [00:06.50] استمتع بتشغيل الصوت والفيديو بجميع الصيغ
        [00:11.00] تصفح مجلداتك وأضف مقاطعك المفضلة بسهولة
        [00:16.00] كلمات متزامنة تتبع لحظة التشغيل تلقائياً
        """.trimIndent()
    }
    val parsedLyrics = remember { LyricsParser.parse(sampleLrc) }
    val activeLineIndex = remember(currentPositionMs, parsedLyrics) {
        LyricsParser.getCurrentLineIndex(parsedLyrics, currentPositionMs)
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            delay(250L)
        }
    }

    val folderMap: Map<String, List<MediaItemModel>> = remember(allMedia) {
        allMedia.groupBy { it.folderName }
    }

    fun playMedia(item: MediaItemModel) {
        currentMedia = item
        exoPlayer.setMediaItem(MediaItem.fromUri(item.uri))
        exoPlayer.prepare()
        exoPlayer.play()
    }

    val toggleFavorite: (Long) -> Unit = { id ->
        favoriteIds = if (id in favoriteIds) favoriteIds - id else favoriteIds + id
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (selectedFolder != null && selectedTab == 1) selectedFolder!! else "مشغل الوسائط",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (selectedFolder != null && selectedTab == 1) {
                        IconButton(onClick = { selectedFolder = null }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع"
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRequestPermission) {
                        Icon(Icons.Default.Refresh, contentDescription = "تحديث الملفات")
                    }
                }
            )
        },
        bottomBar = {
            Column {
                currentMedia?.let { activeItem ->
                    Surface(
                        tonalElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            if (activeItem.isVideo) {
                                AndroidView(
                                    factory = { ctx ->
                                        PlayerView(ctx).apply {
                                            player = exoPlayer
                                            useController = true
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(190.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = if (activeItem.isVideo) Icons.Default.VideoFile else Icons.Default.MusicNote,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = activeItem.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    fontWeight = FontWeight.Medium
                                )
                                IconButton(onClick = { showLyrics = !showLyrics }) {
                                    Icon(Icons.Default.QueueMusic, contentDescription = "الكلمات")
                                }
                                IconButton(onClick = {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                }) {
                                    Icon(
                                        imageVector = if (exoPlayer.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "تشغيل/إيقاف"
                                    )
                                }
                            }

                            if (!activeItem.isVideo && showLyrics) {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(95.dp)
                                        .padding(horizontal = 8.dp)
                                ) {
                                    itemsIndexed(parsedLyrics) { index, line ->
                                        val isCurrent = index == activeLineIndex
                                        Text(
                                            text = line.text,
                                            style = if (isCurrent) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            selectedFolder = null
                        },
                        icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                        label = { Text("الكل") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                        label = { Text("المجلدات") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = {
                            selectedTab = 2
                            selectedFolder = null
                        },
                        icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                        label = { Text("المفضلة") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> MediaListContent(
                    items = allMedia,
                    favoriteIds = favoriteIds,
                    onPlay = ::playMedia,
                    onToggleFavorite = toggleFavorite
                )

                1 -> {
                    val activeFolder = selectedFolder
                    if (activeFolder == null) {
                        val folders: List<String> = folderMap.keys.toList()
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(folders) { folder ->
                                val count = folderMap[folder]?.size ?: 0
                                ListItem(
                                    headlineContent = { Text(folder, fontWeight = FontWeight.SemiBold) },
                                    supportingContent = { Text("$count ملف") },
                                    leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
                                    trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                                    modifier = Modifier.clickable { selectedFolder = folder }
                                )
                                HorizontalDivider()
                            }
                        }
                    } else {
                        val folderItems: List<MediaItemModel> = folderMap[activeFolder] ?: emptyList()
                        MediaListContent(
                            items = folderItems,
                            favoriteIds = favoriteIds,
                            onPlay = ::playMedia,
                            onToggleFavorite = toggleFavorite
                        )
                    }
                }

                2 -> {
                    val favItems: List<MediaItemModel> = allMedia.filter { item -> item.id in favoriteIds }
                    MediaListContent(
                        items = favItems,
                        favoriteIds = favoriteIds,
                        onPlay = ::playMedia,
                        onToggleFavorite = toggleFavorite
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaListContent(
    items: List<MediaItemModel>,
    favoriteIds: Set<Long>,
    onPlay: (MediaItemModel) -> Unit,
    onToggleFavorite: (Long) -> Unit
) {
    if (items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("لا توجد ملفات لعرضها")
        }
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(
            items = items,
            key = { item: MediaItemModel -> item.id }
        ) { item: MediaItemModel ->
            val isFav = item.id in favoriteIds
            ListItem(
                headlineContent = {
                    Text(
                        text = item.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                supportingContent = {
                    Text(
                        text = "${item.folderName} • ${if (item.isVideo) "فيديو" else "صوت"}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingContent = {
                    Icon(
                        imageVector = if (item.isVideo) Icons.Default.VideoFile else Icons.Default.AudioFile,
                        contentDescription = null
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onToggleFavorite(item.id) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "المفضلة",
                            tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                modifier = Modifier.clickable { onPlay(item) }
            )
            HorizontalDivider()
        }
    }
}
