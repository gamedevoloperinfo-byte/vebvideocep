package com.sirketadi.videocep.browser

/** Independently switchable browser interception/capture layers. */
enum class BrowserCaptureLayer {
    NETWORK_INTERCEPT,
    DOM_MEDIA,
    FETCH_XHR,
    PASSIVE_PROBE,
    SERVICE_WORKER,
    FACEBOOK_CONTEXT,
}

enum class NavigationOrigin {
    USER,
    REDIRECT,
    RELOAD,
    RECOVERY,
    RESTORE,
}

sealed interface BrowserLoadState {
    data object Idle : BrowserLoadState
    data class Loading(
        val progress: Int,
        val url: String,
        val startedAt: Long,
    ) : BrowserLoadState
    data class WaitingForVisualCommit(
        val url: String,
        val progress: Int,
    ) : BrowserLoadState
    data class Interactive(
        val url: String,
        val firstVisualAt: Long,
    ) : BrowserLoadState
    data class Recovering(
        val url: String,
        val step: BlankRecoveryState,
    ) : BrowserLoadState
    data class Failed(
        val url: String,
        val failure: BrowserFailure,
    ) : BrowserLoadState
}

sealed interface BrowserFailure {
    data object NoNetwork : BrowserFailure
    data object DnsFailure : BrowserFailure
    data object Timeout : BrowserFailure
    data object ConnectionReset : BrowserFailure
    data class HttpError(val statusCode: Int, val reason: String?) : BrowserFailure
    data class SslError(val primaryError: Int) : BrowserFailure
    data object UnsafeRedirect : BrowserFailure
    data class UnsupportedScheme(val scheme: String?) : BrowserFailure
    data object RendererCrashed : BrowserFailure
    data object TooManyRedirects : BrowserFailure
    data object CleartextBlocked : BrowserFailure
    data object MixedContentBlocked : BrowserFailure
    data object SiteBlockedWebView : BrowserFailure
    data class WebViewUnavailable(
        val providerPackage: String?,
        val providerVersion: String?,
    ) : BrowserFailure
    data class WebViewInitializationFailed(
        val providerPackage: String?,
        val providerVersion: String?,
        val errorType: String,
    ) : BrowserFailure
    data class Unknown(val errorCode: Int?, val description: String?) : BrowserFailure
}

fun BrowserFailure.userMessage(): String = when (this) {
    BrowserFailure.NoNetwork -> "İnternet bağlantısı bulunamadı."
    BrowserFailure.DnsFailure -> "Site adresi çözümlenemedi."
    BrowserFailure.Timeout -> "Bağlantı zaman aşımına uğradı."
    BrowserFailure.ConnectionReset -> "Bağlantı beklenmedik şekilde kesildi."
    is BrowserFailure.HttpError -> when (statusCode) {
        401 -> "Site kimlik doğrulaması istiyor."
        403 -> "Site bu isteğe erişim izni vermedi."
        404 -> "İstenen sayfa bulunamadı."
        in 500..599 -> "Site geçici bir sunucu hatası döndürdü."
        else -> "Sayfa HTTP $statusCode hatasıyla açılamadı."
    }
    is BrowserFailure.SslError -> "Bağlantının güvenlik sertifikası doğrulanamadı."
    BrowserFailure.UnsafeRedirect -> "Güvenli olmayan yönlendirme engellendi."
    is BrowserFailure.UnsupportedScheme -> "Bu bağlantı türü desteklenmiyor: ${scheme.orEmpty()}"
    BrowserFailure.RendererCrashed -> "Sayfanın görüntüleme işlemi beklenmedik şekilde durdu."
    BrowserFailure.TooManyRedirects -> "Site çok fazla yönlendirme yaptığı için yükleme durduruldu."
    BrowserFailure.CleartextBlocked -> "Site yalnızca güvenli olmayan HTTP bağlantısı sunuyor."
    BrowserFailure.MixedContentBlocked -> "Sayfa güvenli olmayan alt kaynaklar nedeniyle tamamlanamadı."
    BrowserFailure.SiteBlockedWebView -> "Site uygulama içi tarayıcıda açılmayı engelliyor."
    is BrowserFailure.WebViewUnavailable ->
        "Android System WebView sağlayıcısı bulunamadı veya etkin değil. WebView ya da Chrome'u güncelleyip yeniden deneyin."
    is BrowserFailure.WebViewInitializationFailed ->
        "Android System WebView başlatılamadı. Uygulama kapanmadı; WebView/Chrome güncellemesini ve etkin sağlayıcıyı kontrol edin."
    is BrowserFailure.Unknown -> description?.takeIf(String::isNotBlank)
        ?: "Sayfa yüklenirken bilinmeyen bir hata oluştu."
}

data class BrowserDiagnosticsSnapshot(
    val sessionId: String,
    val url: String,
    val profile: ProfileType,
    val loadState: String,
    val captureLayers: Set<BrowserCaptureLayer>,
    val probeCount: Int,
    val blockedResourceCount: Int,
    val rendererRecoveryAttempts: Int,
    val navigationId: Long = 0L,
    val webViewVersion: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)
