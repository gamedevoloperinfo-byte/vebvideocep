package android.webkit

class CookieManager {
    fun getCookie(url: String): String? = null
    fun setCookie(url: String, value: String) = Unit
    fun flush() = Unit
    companion object {
        private val instance = CookieManager()
        fun getInstance(): CookieManager = instance
    }
}
