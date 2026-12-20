bottomBar = {
    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
        if (currentItem != null) {
            Surface(
                color = Color(0xF20A2242),
                modifier = Modifier.fillMaxWidth().clickable { showFullPlayer = true }
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        SongArtworkView(
                            context = context,
                            uri = currentItem.uri,
                            size = 46.dp,
                            cornerRadius = 10.dp,
                            isVideo = currentItem.isVideo
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = currentItem.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.End
                            )
                            Text(
                                text = "${formatDuration(currentPositionMs)} / ${formatDuration(currentItem.durationMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        IconButton(onClick = onPrev) { Icon(Icons.Default.SkipPrevious, contentDescription = "السابق") }
                        FilledIconButton(onClick = onTogglePlay) {
                            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = "تشغيل/إيقاف")
                        }
                        IconButton(onClick = onNext) { Icon(Icons.Default.SkipNext, contentDescription = "التالي") }
                    }
                }
            }
        }

        NavigationBar(containerColor = Color(0xFF081C36)) {
            NavigationBarItem(
                selected = bottomTab == BottomTab.MUSIC,
                onClick = { bottomTab = BottomTab.MUSIC; selectedFolder = null },
                icon = { Icon(Icons.Default.MusicNote, contentDescription = null) },
                label = { Text("الموسيقى") }
            )
            NavigationBarItem(
                selected = bottomTab == BottomTab.FOLDERS,
                onClick = { bottomTab = BottomTab.FOLDERS },
                icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                label = { Text("الفولدرات") }
            )
            NavigationBarItem(
                selected = bottomTab == BottomTab.FAVORITES,
                onClick = { bottomTab = BottomTab.FAVORITES },
                icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                label = { Text("المفضلة") }
            )
        }
    }
}
