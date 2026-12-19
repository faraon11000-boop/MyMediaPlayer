package com.example.mymediaplayer

import android.content.Context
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

private enum class MainTab(val title: String, val icon: ImageVector) {
    SONGS("أغانٍ", Icons.Default.MusicNote),
    VIDEOS("فيديوهات", Icons.Default.VideoLibrary),
    FOLDERS("فولدرات", Icons.Default.Folder),
    FAVORITES("المفضلة", Icons.Default.Favorite)
}

private const val FAVORITES_PREFS = "media_favorites_prefs"
private const val KEY_FAVORITES = "favorite_ids"

private fun loadFavorites(context: Context): Set<String> {
    val prefs = context.getSharedPreferences(FAVORITES_PREFS, Context.MODE_PRIVATE)
    return prefs.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()
}

private fun saveFavorites(context: Context, ids: Set<String>) {
    val prefs = context.getSharedPreferences(FAVORITES_PREFS, Context.MODE_PRIVATE)
    prefs.edit().putStringSet(KEY_FAVORITES, ids).apply()
}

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
    var currentTab by remember { mutableStateOf(MainTab.SONGS) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var favorites by remember { mutableStateOf(loadFavorites(context)) }
    var activeQueue by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    var currentMedia by remember { mutableStateOf<MediaItemModel?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var showFullPlayerScreen by remember { mutableStateOf(false) }

    val songs = remember(allMedia) { allMedia.filter { !it.isVideo } }
    val videos = remember(allMedia) { allMedia.filter { it.isVideo } }
    val folders = remember(allMedia) {
        allMedia.groupBy { it.folderName }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
    val favoriteItems = remember(allMedia, favorites) {
        allMedia.filter { favorites.contains(it.id.toString()) }
    }

    LaunchedEffect(externalItem) {
        externalItem?.let { ext ->
            activeQueue = listOf(ext)
            currentMedia = ext
            showFullPlayerScreen = true
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val uriStr = mediaItem?.localConfiguration?.uri?.toString()
                if (uriStr != null) {
                    val matched = activeQueue.find { it.uri.toString() == uriStr }
                        ?: allMedia.find { it.uri.toString() == uriStr }
                    if (matched != null) {
                        currentMedia = matched
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(exoPlayer, currentMedia) {
        while (currentMedia != null) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            isPlaying = exoPlayer.isPlaying
            delay(250L)
        }
    }

    fun playQueue(queue: List<MediaItemModel>, startIndex: Int, shuffle: Boolean = false, openFull: Boolean = true) {
        if (queue.isEmpty()) return
        val ordered = if (shuffle) queue.shuffled() else queue
        val safeIndex = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        activeQueue = ordered
        currentMedia = ordered[safeIndex]
        currentPositionMs = 0L

        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaItems(ordered.map { MediaItem.fromUri(it.uri) }, safeIndex, 0L)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        exoPlayer.play()
        if (openFull) {
            showFullPlayerScreen = true
        }
    }

    fun stepMedia(delta: Int) {
        val active = currentMedia ?: return
        val queue = if (activeQueue.isNotEmpty()) activeQueue else allMedia
        if (queue.isEmpty()) return
        val idx = queue.indexOfFirst { it.id == active.id }.takeIf { it >= 0 } ?: 0
        val nextIdx = (idx + delta).mod(queue.size)
        playQueue(queue, nextIdx, shuffle = false, openFull = showFullPlayerScreen)
    }

    fun togglePlayPause() {
        if (currentMedia == null && allMedia.isNotEmpty()) {
            playQueue(if (songs.isNotEmpty()) songs else allMedia, 0, shuffle = false, openFull = false)
            return
        }
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
    }

    fun stopAndDismissPlayer() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        currentMedia = null
        currentPositionMs = 0L
        isPlaying = false
        showFullPlayerScreen = false
    }

    fun toggleFavorite(item: MediaItemModel) {
        val key = item.id.toString()
        val updated = if (favorites.contains(key)) favorites - key else favorites + key
        favorites = updated
        saveFavorites(context, updated)
    }

    val activeFullItem = currentMedia
    if (showFullPlayerScreen && activeFullItem != null) {
        FullPlayerScreen(
            item = activeFullItem,
            exoPlayer = exoPlayer,
            isPlaying = isPlaying,
            currentPositionMs = currentPositionMs,
            boostPercent = boostPercent,
            onBoostPercentChange = onBoostPercentChange,
            onTogglePlayPause = { togglePlayPause() },
            onPlayPrevious = { stepMedia(-1) },
            onPlayNext = { stepMedia(1) },
            onClosePlayer = { stopAndDismissPlayer() },
            onBackToList = { showFullPlayerScreen = false }
        )
        return
    }

    val bgBrush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF071B36),
            Color(0xFF0B2952),
            Color(0xFF050E1C)
        )
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xCC071B36),
                        titleContentColor = Color(0xFFF8FAFC),
                        actionIconContentColor = Color(0xFF7DD3FC)
                    ),
                    title = {
                        if (currentTab == MainTab.FOLDERS && selectedFolder != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { selectedFolder = null }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                                }
                                Text(
                                    text = selectedFolder ?: "",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(currentTab.title, fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        IconButton(onClick = onRequestPermission) {
                            Icon(Icons.Default.Refresh, contentDescription = "تحديث المكتبة")
                        }
                    }
                )
            },
            bottomBar = {
                Column(modifier = Modifier.navigationBarsPadding()) {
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
                            }
                        }
                    }

                    NavigationBar(
                        containerColor = Color(0xE6071B36),
                        contentColor = Color(0xFFE2E8F0)
                    ) {
                        MainTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = {
                                    currentTab = tab
                                    if (tab != MainTab.FOLDERS) selectedFolder = null
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.title) },
                                label = { Text(tab.title, maxLines = 1, softWrap = false) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color(0xFF38BDF8),
                                    selectedTextColor = Color(0xFF38BDF8),
                                    unselectedIconColor = Color(0xFF94A3B8),
                                    unselectedTextColor = Color(0xFF94A3B8),
                                    indicatorColor = Color(0xFF133B6E)
                                )
                            )
                        }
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
                when (currentTab) {
                    MainTab.SONGS -> MediaListView(
                        items = songs,
                        favorites = favorites,
                        emptyText = "لا توجد أغانٍ على الجهاز",
                        onPlayItem = { idx -> playQueue(songs, idx, shuffle = false, openFull = true) },
                        onToggleFavorite = ::toggleFavorite
                    )

                    MainTab.VIDEOS -> MediaListView(
                        items = videos,
                        favorites = favorites,
                        emptyText = "لا توجد فيديوهات على الجهاز",
                        onPlayItem = { idx -> playQueue(videos, idx, shuffle = false, openFull = true) },
                        onToggleFavorite = ::toggleFavorite
                    )

                    MainTab.FOLDERS -> {
                        val activeFolder = selectedFolder
                        if (activeFolder == null) {
                            FolderListView(
                                folders = folders,
                                onSelectFolder = { selectedFolder = it }
                            )
                        } else {
                            val folderItems = folders[activeFolder].orEmpty()
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Button(
                                        onClick = { playQueue(folderItems, 0, shuffle = false, openFull = true) },
                                        enabled = folderItems.isNotEmpty(),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF0284C7),
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تشغيل", maxLines = 1, softWrap = false)
                                    }

                                    FilledTonalButton(
                                        onClick = { playQueue(folderItems, 0, shuffle = true, openFull = true) },
                                        enabled = folderItems.isNotEmpty(),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = Color(0xFF133B6E),
                                            contentColor = Color(0xFFE0F2FE)
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Shuffle, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("عشوائي", maxLines = 1, softWrap = false)
                                    }
                                }

                                MediaListView(
                                    items = folderItems,
                                    favorites = favorites,
                                    emptyText = "هذا الفولدر فارغ",
                                    onPlayItem = { idx -> playQueue(folderItems, idx, shuffle = false, openFull = true) },
                                    onToggleFavorite = ::toggleFavorite
                                )
                            }
                        }
                    }

                    MainTab.FAVORITES -> MediaListView(
                        items = favoriteItems,
                        favorites = favorites,
                        emptyText = "لا توجد عناصر في المفضلة بعد",
                        onPlayItem = { idx -> playQueue(favoriteItems, idx, shuffle = false, openFull = true) },
                        onToggleFavorite = ::toggleFavorite
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderListView(
    folders: Map<String, List<MediaItemModel>>,
    onSelectFolder: (String) -> Unit
) {
    if (folders.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("لا توجد فولدرات وسائط", color = Color(0xFF94A3B8))
        }
        return
    }

    val entries = folders.entries.toList()
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(entries, key = { it.key }) { (folderName, items) ->
            Surface(
                color = Color(0x990C2547),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectFolder(folderName) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folderName,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFF8FAFC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${items.size} عنصر",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = Color(0xFF7DD3FC)
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaListView(
    items: List<MediaItemModel>,
    favorites: Set<String>,
    emptyText: String,
    onPlayItem: (Int) -> Unit,
    onToggleFavorite: (MediaItemModel) -> Unit
) {
    if (items.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = Color(0xFF94A3B8), textAlign = TextAlign.Center)
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            val isFav = favorites.contains(item.id.toString())
            Surface(
                color = Color(0x990C2547),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPlayItem(index) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(10.dp)
                ) {
                    SongArtworkView(
                        context = LocalContext.current,
                        uri = item.uri,
                        size = 54.dp,
                        cornerRadius = 10.dp,
                        isVideo = item.isVideo
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFF8FAFC),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${if (item.isVideo) "فيديو" else "صوت"} • ${item.folderName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onToggleFavorite(item) }) {
                        Icon(
                            imageVector = if (isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "المفضلة",
                            tint = if (isFav) Color(0xFF38BDF8) else Color(0xFF94A3B8)
                        )
                    }
                }
            }
        }
    }
}
