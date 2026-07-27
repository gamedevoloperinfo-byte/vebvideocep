# VideoCep — 26.md Son Yerel Doğrulama Raporu

## Başarılı kontroller

- `MEDIA_CAPTURE_CONTRACT_PASS`
- `BROWSER_28_CONTRACT_PASS`
- `INSTAGRAM_26_CONTRACT_PASS`
- `INSTAGRAM_26_CORE_TESTS_PASS count=17`
- `BROWSER_28_CORE_TESTS_PASS count=16`
- Instagram çekirdek kaynakları Kotlin derleyicisiyle birlikte derlendi.
- Değişen Android/Compose dosyalarında hedefli syntax marker sayısı: `0`
- XML parse: başarılı
- JSON parse: başarılı
- GitHub Actions YAML parse: başarılı
- Eski `InstagramLinkResolver`: bulunmadı
- Özel sticky foreground service: bulunmadı
- Paylaşılan `meta` context ailesi: bulunmadı
- `MANAGE_EXTERNAL_STORAGE`: bulunmadı
- Parametresiz SSL `handler.proceed()`: bulunmadı

## Test edilen özel regresyonlar

- Instagram/Facebook header context ayrımı
- Target-host cookie sınırı
- CSRF/App-ID/Authorization headerlarının medya CDN’lerine sonradan enjekte edilmemesi
- Birinci taraf Instagram API isteklerinde dinamik headerların korunması
- Instagram page cookie’sinin inline DASH CDN headerına sızmaması
- URL canonicalization, lookalike domain ve özel port reddi
- Recipe identity ve güvenli JSON restore
- Inline DASH dış host reddi
- Direct video/audio pairing
- CDN görselinin video sayılmaması
- Request operation generation ile stale UI cevabı engeli
- Eski tarayıcı ve Facebook contract testlerinin korunması

## Tam Android Gradle kapısı

Çalıştırılan komut:

```bash
./gradlew --no-daemon \
  testDebugUnitTest \
  lintDebug \
  assembleDebug \
  assembleRelease \
  bundleRelease \
  :macrobenchmark:assembleBenchmark
```

Ortam Gradle 8.13 dağıtımını indirmeden önce DNS aşamasında durdu:

```text
java.net.UnknownHostException: services.gradle.org
```

Çıkış kodu: `1`

Bu hata Android kaynakları değerlendirilmeden önce oluştu. Bu nedenle APK/AAB, Android lint ve gerçek cihaz testleri geçmiş gibi gösterilmemiştir. Ayrıntılı kayıt:

```text
verification/gradle_26_final_attempt.log
```

## Son gerçek cihaz kapısı

- Public Reel/Post
- Login gerektiren oturum fallback’i
- Challenge ekranı
- Carousel seçimleri
- Direct MP4
- DASH ve ayrı audio/video
- 401/403/410 tek recipe refresh
- Bildirim deep link
- Uygulama yeniden başlatma ve retry
- Facebook/tarayıcı regresyon matrisi

## Son kaynak kapısı çıktısı

```text
UTC 2026-07-27T04:36:22.022022+00:00
XML_PARSE_PASS count=16
JSON_PARSE_PASS count=2
YAML_PARSE_PASS
INTERNAL_IMPORT_SCAN_PASS files=144 declarations=273
FORBIDDEN_LEGACY_RESOLVER_COUNT=0
FORBIDDEN_STICKY_FGS_COUNT=0
FORBIDDEN_META_FAMILY_COUNT=0
FORBIDDEN_MANAGE_EXTERNAL_COUNT=0
FORBIDDEN_SSL_PROCEED_COUNT=0
FORBIDDEN_TRUST_ALL_HOSTNAME_COUNT=0
FINAL_CONTEXT_CONNECTIONS_PASS
MEDIA_CAPTURE_CONTRACT_PASS
BROWSER_28_CONTRACT_PASS
INSTAGRAM_26_CONTRACT_PASS
INSTAGRAM_26_CONTRACT_PASS
verification/compile_stubs/android/webkit/CookieManager.kt:3:19: warning: parameter 'url' is never used
    fun getCookie(url: String): String? = null
                  ^
verification/compile_stubs/android/webkit/CookieManager.kt:4:19: warning: parameter 'url' is never used
    fun setCookie(url: String, value: String) {}
                  ^
verification/compile_stubs/android/webkit/CookieManager.kt:4:32: warning: parameter 'value' is never used
    fun setCookie(url: String, value: String) {}
                               ^
verification/compile_stubs/android/webkit/WebSettings.kt:3:46: warning: parameter 'context' is never used
object WebSettings { fun getDefaultUserAgent(context: Context): String = "ua" }
                                             ^
verification/compile_stubs/okhttp3/OkHttp.kt:7:29: warning: parameter 'value' is never used
        fun followRedirects(value: Boolean): Builder = this
                            ^
verification/compile_stubs/okhttp3/OkHttp.kt:8:32: warning: parameter 'value' is never used
        fun followSslRedirects(value: Boolean): Builder = this
                               ^
verification/compile_stubs/okhttp3/OkHttp.kt:16:20: warning: parameter 'name' is never used
        fun header(name: String, value: String): Builder = this
                   ^
verification/compile_stubs/okhttp3/OkHttp.kt:16:34: warning: parameter 'value' is never used
        fun header(name: String, value: String): Builder = this
                                 ^
verification/compile_stubs/okhttp3/OkHttp.kt:28:16: warning: parameter 'name' is never used
    fun header(name: String): String? = null
               ^
verification/compile_stubs/okhttp3/OkHttp.kt:29:18: warning: parameter 'maxBytes' is never used
    fun peekBody(maxBytes: Long): ResponseBody = ResponseBody()
                 ^
verification/compile_stubs/org/json/Json.kt:4:17: warning: parameter 'value' is never used
    constructor(value: String)
                ^
verification/compile_stubs/org/json/Json.kt:5:13: warning: parameter 'name' is never used
    fun put(name: String, value: Any?): JSONObject = this
            ^
verification/compile_stubs/org/json/Json.kt:5:27: warning: parameter 'value' is never used
    fun put(name: String, value: Any?): JSONObject = this
                          ^
verification/compile_stubs/org/json/Json.kt:6:19: warning: parameter 'name' is never used
    fun optString(name: String): String = ""
                  ^
verification/compile_stubs/org/json/Json.kt:7:19: warning: parameter 'name' is never used
    fun optString(name: String, fallback: String): String = fallback
                  ^
verification/compile_stubs/org/json/Json.kt:8:16: warning: parameter 'name' is never used
    fun optInt(name: String): Int = 0
               ^
verification/compile_stubs/org/json/Json.kt:9:16: warning: parameter 'name' is never used
    fun optInt(name: String, fallback: Int): Int = fallback
               ^
verification/compile_stubs/org/json/Json.kt:10:17: warning: parameter 'name' is never used
    fun optLong(name: String): Long = 0L
                ^
verification/compile_stubs/org/json/Json.kt:11:17: warning: parameter 'name' is never used
    fun optLong(name: String, fallback: Long): Long = fallback
                ^
verification/compile_stubs/org/json/Json.kt:12:20: warning: parameter 'name' is never used
    fun optBoolean(name: String): Boolean = false
                   ^
verification/compile_stubs/org/json/Json.kt:13:13: warning: parameter 'name' is never used
    fun opt(name: String): Any? = null
            ^
verification/compile_stubs/org/json/Json.kt:14:23: warning: parameter 'name' is never used
    fun optJSONObject(name: String): JSONObject? = null
                      ^
verification/compile_stubs/org/json/Json.kt:15:22: warning: parameter 'name' is never used
    fun optJSONArray(name: String): JSONArray? = null
                     ^
verification/compile_stubs/org/json/Json.kt:16:23: warning: parameter 'name' is never used
    fun getJSONObject(name: String): JSONObject = JSONObject()
                      ^
verification/compile_stubs/org/json/Json.kt:17:19: warning: parameter 'name' is never used
    fun getString(name: String): String = ""
                  ^
verification/compile_stubs/org/json/Json.kt:23:13: warning: parameter 'index' is never used
    fun opt(index: Int): Any? = null
            ^
verification/compile_stubs/org/json/Json.kt:24:23: warning: parameter 'index' is never used
    fun optJSONObject(index: Int): JSONObject? = null
                      ^
INSTAGRAM_26_CORE_TESTS_PASS count=17
MEDIA_CAPTURE_CONTRACT_PASS
BROWSER_28_CONTRACT_PASS
INSTAGRAM_26_CONTRACT_PASS
BROWSER_28_CORE_TESTS_PASS count=16
```

## Instagram çekirdek Kotlin derleme sonucu

Derleme başarılıdır. Yalnız test stublarındaki kullanılmayan parametre uyarıları oluşmuştur.

## Tam Android Gradle denemesi

Gradle wrapper, proje değerlendirilmeden önce dağıtım indirme aşamasında DNS hatasıyla durmuştur:

```text
Downloading https://services.gradle.org/distributions/gradle-8.13-bin.zip

Exception in thread "main" java.net.UnknownHostException: services.gradle.org
	at java.base/sun.nio.ch.NioSocketImpl.connect(NioSocketImpl.java:567)
	at java.base/java.net.SocksSocketImpl.connect(SocksSocketImpl.java:327)
	at java.base/java.net.Socket.connect(Socket.java:751)
	at java.base/sun.security.ssl.SSLSocketImpl.connect(SSLSocketImpl.java:304)
	at java.base/sun.net.NetworkClient.doConnect(NetworkClient.java:178)
```

APK/AAB, Android lint ve instrumentation sonuçları geçmiş kabul edilmemiştir.
