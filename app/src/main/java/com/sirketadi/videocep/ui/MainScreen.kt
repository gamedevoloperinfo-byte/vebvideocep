package com.sirketadi.videocep.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.sirketadi.videocep.MainActivity
import com.sirketadi.videocep.R
import com.sirketadi.videocep.browser.BrowserScreen
import com.sirketadi.videocep.download.DownloadsScreen
import com.sirketadi.videocep.settings.SettingsScreen

private enum class Destination(
    val label: Int,
    val icon: ImageVector,
) {
    BROWSER(R.string.browser, Icons.Default.Language),
    DOWNLOADS(R.string.downloads, Icons.Default.Download),
    SETTINGS(R.string.settings, Icons.Default.Settings),
}

@Composable
fun MainScreen(
    sharedUrl: String?,
    initialDestination: String?,
    autoOpenInstagram: Boolean = false,
    initialDownloadId: String? = null,
    requestToken: Long = 0L,
) {
    var destination by rememberSaveable {
        mutableStateOf(
            if (initialDestination.equals(MainActivity.DESTINATION_DOWNLOADS, ignoreCase = true)) {
                Destination.DOWNLOADS
            } else {
                Destination.BROWSER
            },
        )
    }
    var pendingSharedUrl by rememberSaveable { mutableStateOf(sharedUrl) }
    var pendingDownloadId by rememberSaveable { mutableStateOf(initialDownloadId) }

    LaunchedEffect(requestToken) {
        if (initialDestination.equals(MainActivity.DESTINATION_DOWNLOADS, ignoreCase = true)) {
            destination = Destination.DOWNLOADS
        } else if (initialDestination.equals(MainActivity.DESTINATION_BROWSER, ignoreCase = true)) {
            destination = Destination.BROWSER
        }
        if (!initialDownloadId.isNullOrBlank()) pendingDownloadId = initialDownloadId
        pendingSharedUrl = when {
            autoOpenInstagram -> "videocep://open_instagram"
            !sharedUrl.isNullOrBlank() -> sharedUrl
            else -> pendingSharedUrl
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                tonalElevation = 0.dp,
            ) {
                Destination.entries.forEach { item ->
                    NavigationBarItem(
                        selected = item == destination,
                        onClick = { destination = item },
                        icon = { Icon(item.icon, contentDescription = stringResource(item.label)) },
                        label = { Text(stringResource(item.label)) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
            when (destination) {
                Destination.BROWSER -> BrowserScreen(
                    initialUrl = pendingSharedUrl,
                    modifier = Modifier.padding(padding),
                    onSettingsClick = { destination = Destination.SETTINGS },
                    onDownloadsClick = { destination = Destination.DOWNLOADS },
                    onInstagramConsumed = { pendingSharedUrl = null },
                )
                Destination.DOWNLOADS -> DownloadsScreen(
                    modifier = Modifier.padding(padding),
                    initialDownloadId = pendingDownloadId,
                )
                Destination.SETTINGS -> SettingsScreen(modifier = Modifier.padding(padding))
            }
        }
    }
}
