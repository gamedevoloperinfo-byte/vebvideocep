package com.sirketadi.videocep.settings

import android.webkit.CookieManager
import android.webkit.WebStorage
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.os.LocaleListCompat
import com.sirketadi.videocep.BuildConfig
import com.sirketadi.videocep.R
import com.sirketadi.videocep.download.DownloadEnqueuer
import com.sirketadi.videocep.browser.BrowserCompatibilityRegistry
import com.sirketadi.videocep.browser.BrowserViewModel
import com.sirketadi.videocep.browser.SiteCompatibilityStore
import com.sirketadi.videocep.browser.engine.BrowserWebViewFactory
import com.sirketadi.videocep.browser.engine.BrowserWebViewSettingsApplier
import com.sirketadi.videocep.browser.engine.WebViewPurpose
import com.sirketadi.videocep.browser.engine.WebViewCreationResult
import com.sirketadi.videocep.browser.instagram.InstagramSessionProvider

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val browserViewModel: BrowserViewModel = viewModel()
    var wifiOnly by remember { mutableStateOf(settings.wifiOnly) }
    var adBlocking by remember { mutableStateOf(settings.adBlocking) }
    var rightsAccepted by remember { mutableStateOf(settings.rightsConfirmationAccepted) }
    val instagramSessionProvider = remember(context) {
        InstagramSessionProvider(appContext = context.applicationContext)
    }
    val webViewProvider = remember(context) {
        BrowserWebViewFactory.currentProvider(context)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(
            text = stringResource(R.string.settings),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        SettingsGroup(title = "Kurulu sürüm doğrulaması") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Sürüm: ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "Paket: ${context.packageName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Target SDK: ${context.applicationInfo.targetSdkVersion} • Cihaz API: ${android.os.Build.VERSION.SDK_INT}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "WebView: ${webViewProvider.packageName ?: "sağlayıcı bulunamadı"}" +
                        (webViewProvider.versionName?.let { " • $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SettingsGroup(title = stringResource(R.string.download_settings)) {
            SettingSwitch(
                title = stringResource(R.string.wifi_only),
                checked = wifiOnly,
                onCheckedChange = {
                    wifiOnly = it
                    settings.wifiOnly = it
                    DownloadEnqueuer.updateNetworkConstraint(context, it)
                },
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            SettingSwitch(
                title = stringResource(R.string.ad_blocking),
                checked = adBlocking,
                onCheckedChange = {
                    adBlocking = it
                    settings.adBlocking = it
                },
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            var concurrentDownloads by remember { mutableStateOf(settings.concurrentDownloads) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Eşzamanlı İndirme",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3).forEach { count ->
                        val isSelected = count == concurrentDownloads
                        Button(
                            onClick = {
                                concurrentDownloads = count
                                settings.concurrentDownloads = count
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            Text(count.toString())
                        }
                    }
                }
            }
        }

        SettingsGroup(title = stringResource(R.string.language_settings)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.language),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("tr"))
                    }) {
                        Text(stringResource(R.string.turkish))
                    }
                    Button(onClick = {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en"))
                    }) {
                        Text(stringResource(R.string.english))
                    }
                }
            }
        }

        SettingsGroup(title = "Yasal kullanım ve Instagram") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Yalnızca size ait olan veya indirme iznine sahip olduğunuz içerikleri indirin.",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "Özel hesap koruması, CAPTCHA, güvenlik doğrulaması, DRM veya erişim kontrolleri aşılmaz. Instagram girişi yalnızca gerçek Instagram WebView sayfasında yapılır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (rightsAccepted) "İndirme kullanım onayı verildi." else "İlk indirmede kullanım onayı gösterilecek.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )
            Button(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                onClick = {
                    settings.rightsConfirmationAccepted = false
                    rightsAccepted = false
                    Toast.makeText(
                        context,
                        "Kullanım onayı bir sonraki indirmede yeniden gösterilecek",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            ) {
                Text("Kullanım onayını yeniden göster")
            }
            OutlinedButton(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                onClick = {
                    instagramSessionProvider.clearInstagramSession()
                    browserViewModel.sessionManager.sessions.forEach { session ->
                        session.requestContextStore.clearFor("https://www.instagram.com/")
                    }
                    Toast.makeText(
                        context,
                        "Instagram çerezleri temizlendi; açık Instagram sekmelerini yenileyin",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            ) {
                Text("Instagram oturumunu temizle")
            }
        }

        SettingsGroup(title = stringResource(R.string.app_data_settings)) {
            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                onClick = {
                    SiteCompatibilityStore(context).clear()
                },
            ) {
                Text("Site uyumluluk kayıtlarını sıfırla")
            }
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                onClick = {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                    WebStorage.getInstance().deleteAllData()
                    SiteCompatibilityStore(context).clear()
                    when (
                        val creation = BrowserWebViewFactory.createSafely(
                            context,
                            WebViewPurpose.PREWARM,
                        )
                    ) {
                        is WebViewCreationResult.Success -> {
                            val utilityWebView = creation.webView
                            runCatching {
                                BrowserWebViewSettingsApplier.apply(
                                    context,
                                    utilityWebView,
                                    BrowserCompatibilityRegistry.SAFE_BASELINE,
                                    WebViewPurpose.PREWARM,
                                )
                                utilityWebView.clearCache(true)
                                utilityWebView.clearHistory()
                            }
                            runCatching { utilityWebView.destroy() }
                        }

                        is WebViewCreationResult.Failure -> {
                            com.sirketadi.videocep.browser.DebugLogger.log(
                                "SETTINGS_UTILITY_WEBVIEW_FAILED",
                                "provider=${creation.provider.packageName.orEmpty()} | type=${creation.errorType}",
                            )
                        }
                    }
                },
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.clear_browser_data),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.clear_browser_data_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column {
                content()
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimaryContainer,
                checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
            )
        )
    }
}
