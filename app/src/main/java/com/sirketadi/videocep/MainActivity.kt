package com.sirketadi.videocep

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sirketadi.videocep.ui.MainScreen
import com.sirketadi.videocep.ui.theme.VideoCepTheme

class MainActivity : ComponentActivity() {
    private var requestSequence = 0L
    private var launchRequest by mutableStateOf(MainLaunchRequest())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        launchRequest = parseIntent(intent, nextRequestToken())
        setContent {
            val request = launchRequest
            VideoCepTheme {
                MainScreen(
                    sharedUrl = request.sharedUrl,
                    initialDestination = request.destination,
                    autoOpenInstagram = request.openInstagram,
                    initialDownloadId = request.downloadId,
                    requestToken = request.requestToken,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchRequest = parseIntent(intent, nextRequestToken())
    }

    private fun nextRequestToken(): Long = ++requestSequence

    private fun parseIntent(intent: Intent?, requestToken: Long): MainLaunchRequest {
        val sharedUrl = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        return MainLaunchRequest(
            sharedUrl = sharedUrl,
            destination = when {
                intent?.getStringExtra(EXTRA_OPEN_DESTINATION)
                    .equals(DESTINATION_DOWNLOADS, ignoreCase = true) -> DESTINATION_DOWNLOADS
                intent?.action == ACTION_OPEN_BROWSER ||
                    intent?.action == ACTION_OPEN_INSTAGRAM -> DESTINATION_BROWSER
                else -> intent?.getStringExtra(EXTRA_OPEN_DESTINATION)
            },
            openInstagram = intent?.action == ACTION_OPEN_INSTAGRAM,
            downloadId = intent?.getStringExtra(EXTRA_DOWNLOAD_ID),
            requestToken = requestToken,
        )
    }

    private data class MainLaunchRequest(
        val sharedUrl: String? = null,
        val destination: String? = null,
        val openInstagram: Boolean = false,
        val downloadId: String? = null,
        val requestToken: Long = 0L,
    )

    companion object {
        const val EXTRA_OPEN_DESTINATION = "OPEN_DESTINATION"
        const val EXTRA_DOWNLOAD_ID = "DOWNLOAD_ID"
        const val DESTINATION_DOWNLOADS = "DOWNLOADS"
        const val DESTINATION_BROWSER = "BROWSER"
        const val ACTION_OPEN_INSTAGRAM = "com.sirketadi.videocep.OPEN_INSTAGRAM"
        const val ACTION_OPEN_BROWSER = "com.sirketadi.videocep.OPEN_BROWSER"
    }
}
