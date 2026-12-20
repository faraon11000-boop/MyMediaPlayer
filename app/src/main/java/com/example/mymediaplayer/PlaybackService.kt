package com.example.mymediaplayer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Size
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

object PlaybackStateBridge {
    private val _sleepTimerRemainingSec = MutableStateFlow<Int?>(null)
    val sleepTimerRemainingSec: StateFlow<Int?> = _sleepTimerRemainingSec.asStateFlow()

    @Volatile
    private var sleepTimerEndElapsedMs: Long? = null

    fun startSleepTimer(minutes: Int) {
        val clampedMin = minutes.coerceIn(1, 720)
        sleepTimerEndElapsedMs = SystemClock.elapsedRealtime() + clampedMin * 60_000L
        _sleepTimerRemainingSec.value = clampedMin * 60
    }

    fun cancelSleepTimer() {
        sleepTimerEndElapsedMs = null
        _sleepTimerRemainingSec.value = null
    }

    internal fun tickAndCheckExpired(): Boolean {
        val endMs = sleepTimerEndElapsedMs ?: return false
        val remainingMs = endMs - SystemClock.elapsedRealtime()
        return if (remainingMs <= 0L) {
            sleepTimerEndElapsedMs = null
            _sleepTimerRemainingSec.value = null
            true
        } else {
            _sleepTimerRemainingSec.value = ((remainingMs + 999L) / 1000L).toInt()
            false
        }
    }
}

class PlaybackService : MediaSessionService() {

    companion object {
        const val ACTION_CLOSE_PLAYER = "com.example.mymediaplayer.ACTION_CLOSE_PLAYER"
        const val ACTION_SET_BOOST = "com.example.mymediaplayer.ACTION_SET_BOOST"
        const val EXTRA_BOOST_PERCENT = "boost_percent"

        private const val BOOST_PREFS_NAME = "audio_boost_prefs"
        private const val KEY_BOOST_PERCENT = "boost_percent"
        private const val MIN_BOOST_PERCENT = 100
        private const val MAX_BOOST_PERCENT = 250
    }

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var activeAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var boostPercent: Int = MIN_BOOST_PERCENT

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var artworkJob: Job? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        val boostPrefs = getSharedPreferences(BOOST_PREFS_NAME, Context.MODE_PRIVATE)
        boostPercent = boostPrefs.getInt(KEY_BOOST_PERCENT, MIN_BOOST_PERCENT)
            .coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(android.R.drawable.ic_media_play)
        }
        setMediaNotificationProvider(notificationProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exoPlayer = player

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                applyStereoBoost(audioSessionId, boostPercent)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                applyStereoBoost(player.audioSessionId, boostPercent)
                if (mediaItem != null) {
                    loadArtworkForCurrentItem(player.currentMediaItemIndex, mediaItem)
                }
            }
        })

        val closeExtras = Bundle().apply {
            putInt(DefaultMediaNotificationProvider.COMMAND_KEY_COMPACT_VIEW_INDEX, 3)
        }
        val closeButton = CommandButton.Builder(CommandButton.ICON_STOP)
            .setCustomIconResId(android.R.drawable.ic_menu_close_clear_cancel)
            .setDisplayName("إغلاق")
            .setSessionCommand(SessionCommand(ACTION_CLOSE_PLAYER, Bundle.EMPTY))
            .setExtras(closeExtras)
            .build()

        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java)
        val sessionPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionPendingIntent)
            .setCustomLayout(ImmutableList.of(closeButton))
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo
                ): MediaSession.ConnectionResult {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(ACTION_CLOSE_PLAYER, Bundle.EMPTY))
                        .add(SessionCommand(ACTION_SET_BOOST, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(sessionCommands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle
                ): ListenableFuture<SessionResult> {
                    return when (customCommand.customAction) {
                        ACTION_CLOSE_PLAYER -> {
                            closePlayerAndStopService()
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        ACTION_SET_BOOST -> {
                            val nextBoost = args.getInt(EXTRA_BOOST_PERCENT, boostPercent)
                                .coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)
                            boostPercent = nextBoost
                            boostPrefs.edit().putInt(KEY_BOOST_PERCENT, nextBoost).apply()
                            exoPlayer?.let { applyStereoBoost(it.audioSessionId, nextBoost) }
                            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        else -> super.onCustomCommand(session, controller, customCommand, args)
                    }
                }
            })
            .build()

        serviceScope.launch {
            while (isActive) {
                if (PlaybackStateBridge.tickAndCheckExpired()) {
                    closePlayerAndStopService()
                }
                delay(1000L)
            }
        }
    }

    private fun closePlayerAndStopService() {
        PlaybackStateBridge.cancelSleepTimer()
        exoPlayer?.apply {
            pause()
            stop()
            clearMediaItems()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun applyStereoBoost(sessionId: Int, percent: Int) {
        val clamped = percent.coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return
        try {
            if (loudnessEnhancer == null || activeAudioSessionId != sessionId) {
                loudnessEnhancer?.release()
                loudnessEnhancer = LoudnessEnhancer(sessionId)
                activeAudioSessionId = sessionId
            }
            val extraPercent = (clamped - MIN_BOOST_PERCENT).coerceAtLeast(0)
            val gainMilliBels = (extraPercent * 24).coerceIn(0, 3600)
            loudnessEnhancer?.setTargetGain(gainMilliBels)
            loudnessEnhancer?.enabled = extraPercent > 0
        } catch (_: Exception) {
        }
    }

    private fun loadArtworkForCurrentItem(index: Int, item: MediaItem) {
        if (item.mediaMetadata.artworkData != null) return
        val uri = item.localConfiguration?.uri ?: return
        val isVideo = item.mediaId.startsWith("true_")

        artworkJob?.cancel()
        artworkJob = serviceScope.launch {
            val artBytes = withContext(Dispatchers.IO) {
                extractArtworkBytes(this@PlaybackService, uri, isVideo)
                    ?: buildFallbackArtworkBytes()
            }
            val player = exoPlayer ?: return@launch
            if (index in 0 until player.mediaItemCount) {
                val currentAtIdx = player.getMediaItemAt(index)
                if (currentAtIdx.mediaId == item.mediaId && currentAtIdx.mediaMetadata.artworkData == null) {
                    val updatedMetadata = currentAtIdx.mediaMetadata.buildUpon()
                        .setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                        .build()
                    val updatedItem = currentAtIdx.buildUpon()
                        .setMediaMetadata(updatedMetadata)
                        .build()
                    player.replaceMediaItem(index, updatedItem)
                }
            }
        }
    }

    private fun extractArtworkBytes(context: Context, uri: Uri, isVideo: Boolean): ByteArray? {
        return runCatching {
            val rawBitmap: Bitmap? = if (isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(uri, Size(384, 384), null)
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    retriever.embeddedPicture?.let {
                        BitmapFactory.decodeByteArray(it, 0, it.size)
                    } ?: if (isVideo) retriever.frameAtTime else null
                } finally {
                    runCatching { retriever.release() }
                }
            }

            rawBitmap?.let { bmp ->
                val maxDim = 384
                val scaled = if (bmp.width > maxDim || bmp.height > maxDim) {
                    val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                    Bitmap.createScaledBitmap(
                        bmp,
                        (bmp.width * ratio).toInt().coerceAtLeast(1),
                        (bmp.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    bmp
                }
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()
                out.toByteArray()
            }
        }.getOrNull()
    }

    private fun buildFallbackArtworkBytes(): ByteArray {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(0xFF0A254A.toInt())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF38BDF8.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(size / 2f, size / 2f, 44f, paint)
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF071B36.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(size / 2f, size / 2f, 16f, innerPaint)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
        bmp.recycle()
        return out.toByteArray()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            pauseAllPlayersAndStopSelf()
        }
    }

    override fun onDestroy() {
        artworkJob?.cancel()
        serviceScope.cancel()
        try {
            loudnessEnhancer?.release()
        } catch (_: Exception) {
        }
        loudnessEnhancer = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        super.onDestroy()
    }
}
