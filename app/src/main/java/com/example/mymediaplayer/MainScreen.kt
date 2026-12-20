package com.example.mymediaplayer

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import kotlinx.coroutines.delay
import java.util.Locale

private enum class BottomTab {
    SONGS, VIDEOS, FOLDERS, PLAYLISTS, FAVORITES
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    allMedia: List<MediaItemModel>,
    externalItem: MediaItemModel?,
    exoPlayer: Player,
    boostPercent: Int,
    onBoostPercentChange: (Int) -> Unit,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current
    val favPrefs = remember { context.getSharedPreferences("media_player_prefs", Context.MODE_PRIVATE) }

    var bottomTab by remember { mutableStateOf(BottomTab.SONGS) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearchOpen by remember { mutableStateOf(false) }

    var currentMediaKey by remember { mutableStateOf(exoPlayer.currentMediaItem?.mediaId) }
    var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
    var isShuffleEnabled by remember { mutableStateOf(exoPlayer.shuffleModeEnabled) }
    var currentPositionMs by remember { mutableLongStateOf(exoPlayer.currentPosition.coerceAtLeast(0L)) }
    var showFullPlayer by remember { mutableStateOf(false) }

    var favoriteKeys by remember {
        mutableStateOf(favPrefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet())
    }
    var playlists by remember {
        mutableStateOf(PlaylistRepository.loadPlaylists(context))
    }

    val timerRemainingSec by PlaybackStateBridge.sleepTimerRemainingSec.collectAsState()
    var showTimerDialog by remember { mutableStateOf(false) }
    var playlistTargetItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var renamePlaylistTarget by remember { mutableStateOf<PlaylistModel?>(null) }
    var playlistNameDraft by remember { mutableStateOf("") }

    fun toggleFavorite(item: MediaItemModel) {
        val key = mediaItemKey(item)
        val updated = if (key in favoriteKeys) favoriteKeys - key else favoriteKeys + key
        favoriteKeys = updated
        favPrefs.edit().putStringSet("favorites", updated).apply()
    }

    fun playQueue(queue: List<MediaItemModel>, startItem: MediaItemModel, openFull: Boolean) {
        val startIndex = queue.indexOfFirst { mediaItemKey(it) == mediaItemKey(startItem) }
        if (startIndex < 0) return
        val mediaItems = queue.map { toExoMediaItem(it) }
        exoPlayer.shuffleModeEnabled = isShuffleEnabled
        exoPlayer.setMediaItems(mediaItems, startIndex, 0L)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        currentMediaKey = mediaItemKey(startItem)
        if (openFull) {
            showFullPlayer = true
        }
    }

    fun playPreviousTrack() {
        if (exoPlayer.hasPreviousMediaItem()) {
            exoPlayer.seekToPreviousMediaItem()
        } else if (exoPlayer.mediaItemCount > 0) {
            exoPlayer.seekTo(exoPlayer.mediaItemCount - 1, 0L)
        }
    }

    fun playNextTrack() {
        if (exoPlayer.hasNextMediaItem()) {
            exoPlayer.seekToNextMediaItem()
        } else if (exoPlayer.mediaItemCount > 0) {
            exoPlayer.seekTo(0, 0L)
        }
    }

    fun closePlayerAndNotification() {
        PlaybackStateBridge.cancelSleepTimer()
        val controller = exoPlayer as? MediaController
        if (controller != null) {
            controller.sendCustomCommand(
                SessionCommand(PlaybackService.ACTION_CLOSE_PLAYER, Bundle.EMPTY),
                Bundle.EMPTY
            )
        } else {
            exoPlayer.pause()
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
        }
        currentMediaKey = null
        showFullPlayer = false
    }

    LaunchedEffect(externalItem) {
        if (externalItem != null) {
            val queue = if (allMedia.any { mediaItemKey(it) == mediaItemKey(externalItem) }) {
                allMedia
            } else {
                listOf(externalItem)
            }
            playQueue(queue, externalItem, openFull = true)
        }
    }

    LaunchedEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                isShuffleEnabled = shuffleModeEnabled
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentMediaKey = mediaItem?.mediaId
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
        }
        exoPlayer.addListener(listener)
        try {
            while (true) {
                isPlaying = exoPlayer.isPlaying
                isShuffleEnabled = exoPlayer.shuffleModeEnabled
                currentMediaKey = exoPlayer.currentMediaItem?.mediaId
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                delay(300L)
            }
        } finally {
            exoPlayer.removeListener(listener)
        }
    }

    val mediaByKey = remember(allMedia) {
        allMedia.associateBy { mediaItemKey(it) }
    }

    val selectedPlaylist = remember(playlists, selectedPlaylistId) {
        playlists.firstOrNull { it.id == selectedPlaylistId }
    }

    val folderGroups = remember(allMedia, searchQuery) {
        allMedia
            .filter { item ->
                searchQuery.isBlank() ||
                    item.folderName.contains(searchQuery, ignoreCase = true) ||
                    item.title.contains(searchQuery, ignoreCase = true)
            }
            .groupBy { it.folderName }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    val filteredMedia = remember(allMedia, bottomTab, selectedFolder, selectedPlaylist, searchQuery, favoriteKeys, mediaByKey) {
        val baseList = when (bottomTab) {
            BottomTab.SONGS -> allMedia.filter { !it.isVideo }
            BottomTab.VIDEOS -> allMedia.filter { it.isVideo }
            BottomTab.FOLDERS -> {
                if (selectedFolder == null) emptyList()
                else allMedia.filter { it.folderName == selectedFolder }
            }
            BottomTab.PLAYLISTS -> {
                selectedPlaylist?.itemKeys?.mapNotNull { mediaByKey[it] } ?: emptyList()
            }
            BottomTab.FAVORITES -> allMedia.filter { mediaItemKey(it) in favoriteKeys }
        }
        if (searchQuery.isBlank()) {
            baseList
        } else {
            baseList.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.folderName.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    val currentItem = remember(currentMediaKey, mediaByKey, externalItem) {
        currentMediaKey?.let { key ->
            mediaByKey[key] ?: externalItem?.takeIf { mediaItemKey(it) == key }
        }
    }

    if (showTimerDialog) {
        SleepTimerDialog(
            remainingSec = timerRemainingSec,
            onDismiss = { showTimerDialog = false }
        )
    }

    playlistTargetItem?.let { target ->
        AddToPlaylistDialog(
            context = context,
            item = target,
            playlists = playlists,
            onPlaylistsChanged = { playlists = it },
            onDismiss = { playlistTargetItem = null }
        )
    }

    if (showCreatePlaylistDialog) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            AlertDialog(
                onDismissRequest = { showCreatePlaylistDialog = false },
                containerColor = Color(0xFF0C2342),
                titleContentColor = Color(0xFFF8FAFC),
                textContentColor = Color(0xFFE2E8F0),
                title = { Text("إنشاء قائمة تشغيل جديدة") },
                text = {
                    OutlinedTextField(
                        value = playlistNameDraft,
                        onValueChange = { playlistNameDraft = it },
                        singleLine = true,
                        placeholder = { Text("اكتب اسم القائمة...") },
                        colors = whiteTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        if (playlistNameDraft.isNotBlank()) {
                            playlists = PlaylistRepository.createPlaylist(context, playlistNameDraft)
                            playlistNameDraft = ""
                            showCreatePlaylistDialog = false
                        }
                    }) {
                        Text("إنشاء")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreatePlaylistDialog = false }) {
                        Text("إلغاء", color = Color(0xFF94A3B8))
                    }
                }
            )
        }
    }

    renamePlaylistTarget?.let { targetPl ->
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            AlertDialog(
                onDismissRequest = { renamePlaylistTarget = null },
                containerColor = Color(0xFF0C2342),
                titleContentColor = Color(0xFFF8FAFC),
                textContentColor = Color(0xFFE2E8F0),
                title = { Text("تعديل اسم القائمة") },
                text = {
                    OutlinedTextField(
                        value = playlistNameDraft,
                        onValueChange = { playlistNameDraft = it },
                        singleLine = true,
                        colors = whiteTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        if (playlistNameDraft.isNotBlank()) {
                            playlists = PlaylistRepository.renamePlaylist(context, targetPl.id, playlistNameDraft)
                            playlistNameDraft = ""
                            renamePlaylistTarget = null
                        }
                    }) {
                        Text("حفظ")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { renamePlaylistTarget = null }) {
                        Text("إلغاء", color = Color(0xFF94A3B8))
                    }
                }
            )
        }
    }

    if (showFullPlayer && currentItem != null) {
        BackHandler { showFullPlayer = false }
        FullPlayerScreen(
            item = currentItem,
            exoPlayer = exoPlayer,
            isPlaying = isPlaying,
            currentPositionMs = currentPositionMs,
            boostPercent = boostPercent,
            onBoostPercentChange = onBoostPercentChange,
            onTogglePlayPause = {
                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
            },
            onPlayPrevious = ::playPreviousTrack,
            onPlayNext = ::playNextTrack,
            onClosePlayer = ::closePlayerAndNotification,
            onBackToList = { showFullPlayer = false }
        )
        return
    }

    BackHandler(
        enabled = isSearchOpen ||
            (bottomTab == BottomTab.FOLDERS && selectedFolder != null) ||
            (bottomTab == BottomTab.PLAYLISTS && selectedPlaylistId != null)
    ) {
        if (isSearchOpen) {
            isSearchOpen = false
            searchQuery = ""
        } else if (bottomTab == BottomTab.FOLDERS) {
            selectedFolder = null
        } else if (bottomTab == BottomTab.PLAYLISTS) {
            selectedPlaylistId = null
        }
    }

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF071B36), Color(0xFF0A254A), Color(0xFF050E1C))
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF081C36))
                        .navigationBarsPadding()
                ) {
                    if (currentItem != null) {
                        Surface(
                            color = Color(0xF20A2242),
                            tonalElevation = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showFullPlayer = true }
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    SongArtworkView(
                                        context = context,
                                        uri = currentItem.uri,
                                        size = 46.dp,
                                        cornerRadius = 10.dp,
                                        isVideo = currentItem.isVideo
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = currentItem.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFF8FAFC),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Start
                                        )
                                        Text(
                                            text = "${formatDuration(currentPositionMs)} / ${formatDuration(currentItem.durationMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                    IconButton(
                                        onClick = ::playPreviousTrack,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.SkipPrevious, contentDescription = "السابق", tint = Color(0xFF7DD3FC))
                                    }
                                    FilledIconButton(
                                        onClick = {
                                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                        },
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = Color(0xFF38BDF8),
                                            contentColor = Color(0xFF04101E)
                                        ),
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = "تشغيل/إيقاف"
                                        )
                                    }
                                    IconButton(
                                        onClick = ::playNextTrack,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(Icons.Default.SkipNext, contentDescription = "التالي", tint = Color(0xFF7DD3FC))
                                    }
                                    IconButton(
                                        onClick = ::closePlayerAndNotification,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color(0xFFF87171))
                                    }
                                }
                            }
                        }
                    }

                    val navItemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        indicatorColor = Color(0x3338BDF8),
                        unselectedIconColor = Color(0xFF94A3B8),
                        unselectedTextColor = Color(0xFF94A3B8)
                    )

                    NavigationBar(containerColor = Color(0xFF081C36)) {
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.SONGS,
                            onClick = {
                                bottomTab = BottomTab.SONGS
                                selectedFolder = null
                                selectedPlaylistId = null
                            },
                            icon = { Icon(Icons.Default.MusicNote, contentDescription = null) },
                            label = {
                                Text("الأغاني", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.VIDEOS,
                            onClick = {
                                bottomTab = BottomTab.VIDEOS
                                selectedFolder = null
                                selectedPlaylistId = null
                            },
                            icon = { Icon(Icons.Default.Movie, contentDescription = null) },
                            label = {
                                Text("الفيديوهات", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.FOLDERS,
                            onClick = {
                                bottomTab = BottomTab.FOLDERS
                                selectedPlaylistId = null
                            },
                            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                            label = {
                                Text("الفولدرات", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.PLAYLISTS,
                            onClick = {
                                bottomTab = BottomTab.PLAYLISTS
                                selectedFolder = null
                                playlists = PlaylistRepository.loadPlaylists(context)
                            },
                            icon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                            label = {
                                Text("القوائم", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.FAVORITES,
                            onClick = {
                                bottomTab = BottomTab.FAVORITES
                                selectedFolder = null
                                selectedPlaylistId = null
                            },
                            icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                            label = {
                                Text("المفضلة", fontSize = 10.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgBrush)
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val headerTitle = when (bottomTab) {
                        BottomTab.SONGS -> "الأغاني"
                        BottomTab.VIDEOS -> "الفيديوهات"
                        BottomTab.FOLDERS -> selectedFolder ?: "الفولدرات"
                        BottomTab.PLAYLISTS -> selectedPlaylist?.name ?: "قوائم التشغيل"
                        BottomTab.FAVORITES -> "المفضلة"
                    }
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF8FAFC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if ((bottomTab == BottomTab.FOLDERS && selectedFolder != null) ||
                        (bottomTab == BottomTab.PLAYLISTS && selectedPlaylist != null)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (bottomTab == BottomTab.FOLDERS) selectedFolder = null
                                    if (bottomTab == BottomTab.PLAYLISTS) selectedPlaylistId = null
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع",
                                tint = Color(0xFF7DD3FC)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "رجوع",
                                color = Color(0xFF7DD3FC),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (bottomTab == BottomTab.PLAYLISTS && selectedPlaylist == null) {
                        FilledTonalButton(
                            onClick = {
                                playlistNameDraft = ""
                                showCreatePlaylistDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("جديدة", maxLines = 1, softWrap = false)
                        }
                    }

                    Surface(
                        color = if (timerRemainingSec != null) Color(0x3338BDF8) else Color(0x40102A4C),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable { showTimerDialog = true }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = "المؤقت",
                                tint = if (timerRemainingSec != null) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = timerRemainingSec?.let { formatCountdownSeconds(it) } ?: "المؤقت",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (timerRemainingSec != null) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = if (isSearchOpen || searchQuery.isNotBlank()) Color(0x3338BDF8) else Color(0x40102A4C),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable {
                            isSearchOpen = !isSearchOpen
                            if (!isSearchOpen) {
                                searchQuery = ""
                            }
                        }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "بحث",
                                tint = if (isSearchOpen || searchQuery.isNotBlank()) Color(0xFF38BDF8) else Color(0xFFE2E8F0),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Surface(
                        color = if (!isShuffleEnabled) Color(0x3338BDF8) else Color(0x40102A4C),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable {
                            exoPlayer.shuffleModeEnabled = false
                            isShuffleEnabled = false
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Repeat,
                                contentDescription = "تشغيل بالترتيب",
                                tint = if (!isShuffleEnabled) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "بالترتيب",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!isShuffleEnabled) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
                            )
                        }
                    }

                    Surface(
                        color = if (isShuffleEnabled) Color(0x3338BDF8) else Color(0x40102A4C),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable {
                            exoPlayer.shuffleModeEnabled = true
                            isShuffleEnabled = true
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = "تشغيل عشوائي",
                                tint = if (isShuffleEnabled) Color(0xFF38BDF8) else Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "عشوائي",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isShuffleEnabled) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = isSearchOpen) {
                    Column {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            placeholder = { Text("ابحث عن صوت أو فيديو...") },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF7DD3FC))
                            },
                            trailingIcon = {
                                IconButton(onClick = {
                                    searchQuery = ""
                                    isSearchOpen = false
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "إغلاق البحث", tint = Color(0xFFCBD5E1))
                                }
                            },
                            colors = whiteTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (bottomTab == BottomTab.FOLDERS && selectedFolder == null) {
                    if (folderGroups.isEmpty()) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("لا توجد مجلدات", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodyLarge)
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = onRequestPermission) { Text("تحديث الصلاحيات") }
                            }
                        }
                    } else {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(folderGroups.entries.toList(), key = { it.key }) { (folderName, itemsInFolder) ->
                                    Surface(
                                        color = Color(0x660B2242),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedFolder = folderName }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = Color(0xFF7DD3FC),
                                                modifier = Modifier.size(34.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = folderName,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFFF8FAFC),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Start
                                                )
                                                Text(
                                                    text = "${itemsInFolder.size} ملف",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color(0xFF94A3B8)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (bottomTab == BottomTab.PLAYLISTS && selectedPlaylist == null) {
                    val visiblePlaylists = playlists.filter {
                        searchQuery.isBlank() || it.name.contains(searchQuery, ignoreCase = true)
                    }
                    if (visiblePlaylists.isEmpty()) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "لا توجد قوائم تشغيل بعد",
                                    color = Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = {
                                    playlistNameDraft = ""
                                    showCreatePlaylistDialog = true
                                }) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("إنشاء قائمة تشغيل")
                                }
                            }
                        }
                    } else {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(visiblePlaylists, key = { it.id }) { pl ->
                                    val validCount = pl.itemKeys.count { it in mediaByKey }
                                    Surface(
                                        color = Color(0x660B2242),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedPlaylistId = pl.id }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                                contentDescription = null,
                                                tint = Color(0xFF38BDF8),
                                                modifier = Modifier.size(34.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = pl.name,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFFF8FAFC),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Start
                                                )
                                                Text(
                                                    text = "$validCount ملف",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color(0xFF94A3B8)
                                                )
                                            }
                                            IconButton(onClick = {
                                                playlistNameDraft = pl.name
                                                renamePlaylistTarget = pl
                                            }) {
                                                Icon(Icons.Default.Edit, contentDescription = "تعديل", tint = Color(0xFF7DD3FC))
                                            }
                                            IconButton(onClick = {
                                                playlists = PlaylistRepository.deletePlaylist(context, pl.id)
                                            }) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "حذف", tint = Color(0xFFF87171))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (filteredMedia.isEmpty()) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val emptyMsg = when {
                                bottomTab == BottomTab.FAVORITES -> "لا توجد ملفات في المفضلة"
                                bottomTab == BottomTab.PLAYLISTS -> "هذه القائمة فارغة.\nاضغط على أيقونة + بجانب أي أغنية لإضافتها هنا."
                                else -> "لا توجد ملفات مطابقة"
                            }
                            Text(
                                text = emptyMsg,
                                color = Color(0xFFCBD5E1),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center
                            )
                            if (allMedia.isEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = onRequestPermission) { Text("تحديث الصلاحيات") }
                            }
                        }
                    }
                } else {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(filteredMedia, key = { _, item -> mediaItemKey(item) }) { _, item ->
                                val key = mediaItemKey(item)
                                val isSelected = key == currentMediaKey
                                val isFavorite = key in favoriteKeys

                                Surface(
                                    color = if (isSelected) Color(0xB3133B6E) else Color(0x660B2242),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            playQueue(filteredMedia, item, openFull = true)
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp)
                                    ) {
                                        SongArtworkView(
                                            context = context,
                                            uri = item.uri,
                                            size = 56.dp,
                                            cornerRadius = 12.dp,
                                            isVideo = item.isVideo
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.bodyLarge,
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
                                                    text = "${item.folderName} • ${formatDuration(item.durationMs)}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color(0xFF94A3B8),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        if (bottomTab == BottomTab.PLAYLISTS && selectedPlaylist != null) {
                                            IconButton(
                                                onClick = {
                                                    playlists = PlaylistRepository.removeItemFromPlaylist(
                                                        context,
                                                        selectedPlaylist.id,
                                                        key
                                                    )
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = "إزالة من القائمة",
                                                    tint = Color(0xFFF87171)
                                                )
                                            }
                                        } else {
                                            IconButton(
                                                onClick = {
                                                    playlists = PlaylistRepository.loadPlaylists(context)
                                                    playlistTargetItem = item
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                                    contentDescription = "إضافة لقائمة",
                                                    tint = Color(0xFF7DD3FC)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { toggleFavorite(item) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                contentDescription = "مفضلة",
                                                tint = if (isFavorite) Color(0xFFF43F5E) else Color(0xFF94A3B8)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
