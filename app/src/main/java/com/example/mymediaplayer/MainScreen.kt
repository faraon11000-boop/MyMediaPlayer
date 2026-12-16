package com.example.mymediaplayer

import android.content.Context
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    allMedia: List<MediaItemModel>,
    externalItem: MediaItemModel?,
    exoPlayer: ExoPlayer,
    boostPercent: Int,
    onBoostPercentChange: (Int) -> Unit,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // 0: أغانٍ | 1: فيديوهات | 2: فولدرات | 3: المفضلة
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var favoriteIds by rememberSaveable { mutableStateOf(setOf<Long>()) }
    var currentMedia by remember { mutableStateOf<MediaItemModel?>(externalItem) }
    var showFullPlayerScreen by rememberSaveable { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
    var showLyrics by rememberSaveable { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var activeQueue by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }

    val audioItems: List<MediaItemModel> = remember(allMedia) {
        allMedia.filter { !it.isVideo }
    }
    val videoItems: List<MediaItemModel> = remember(allMedia) {
        allMedia.filter { it.isVideo }
    }

    LaunchedEffect(externalItem) {
        if (externalItem != null) {
            currentMedia = externalItem
            isPlaying = true
            showFullPlayerScreen = true
        }
    }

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

    DisposableEffect(exoPlayer) {
        val syncFromPlayer = {
            isPlaying = exoPlayer.isPlaying
            val activeUri = exoPlayer.currentMediaItem?.localConfiguration?.uri
            if (activeUri != null) {
                val matched = allMedia.find { it.uri == activeUri }
                    ?: currentMedia?.takeIf { it.uri == activeUri }
                if (matched != null) {
                    currentMedia = matched
                }
            } else if (exoPlayer.playbackState == Player.STATE_IDLE) {
                isPlaying = false
            }
        }

        syncFromPlayer()

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncFromPlayer()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncFromPlayer()
            }
        }

        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    LaunchedEffect(allMedia, exoPlayer) {
        isPlaying = exoPlayer.isPlaying
        val activeUri = exoPlayer.currentMediaItem?.localConfiguration?.uri
        if (activeUri != null && currentMedia == null) {
            currentMedia = allMedia.find { it.uri == activeUri }
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        while (true) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            isPlaying = exoPlayer.isPlaying
            delay(250L)
        }
    }

    val folderMap: Map<String, List<MediaItemModel>> = remember(allMedia) {
        allMedia.groupBy { it.folderName }
    }

    fun togglePlayPause() {
        if (exoPlayer.playbackState == Player.STATE_IDLE || exoPlayer.mediaItemCount == 0) {
            currentMedia?.let { item ->
                exoPlayer.setMediaItem(MediaItem.fromUri(item.uri))
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
                exoPlayer.play()
            }
            return
        }

        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            isPlaying = false
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
            }
            exoPlayer.playWhenReady = true
            exoPlayer.play()
            isPlaying = true
        }
    }

    fun stopAndDismissPlayer() {
        exoPlayer.playWhenReady = false
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        isPlaying = false
        currentMedia = null
        showFullPlayerScreen = false
        activeQueue = emptyList()
    }

    fun playMedia(item: MediaItemModel, openFull: Boolean = true) {
        val activeUri = exoPlayer.currentMediaItem?.localConfiguration?.uri
        val isSameItem = currentMedia?.uri == item.uri || activeUri == item.uri

        currentMedia = item

        if (openFull) {
            showFullPlayerScreen = true
        }

        if (isSameItem && exoPlayer.playbackState != Player.STATE_IDLE && exoPlayer.mediaItemCount > 0) {
            if (!exoPlayer.isPlaying) {
                togglePlayPause()
            }
            return
        }

        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaItem(MediaItem.fromUri(item.uri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        exoPlayer.play()
        isPlaying = true
    }

    fun playQueueOrdered(items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        activeQueue = items
        playMedia(items.first(), openFull = true)
    }

    fun playQueueShuffled(items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        val shuffled = items.shuffled()
        activeQueue = shuffled
        playMedia(shuffled.first(), openFull = true)
    }

    val defaultQueue: List<MediaItemModel> = remember(
        selectedTab,
        selectedFolder,
        audioItems,
        videoItems,
        allMedia,
        folderMap,
        favoriteIds
    ) {
        when (selectedTab) {
            0 -> audioItems
            1 -> videoItems
            2 -> if (selectedFolder != null) folderMap[selectedFolder].orEmpty() else allMedia
            3 -> allMedia.filter { it.id in favoriteIds }
            else -> allMedia
        }
    }

    val navigationQueue: List<MediaItemModel> = if (activeQueue.isNotEmpty()) activeQueue else defaultQueue

    fun stepMedia(offset: Int) {
        if (navigationQueue.isEmpty()) return
        val current = currentMedia
        val currentIdx = current?.let { c -> navigationQueue.indexOfFirst { it.uri == c.uri } } ?: -1
        val nextIdx = if (currentIdx < 0) {
            0
        } else {
            (currentIdx + offset + navigationQueue.size) % navigationQueue.size
        }
        val target = navigationQueue[nextIdx]
        playMedia(target, openFull = showFullPlayerScreen)
    }

    val toggleFavorite: (Long) -> Unit = { id ->
        favoriteIds = if (id in favoriteIds) favoriteIds - id else favoriteIds + id
    }

    val activeForFullScreen = currentMedia
    if (activeForFullScreen != null && (showFullPlayerScreen || (activeForFullScreen.isVideo && isLandscape))) {
        FullPlayerScreen(
            item = activeForFullScreen,
            exoPlayer = exoPlayer,
            isPlaying = isPlaying,
            currentPositionMs = currentPositionMs,
            boostPercent = boostPercent,
            onBoostPercentChange = onBoostPercentChange,
            onTogglePlayPause = ::togglePlayPause,
            onPlayPrevious = { stepMedia(-1) },
            onPlayNext = { stepMedia(1) },
            onClosePlayer = ::stopAndDismissPlayer,
            onBackToList = { showFullPlayerScreen = false }
        )
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xCC091D38),
                    titleContentColor = Color(0xFFF1F5F9),
                    navigationIconContentColor = Color(0xFF7DD3FC),
                    actionIconContentColor = Color(0xFF7DD3FC)
                ),
                title = {
                    Text(
                        text = if (selectedFolder != null && selectedTab == 2) selectedFolder!! else "مشغل الوسائط",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    if (selectedFolder != null && selectedTab == 2) {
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
                        color = Color(0xF00B2242),
                        contentColor = Color(0xFFF1F5F9),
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
                                    update = { playerView ->
                                        playerView.player = exoPlayer
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(190.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showFullPlayerScreen = true }
                            ) {
                                SongArtworkView(
                                    context = context,
                                    uri = activeItem.uri,
                                    size = 44.dp,
                                    cornerRadius = 10.dp,
                                    isVideo = activeItem.isVideo
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = activeItem.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                    fontWeight = FontWeight.Medium
                                )
                                IconButton(onClick = { stepMedia(-1) }) {
                                    Icon(
                                        imageVector = Icons.Default.SkipPrevious,
                                        contentDescription = "السابق",
                                        tint = Color(0xFF7DD3FC)
                                    )
                                }
                                IconButton(onClick = { togglePlayPause() }) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "تشغيل/إيقاف",
                                        tint = Color(0xFF38BDF8)
                                    )
                                }
                                IconButton(onClick = { stepMedia(1) }) {
                                    Icon(
                                        imageVector = Icons.Default.SkipNext,
                                        contentDescription = "التالي",
                                        tint = Color(0xFF7DD3FC)
                                    )
                                }
                                IconButton(onClick = { stopAndDismissPlayer() }) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "إيقاف وإغلاق المشغل",
                                        tint = Color(0xFFF87171)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = "تضخيم: ${boostPercent}%",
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
                                    onClick = {
                                        onBoostPercentChange(if (boostPercent == 300) 100 else 300)
                                    }
                                ) {
                                    Text(
                                        text = if (boostPercent == 300) "100%" else "300%",
                                        color = Color(0xFF7DD3FC),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (!activeItem.isVideo) {
                                    IconButton(onClick = { showLyrics = !showLyrics }) {
                                        Icon(
                                            Icons.Default.QueueMusic,
                                            contentDescription = "Lyrics",
                                            tint = if (showLyrics) Color(0xFF38BDF8) else Color(0xFF94A3B8)
                                        )
                                    }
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
                                            color = if (isCurrent) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                                            modifier = Modifier.padding(vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                NavigationBar(
                    containerColor = Color(0xF0081A33),
                    contentColor = Color(0xFFE2E8F0)
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = {
                            selectedTab = 0
                            selectedFolder = null
                        },
                        icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                        label = { Text("أغانٍ") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = {
                            selectedTab = 1
                            selectedFolder = null
                        },
                        icon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                        label = { Text("فيديوهات") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                        label = { Text("فولدرات") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = {
                            selectedTab = 3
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
                    context = context,
                    items = audioItems,
                    favoriteIds = favoriteIds,
                    onPlay = {
                        activeQueue = audioItems
                        playMedia(it, openFull = true)
                    },
                    onToggleFavorite = toggleFavorite
                )

                1 -> MediaListContent(
                    context = context,
                    items = videoItems,
                    favoriteIds = favoriteIds,
                    onPlay = {
                        activeQueue = videoItems
                        playMedia(it, openFull = true)
                    },
                    onToggleFavorite = toggleFavorite
                )

                2 -> {
                    val activeFolder = selectedFolder
                    if (activeFolder == null) {
                        val folders: List<String> = folderMap.keys.toList()
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(folders) { folder ->
                                val count = folderMap[folder]?.size ?: 0
                                ListItem(
                                    colors = ListItemDefaults.colors(
                                        containerColor = Color(0x990E2747),
                                        headlineColor = Color(0xFFF8FAFC),
                                        supportingColor = Color(0xFF94A3B8),
                                        leadingIconColor = Color(0xFF38BDF8),
                                        trailingIconColor = Color(0xFF94A3B8)
                                    ),
                                    headlineContent = { Text(folder, fontWeight = FontWeight.SemiBold) },
                                    supportingContent = { Text("$count ملف") },
                                    leadingContent = { Icon(Icons.Default.Folder, contentDescription = null) },
                                    trailingContent = { Icon(Icons.Default.ChevronRight, contentDescription = null) },
                                    modifier = Modifier.clickable { selectedFolder = folder }
                                )
                                HorizontalDivider(color = Color(0x2238BDF8))
                            }
                        }
                    } else {
                        val folderItems: List<MediaItemModel> = folderMap[activeFolder] ?: emptyList()
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (folderItems.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xB3091D38))
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Button(
                                        onClick = { playQueueOrdered(folderItems) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF0284C7),
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تشغيل", fontWeight = FontWeight.Bold)
                                    }

                                    FilledTonalButton(
                                        onClick = { playQueueShuffled(folderItems) },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color(0xFF133B6E),
                                            contentColor = Color(0xFFE0F2FE)
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Shuffle, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("عشوائي", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            MediaListContent(
                                context = context,
                                items = folderItems,
                                favoriteIds = favoriteIds,
                                onPlay = {
                                    activeQueue = folderItems
                                    playMedia(it, openFull = true)
                                },
                                onToggleFavorite = toggleFavorite,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                3 -> {
                    val favItems: List<MediaItemModel> = allMedia.filter { item -> item.id in favoriteIds }
                    MediaListContent(
                        context = context,
                        items = favItems,
                        favoriteIds = favoriteIds,
                        onPlay = {
                            activeQueue = favItems
                            playMedia(it, openFull = true)
                        },
                        onToggleFavorite = toggleFavorite
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaListContent(
    context: Context,
    items: List<MediaItemModel>,
    favoriteIds: Set<Long>,
    onPlay: (MediaItemModel) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("لا توجد ملفات لعرضها", color = Color(0xFFCBD5E1))
        }
        return
    }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(
            items = items,
            key = { item: MediaItemModel -> item.id }
        ) { item: MediaItemModel ->
            val isFav = item.id in favoriteIds
            ListItem(
                colors = ListItemDefaults.colors(
                    containerColor = Color(0x990E2747),
                    headlineColor = Color(0xFFF8FAFC),
                    supportingColor = Color(0xFF94A3B8),
                    leadingIconColor = Color(0xFF7DD3FC)
                ),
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
                    SongArtworkView(
                        context = context,
                        uri = item.uri,
                        size = 56.dp,
                        cornerRadius = 10.dp,
                        isVideo = item.isVideo
                    )
                },
                trailingContent = {
                    IconButton(onClick = { onToggleFavorite(item.id) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "المفضلة",
                            tint = if (isFav) Color(0xFF38BDF8) else Color(0xFF94A3B8)
                        )
                    }
                },
                modifier = Modifier.clickable { onPlay(item) }
            )
            HorizontalDivider(color = Color(0x2238BDF8))
        }
    }
}

private val artworkCache = mutableMapOf<String, ImageBitmap?>()

suspend fun loadEmbeddedArtwork(
    context: Context,
    uri: Uri,
    isVideo: Boolean = false
): ImageBitmap? {
    val key = "${if (isVideo) "vid" else "aud"}_$uri"
    if (artworkCache.containsKey(key)) {
        return artworkCache[key]
    }
    return withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val bitmap = if (isVideo) {
                retriever.getFrameAtTime(2_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } else {
                val bytes = retriever.embeddedPicture
                bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
            val imageBitmap = bitmap?.asImageBitmap()
            artworkCache[key] = imageBitmap
            imageBitmap
        } catch (_: Exception) {
            artworkCache[key] = null
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
fun SongArtworkView(
    context: Context,
    uri: Uri,
    size: Dp = 56.dp,
    cornerRadius: Dp = 12.dp,
    fullWidth: Boolean = false,
    isVideo: Boolean = false
) {
    val cacheKey = "${if (isVideo) "vid" else "aud"}_$uri"
    var artwork by remember(cacheKey) { mutableStateOf(artworkCache[cacheKey]) }

    LaunchedEffect(cacheKey) {
        if (artwork == null && !artworkCache.containsKey(cacheKey)) {
            artwork = loadEmbeddedArtwork(context, uri, isVideo = isVideo)
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val boxModifier = if (fullWidth) {
        Modifier
            .fillMaxWidth()
            .height(size)
            .clip(shape)
    } else {
        Modifier
            .size(size)
            .clip(shape)
    }

    if (artwork != null) {
        Image(
            bitmap = artwork!!,
            contentDescription = if (isVideo) "صورة الفيديو" else "صورة الألبوم",
            contentScale = ContentScale.Crop,
            modifier = boxModifier
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = boxModifier.background(
                Brush.linearGradient(
                    listOf(Color(0xFF133B6E), Color(0xFF0A1F3D))
                )
            )
        ) {
            Icon(
                imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = Color(0xFF7DD3FC),
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }
}
