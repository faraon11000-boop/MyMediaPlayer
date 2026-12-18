                // حافة سحب خفية على اليمين لإظهار وضبط شريط الصوت الرأسي حتى 200%
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(0.75f)
                        .width(28.dp)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = {
                                    dragAccumulatedY = 0f
                                    showRightBoostIndicator = true
                                    boostHideCounter += 1
                                },
                                onDragEnd = {
                                    dragAccumulatedY = 0f
                                    boostHideCounter += 1
                                },
                                onDragCancel = {
                                    dragAccumulatedY = 0f
                                    boostHideCounter += 1
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    adjustBoostFromRightGesture(dragAmount.y)
                                }
                            )
                        }
                )

                // شريط تعلية الصوت الرأسي على اليمين (أطول، يختفي تلقائياً، ويستجيب للمس والسحب)
                AnimatedVisibility(
                    visible = showRightBoostIndicator,
                    enter = fadeIn(animationSpec = tween(160)),
                    exit = fadeOut(animationSpec = tween(350)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                ) {
                    val clampedBoost = boostPercent.coerceIn(100, 200)
                    val progress = (clampedBoost - 100) / 100f
                    val barHeight = 220.dp

                    Surface(
                        color = Color(0xF0081C36),
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 8.dp
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VolumeUp,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(20.dp)
                            )

                            Box(
                                contentAlignment = Alignment.BottomCenter,
                                modifier = Modifier
                                    .width(34.dp)
                                    .height(barHeight)
                                    .pointerInput(Unit) {
                                        detectTapGestures { offset ->
                                            val ratio = 1f - (offset.y / size.height.toFloat().coerceAtLeast(1f))
                                            val nextBoost = (100f + ratio.coerceIn(0f, 1f) * 100f).toInt()
                                            onBoostPercentChange(nextBoost.coerceIn(100, 200))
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
                                                val nextBoost = (100f + ratio.coerceIn(0f, 1f) * 100f).toInt()
                                                onBoostPercentChange(nextBoost.coerceIn(100, 200))
                                                boostHideCounter += 1
                                            }
                                        )
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(8.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0x337DD3FC))
                                )
                                Box(
                                    modifier = Modifier
                                        .width(8.dp)
                                        .fillMaxHeight(progress.coerceIn(0.03f, 1f))
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFF38BDF8))
                                )
                            }

                            Text(
                                text = "$clampedBoost%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF8FAFC)
                            )
                        }
                    }
                }
