package com.sirketadi.videocep.browser.instagram

sealed interface InstagramError {
    data object InvalidUrl : InstagramError
    data object UnsupportedUrl : InstagramError
    data object LoginRequired : InstagramError
    data object PrivateOrUnauthorized : InstagramError
    data object ContentNotFound : InstagramError
    data object RegionRestricted : InstagramError
    data object RateLimited : InstagramError
    data object ChallengeRequired : InstagramError
    data object NoMediaFound : InstagramError
    data object NetworkUnavailable : InstagramError
    data class HttpError(val code: Int) : InstagramError
    data object SessionExpired : InstagramError
    data object ParserChanged : InstagramError
    data class Unknown(val safeMessage: String) : InstagramError
}

fun InstagramError.userMessage(): String = when (this) {
    InstagramError.InvalidUrl -> "Geçerli bir Instagram bağlantısı girin."
    InstagramError.UnsupportedUrl -> "Bu Instagram bağlantı türü desteklenmiyor."
    InstagramError.LoginRequired -> "Instagram bu bağlantı için oturum istiyor. Instagram'ı açıp kendi hesabınızla giriş yaptıktan sonra tekrar deneyin."
    InstagramError.PrivateOrUnauthorized -> "Bu içerik özel, erişim izniniz yok veya indirmeye uygun değil."
    InstagramError.ContentNotFound -> "Instagram içeriği bulunamadı veya kaldırılmış."
    InstagramError.RegionRestricted -> "Bu içerik bulunduğunuz bölgede kullanılamıyor."
    InstagramError.RateLimited -> "Instagram çok fazla istek algıladı. Bir süre sonra tekrar deneyin."
    InstagramError.ChallengeRequired -> "Instagram güvenlik doğrulaması istiyor. Uygulama içindeki Instagram sayfasından doğrulamayı tamamlayın."
    InstagramError.NoMediaFound -> "Bu bağlantıda indirilebilir video bulunamadı."
    InstagramError.NetworkUnavailable -> "Ağ bağlantısı kurulamadı."
    is InstagramError.HttpError -> "Instagram HTTP $code hatası döndürdü."
    InstagramError.SessionExpired -> "Instagram oturumu sona ermiş. Oturumu yenileyip tekrar deneyin."
    InstagramError.ParserChanged -> "Instagram yanıt biçimi değişmiş olabilir."
    is InstagramError.Unknown -> safeMessage
}
