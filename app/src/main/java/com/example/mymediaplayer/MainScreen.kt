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
