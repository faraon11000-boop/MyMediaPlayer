package com.example.mymediaplayer

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MIN_BOOST_PERCENT = 100
private const val MAX_BOOST_PERCENT = 250
private const val BOOST_PREFS_NAME = "audio_boost_prefs"
private const val KEY_BOOST_PERCENT = "boost_percent"
private const val KEY_ASKED_NOTIF_ONCE = "asked_notif_once"

class MainActivity : ComponentActivity() {

    private val externalUriState = mutableStateOf<Uri?>(null)
    private val hasMediaPermState = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasMediaPermState.value = hasMediaPermissions()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            externalUriState.value = intent.data
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        hasMediaPermState.value = hasMediaPermissions()
        if (intent?.action == Intent.ACTION_VIEW) {
            externalUriState.value = intent.data
        }

        val boostPrefs = getSharedPreferences(BOOST_PREFS_NAME, MODE_PRIVATE)
        val initialBoost = boostPrefs.getInt(KEY_BOOST_PERCENT, MIN_BOOST_PERCENT)
            .coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !boostPrefs.getBoolean(KEY_ASKED_NOTIF_ONCE, false) &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            boostPrefs.edit().putBoolean(KEY_ASKED_NOTIF_ONCE, true).apply()
            requestAllPermissions()
        }

        setContent {
            var boostPercent by remember { mutableIntStateOf(initialBoost) }
            val hasPermission by hasMediaPermState
            var mediaItems by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
            var mediaController by remember { mutableStateOf<MediaController?>(null) }
            val externalUri by externalUriState

            DisposableEffect(Unit) {
                val sessionToken = SessionToken(
                    this@MainActivity,
                    ComponentName(this@MainActivity, PlaybackService::class.java)
                )
                val controllerFuture = MediaController.Builder(this@MainActivity, sessionToken).buildAsync()
                controllerFuture.addListener(
                    {
                        runCatching {
                            mediaController = controllerFuture.get()
                        }
                    },
                    ContextCompat.getMainExecutor(this@MainActivity)
                )
                onDispose {
                    mediaController = null
                    MediaController.releaseFuture(controllerFuture)
                }
            }

            LaunchedEffect(hasPermission) {
                if (hasPermission) {
                    mediaItems = withContext(Dispatchers.IO) {
                        MediaRepository.loadAllMedia(this@MainActivity)
                    }
                }
            }

            val externalItem = remember(externalUri, mediaItems) {
                val uri = externalUri ?: return@remember null
                mediaItems.firstOrNull { it.uri == uri } ?: MediaItemModel(
                    id = uri.hashCode().toLong(),
                    title = uri.lastPathSegment?.substringAfterLast('/') ?: "ملف خارجي",
                    uri = uri,
                    folderName = "خارجي",
                    durationMs = 0L,
                    isVideo = contentResolver.getType(uri)?.startsWith("video/") == true
                )
            }

            val controller = mediaController

            if (!hasPermission) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF050E1C)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "يلزم منح صلاحية الوصول للملفات الصوتية والفيديو",
                            color = Color(0xFFF8FAFC),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(onClick = { requestAllPermissions() }) {
                            Text("منح الصلاحية")
                        }
                    }
                }
            } else if (controller == null) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF050E1C)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(color = Color(0xFF38BDF8))
                    }
                }
            } else {
                MainScreen(
                    allMedia = mediaItems,
                    externalItem = externalItem,
                    exoPlayer = controller,
                    boostPercent = boostPercent,
                    onBoostPercentChange = { nextBoost ->
                        val clamped = nextBoost.coerceIn(MIN_BOOST_PERCENT, MAX_BOOST_PERCENT)
                        boostPercent = clamped
                        boostPrefs.edit().putInt(KEY_BOOST_PERCENT, clamped).apply()
                        controller.sendCustomCommand(
                            SessionCommand(PlaybackService.ACTION_SET_BOOST, Bundle.EMPTY),
                            bundleOf(PlaybackService.EXTRA_BOOST_PERCENT to clamped)
                        )
                    },
                    onRequestPermission = { requestAllPermissions() }
                )
            }
        }
    }

    private fun hasMediaPermissions(): Boolean {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return required.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestAllPermissions() {
        val required = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(required)
    }
}
