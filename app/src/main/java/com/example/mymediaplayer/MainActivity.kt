package com.example.mymediaplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

private class AudioBoostController {
    private var enhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var targetPercent: Int = 100

    fun applyBoost(audioSessionId: Int, percent: Int) {
        targetPercent = percent.coerceIn(100, 300)
        if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
            if (currentSessionId != audioSessionId || enhancer == null) {
                release()
                currentSessionId = audioSessionId
                try {
                    enhancer = LoudnessEnhancer(audioSessionId)
                } catch (_: Exception) {
                    enhancer = null
                }
            }
        }
        val extraGainMb = ((targetPercent - 100) * 15).coerceAtLeast(0)
        enhancer?.let { fx ->
            try {
                fx.setTargetGain(extraGainMb)
                fx.enabled = targetPercent > 100
            } catch (_: Exception) {
            }
        }
    }

    fun release() {
        try {
            enhancer?.enabled = false
            enhancer?.release()
        } catch (_: Exception) {
        } finally {
            enhancer = null
            currentSessionId = C.AUDIO_SESSION_ID_UNSET
        }
    }
}

class MainActivity : ComponentActivity() {

    private var mediaItemsState by mutableStateOf<List<MediaItemModel>>(emptyList())
    private var boostPercentState by mutableIntStateOf(100)
    private var externalMediaState by mutableStateOf<MediaItemModel?>(null)
    private var exoPlayerInstance: ExoPlayer? = null
    private val audioBoostController = AudioBoostController()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _: Map<String, Boolean> ->
        refreshMedia()
        handleIncomingIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val player = ExoPlayer.Builder(this).build().apply {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
            setAudioAttributes(attrs, true)
            setHandleAudioBecomingNoisy(true)
            // الحفاظ على مسار الاستريو الكامل دون دمج قنوات اليمين واليسار في أحادي
            skipSilenceEnabled = false
        }
        exoPlayerInstance = player

        refreshMedia()
        handleIncomingIntent(intent)

        setContent {
            val bgGradient = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF06162B),
                    Color(0xFF0A2342),
                    Color(0xFF040C18)
                )
            )

            DisposableEffect(player) {
                val listener = object : Player.Listener {
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        audioBoostController.applyBoost(audioSessionId, boostPercentState)
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        audioBoostController.applyBoost(player.audioSessionId, boostPercentState)
                    }
                }
                player.addListener(listener)
                audioBoostController.applyBoost(player.audioSessionId, boostPercentState)

                onDispose {
                    player.removeListener(listener)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgGradient)
            ) {
                MainScreen(
                    allMedia = mediaItemsState,
                    externalItem = externalMediaState,
                    exoPlayer = player,
                    boostPercent = boostPercentState,
                    onBoostPercentChange = { newBoost: Int ->
                        boostPercentState = newBoost.coerceIn(100, 300)
                        audioBoostController.applyBoost(player.audioSessionId, boostPercentState)
                    },
                    onRequestPermission = { requestMediaPermissionsIfNeeded() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        requestMediaPermissionsIfNeeded()
        refreshMedia()
    }

    override fun onDestroy() {
        audioBoostController.release()
        exoPlayerInstance?.release()
        exoPlayerInstance = null
        super.onDestroy()
    }

    private fun handleIncomingIntent(incomingIntent: Intent?) {
        if (incomingIntent?.action != Intent.ACTION_VIEW) return
        val uri: Uri = incomingIntent.data ?: return
        val mimeType = incomingIntent.type ?: contentResolver.getType(uri) ?: ""
        val isVideo = mimeType.startsWith("video/", ignoreCase = true) ||
            uri.toString().matches(Regex(".*\\.(mp4|mkv|avi|mov|webm|3gp)(\\?.*)?$", RegexOption.IGNORE_CASE))

        val matchedExisting = mediaItemsState.find { it.uri == uri }
        val item = matchedExisting ?: MediaItemModel(
            id = uri.toString().hashCode().toLong(),
            title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "ملف وسائط",
            uri = uri,
            folderName = "ملف خارجي",
            durationMs = 0L,
            isVideo = isVideo
        )

        externalMediaState = item
        exoPlayerInstance?.let { player ->
            player.stop()
            player.clearMediaItems()
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            player.playWhenReady = true
            player.play()
        }
    }

    private fun refreshMedia() {
        mediaItemsState = MediaRepository.loadAllMedia(this)
    }

    private fun requestMediaPermissionsIfNeeded() {
        val neededPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

        val missing = neededPermissions.filter { perm: String ->
            ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }
}
