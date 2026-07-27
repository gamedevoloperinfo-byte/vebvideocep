package com.sirketadi.videocep.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sirketadi.videocep.R

private data class QuickSite(
    val name: String,
    val url: String,
    val iconRes: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeTopBar(
    tabCount: Int,
    onTabSwitcherClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onNewTabClick: () -> Unit,
    onDownloadsClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        title = {
            Text(
                text = "VideoCep",
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp
            )
        },
        actions = {
            IconButton(onClick = onTabSwitcherClick) {
                BadgedBox(
                    badge = {
                        if (tabCount > 0) {
                            Badge { Text(tabCount.toString()) }
                        }
                    }
                ) {
                    Icon(Icons.Default.FilterNone, contentDescription = "Sekmeler")
                }
            }
            IconButton(onClick = onSettingsClick) {
                Icon(Icons.Default.Settings, contentDescription = "Ayarlar")
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Menü")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Yeni Sekme") },
                        onClick = {
                            menuExpanded = false
                            onNewTabClick()
                        },
                        leadingIcon = { Icon(Icons.Default.Tab, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text("İndirilenler") },
                        onClick = {
                            menuExpanded = false
                            onDownloadsClick()
                        },
                        leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text("Ayarlar") },
                        onClick = {
                            menuExpanded = false
                            onSettingsClick()
                        },
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    DropdownMenuItem(
                        text = { Text("Hakkında") },
                        onClick = { menuExpanded = false },
                        leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) }
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        )
    )
}

@Composable
fun HomeScreen(
    tabCount: Int,
    onTabSwitcherClick: () -> Unit,
    onGo: (String) -> Unit,
    onInstagramClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onNewTabClick: () -> Unit,
    onDownloadsClick: () -> Unit
) {
    var searchText by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    val favoriteItems = remember {
        listOf(
            QuickSite("Google", "https://www.google.com", R.drawable.ic_google),
            QuickSite("YouTube", "https://www.youtube.com", R.drawable.ic_youtube),
        )
    }

    val quickAccessItems = remember {
        listOf(
            QuickSite("Facebook", "https://www.facebook.com", R.drawable.ic_facebook),
            QuickSite("Instagram", "https://www.instagram.com", R.drawable.ic_instagram),
            QuickSite("WhatsApp", "https://web.whatsapp.com", R.drawable.ic_whatsapp),
            QuickSite("TikTok", "https://www.tiktok.com", R.drawable.ic_tiktok),
            QuickSite("X", "https://x.com", R.drawable.ic_x_twitter),
            QuickSite("Dailymotion", "https://www.dailymotion.com", R.drawable.ic_dailymotion),
            QuickSite("Vimeo", "https://vimeo.com", R.drawable.ic_vimeo),
            QuickSite("Twitch", "https://www.twitch.tv", R.drawable.ic_twitch),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        HomeTopBar(
            tabCount = tabCount,
            onTabSwitcherClick = onTabSwitcherClick,
            onSettingsClick = onSettingsClick,
            onNewTabClick = onNewTabClick,
            onDownloadsClick = onDownloadsClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // Search card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                "Arayın veya URL girin",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        leadingIcon = {
                            Icon(
                                Icons.Default.Link,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            FilledIconButton(
                                onClick = { if (searchText.isNotBlank()) onGo(searchText) },
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Default.ArrowForward,
                                    contentDescription = "Git",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            if (searchText.isNotBlank()) onGo(searchText)
                        }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        )
                    )

                    Spacer(modifier = Modifier.height(20.dp))

                    // Favorites row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        favoriteItems.forEach { site ->
                            PlatformIconItem(
                                name = site.name,
                                iconRes = site.iconRes,
                                onClick = { onGo(site.url) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Quick access grid card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp)
                ) {
                    val chunked = quickAccessItems.chunked(4)
                    chunked.forEachIndexed { index, rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            rowItems.forEach { site ->
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    PlatformIconItem(
                                        name = site.name,
                                        iconRes = site.iconRes,
                                        onClick = {
                                            if (site.name == "Instagram") {
                                                onInstagramClick()
                                            } else {
                                                onGo(site.url)
                                            }
                                        }
                                    )
                                }
                            }
                            repeat(4 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                        if (index < chunked.lastIndex) {
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun PlatformIconItem(
    name: String,
    iconRes: Int,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .widthIn(min = 56.dp, max = 72.dp)
    ) {
        Surface(
            modifier = Modifier.size(48.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            tonalElevation = 1.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = name,
                    modifier = Modifier.size(28.dp),
                    tint = Color.Unspecified
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
