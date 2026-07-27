package com.sirketadi.videocep.player

import android.app.PictureInPictureParams
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.sirketadi.videocep.ui.theme.VideoCepTheme

class PlayerActivity : ComponentActivity() {
    private var playing = false

    @UnstableApi
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mediaUri = intent.getStringExtra(EXTRA_MEDIA_URI) ?: run {
            finish()
            return
        }
        val subtitleUri = intent.getStringExtra(EXTRA_SUBTITLE_URI)?.let(Uri::parse)
        setContent {
            VideoCepTheme {
                PlayerScreen(
                    uri = Uri.parse(mediaUri),
                    subtitle = subtitleUri?.let {
                        LocalSubtitle(
                            uri = it,
                            mimeType = intent.getStringExtra(EXTRA_SUBTITLE_MIME_TYPE)
                                ?: "text/vtt",
                            language = intent.getStringExtra(EXTRA_SUBTITLE_LANGUAGE),
                            label = intent.getStringExtra(EXTRA_SUBTITLE_LABEL),
                        )
                    },
                    onPlayingChanged = { playing = it },
                )
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (playing && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            enterPictureInPictureMode(PictureInPictureParams.Builder().build())
        }
    }

    companion object {
        const val EXTRA_MEDIA_URI = "media_uri"
        const val EXTRA_SUBTITLE_URI = "subtitle_uri"
        const val EXTRA_SUBTITLE_MIME_TYPE = "subtitle_mime_type"
        const val EXTRA_SUBTITLE_LANGUAGE = "subtitle_language"
        const val EXTRA_SUBTITLE_LABEL = "subtitle_label"
    }
}

@Composable
@UnstableApi
private fun PlayerScreen(
    uri: Uri,
    subtitle: LocalSubtitle?,
    onPlayingChanged: (Boolean) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val player = remember(uri, subtitle) {
        ExoPlayer.Builder(context).build().apply {
            val mediaItem = MediaItem.Builder().setUri(uri).apply {
                subtitle?.let {
                    setSubtitleConfigurations(
                        listOf(
                            MediaItem.SubtitleConfiguration.Builder(it.uri)
                                .setMimeType(it.mimeType)
                                .setLanguage(it.language)
                                .setLabel(it.label)
                                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                .build(),
                        ),
                    )
                }
            }.build()
            setMediaItem(mediaItem)
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = onPlayingChanged(isPlaying)
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = {
            PlayerView(it).apply {
                this.player = player
                setShowSubtitleButton(true)
            }
        },
    )
}

private data class LocalSubtitle(
    val uri: Uri,
    val mimeType: String,
    val language: String?,
    val label: String?,
)
