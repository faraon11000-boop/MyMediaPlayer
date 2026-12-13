package com.example.mymediaplayer

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

private val BluePlayerColorScheme = darkColorScheme(
    primary = Color(0xFF38BDF8),
    secondary = Color(0xFF0284C7),
    background = Color(0xFF071324),
    surface = Color(0xFF0D1E36),
    onPrimary = Color(0xFF04101E),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFE2E8F0)
)

class AudioBoostController {
    private var enhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = 0
    private var currentBoostPercent: Int = 100

    fun applyBoost(audioSessionId: Int, boostPercent: Int) {
        currentBoostPercent = boostPercent.coerceIn(100, 300)
        if (audioSessionId == 0 || audioSessionId == AudioManager.AUDIO_SESSION_ID_GENERATE) {
            return
        }

        if (currentSessionId != audioSessionId || enhancer == null) {
            release()
            currentSessionId = audioSessionId
            enhancer = try {
                LoudnessEnhancer(audioSessionId)
            } catch (_: Exception) {
                null
            }
        }

        val targetGainMb = if (currentBoostPercent <= 100) {
            0
        } else {
            (currentBoostPercent - 100) * 15
        }

        try {
            enhancer?.setTargetGain(targetGainMb)
            enhancer?.enabled = currentBoostPercent > 100
        } catch (_: Exception) {
        }
    }

    fun release() {
        try {
            enhancer?.enabled = false
            enhancer?.release()
        } catch (_: Exception) {
        }
        enhancer = null
        currentSessionId = 0
    }
}

class MainActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private val audioBoostController = AudioBoostController()
    private var mediaItemsState by mutableStateOf<List<MediaItemModel>>(emptyList())
    private var boostPercentState by mutableIntStateOf(100)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            loadMediaFromDevice()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val player = exoPlayer ?: ExoPlayer.Builder(this).build().also { createdPlayer ->
            createdPlayer.repeatMode = Player.REPEAT_MODE_OFF
            createdPlayer.addListener(object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    audioBoostController.applyBoost(audioSessionId, boostPercentState)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    audioBoostController.applyBoost(createdPlayer.audioSessionId, boostPercentState)
                }
            })
            exoPlayer = createdPlayer
        }

        audioBoostController.applyBoost(player.audioSessionId, boostPercentState)

        if (hasMediaPermissions()) {
            loadMediaFromDevice()
        } else {
            requestMediaPermissions()
        }

        setContent {
            MaterialTheme(colorScheme = BluePlayerColorScheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppBackgroundContainer {
                        MainScreen(
                            allMedia = mediaItemsState,
                            exoPlayer = player,
                            boostPercent = boostPercentState,
                            onBoostPercentChange = { newBoost ->
                                boostPercentState = newBoost.coerceIn(100, 300)
                                audioBoostController.applyBoost(player.audioSessionId, boostPercentState)
                            },
                            onRequestPermission = { requestMediaPermissions() }
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        if (isChangingConfigurations) {
            super.onDestroy()
            return
        }
        audioBoostController.release()
        exoPlayer?.release()
        exoPlayer = null
        super.onDestroy()
    }

    private fun loadMediaFromDevice() {
        mediaItemsState = MediaRepository(this).getAllMedia()
    }

    private fun requiredPermissions(): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    private fun hasMediaPermissions(): Boolean {
        return requiredPermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestMediaPermissions() {
        val missing = requiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            loadMediaFromDevice()
        }
    }
}

@Composable
fun AppBackgroundContainer(content: @Composable () -> Unit) {
    val gradient = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF081A33),
            Color(0xFF0B2545),
            Color(0xFF06101E)
        )
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(gradient)
    ) {
        content()
    }
}
