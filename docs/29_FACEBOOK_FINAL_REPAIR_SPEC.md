# 29 — VideoCep Facebook Per‑Video FAB Uçtan Uca Kesin Onarım ve 27.md Tamamlama Promptu

## 0. BU GÖREVİN KESİN AMACI

Güncel `son2` / VideoCep Android-Kotlin projesinde `27.md` doğrultusunda yarım veya yanlış bağlanmış Facebook per-video FAB sistemini **uçtan uca tamamla**.

Bu görev yalnızca yeni alan, sınıf veya callback eklemek değildir. Aşağıdaki gerçek üretim zinciri kesintisiz çalışmalıdır:

```text
Facebook video kartı
→ o karta özel JavaScript context
→ requestGroup/context kaydı
→ MediaJavascriptBridge
→ gerçek native callback
→ context’e özel CandidateStore snapshot
→ context’e özel UniversalMediaResolver çağrısı
→ yalnızca aynı videonun kalite listesi
→ mevcut DownloadEnqueuer
```

Ayrıca şu kaynak yollarından gelen gerçek medya adayları doğru sekme ve video context’ine bağlanmalıdır:

```text
JavaScript GraphQL/fetch/XHR
MediaWebViewClient.shouldInterceptRequest
ServiceWorkerMediaCapture
PassiveMediaResponseProbe
inline Facebook DASH manifest
```

**“%100 tamamlandı” yalnızca bu belgede tanımlanan kabul kriterlerinin, testlerin ve build kapılarının tamamı geçerse söylenebilir.** Canlı Facebook’un gelecekte değiştireceği özel servis davranışları için mutlak garanti verilmez; ancak mevcut tanımlı uygulama sözleşmesi yüzde yüz tamamlanacaktır.

`28.md` tarayıcı stabilizasyonuna başlamadan önce bu belge tamamlanmalıdır.

---

# 1. ÇALIŞACAK AJAN SAYISI

Bu görev için kesin yapı:

```text
1 ana orkestratör + 6 uzman alt ajan
```

Toplam 7 ajan rolü vardır.

Daha fazla ajan üretim dosyalarına sokulmayacaktır. Aynı dosyayı iki ajan eşzamanlı değiştirmeyecektir.

## Ana Orkestratör

Ana orkestratör:

- `27.md`, `28.md`, `29.md` ve güncel kaynak kodunu okur.
- Ajan dosya sahipliklerini kilitler.
- Ortak veri sözleşmelerini ilk aşamada tanımlar.
- Alt ajan commitlerini tek tek inceler.
- “Metot eklendi” raporunu başarı kabul etmez.
- Gerçek çağrı zincirini test eder.
- Son birleştirme, build, push ve GitHub Actions takibini yapar.
- Tüm test kapıları geçmeden görevi bitirmez.

Ana ajan büyük üretim dosyalarını rastgele yeniden yazmayacak; koordinasyon ve entegrasyondan sorumludur.

---

## Alt Ajan 1 — Kaynak Denetimi ve Çağrı Zinciri

**Salt okunur analiz ajanıdır. Üretim kodu değiştirmez.**

Sorumlu olduğu denetim:

```text
app/src/main/java/com/sirketadi/videocep/browser/BrowserScreen.kt
app/src/main/java/com/sirketadi/videocep/browser/MediaJavascriptBridge.kt
app/src/main/java/com/sirketadi/videocep/browser/CandidateStore.kt
app/src/main/java/com/sirketadi/videocep/browser/MediaModels.kt
app/src/main/java/com/sirketadi/videocep/browser/FacebookVideoContext.kt
app/src/main/assets/media_capture.js
app/src/main/java/com/sirketadi/videocep/browser/MediaWebViewClient.kt
app/src/main/java/com/sirketadi/videocep/browser/ServiceWorkerMediaCapture.kt
app/src/main/java/com/sirketadi/videocep/browser/PassiveMediaResponseProbe.kt
app/src/main/java/com/sirketadi/videocep/browser/SiteRequestContextStore.kt
app/src/main/java/com/sirketadi/videocep/browser/UniversalMediaResolver.kt
app/src/main/java/com/sirketadi/videocep/browser/DashManifestParser.kt
```

Çıktısı:

```text
SEMBOL:
TANIM:
ÜRETİM ÇAĞRILARI:
TEST ÇAĞRILARI:
GİRDİ:
ÇIKTI:
KOPUK HALKA:
ÖLÜ KOD:
DÜZELTME SAHİBİ:
```

Özellikle şunları kanıtlar:

```bash
rg -n "snapshotForContext" app/src
rg -n "onFacebookVideoDownloadRequested" app/src
rg -n "onDownloadSessionRequestedCb" app/src
rg -n "requestGroupId" app/src
rg -n "dash_manifest|DASH_INLINE" app/src
rg -n "FacebookRequestContextRegistry|TargetedCapture" app/src
rg -n "clone\\(\\)\\.text|XMLHttpRequest" app/src/main/assets/media_capture.js
```

---

## Alt Ajan 2 — Facebook JavaScript, Context, GraphQL, DASH ve Cleanup

Tek değiştirebileceği ana üretim dosyası:

```text
app/src/main/assets/media_capture.js
```

Gerekirse yalnızca kendi JS test fixture dosyalarını ekleyebilir.

Sorumlulukları:

- Kesin `FacebookFabRequest` payload üretmek
- `platformMediaId`, `postId`, `mediaContextId`, `requestGroupId` taşımak
- GraphQL/fetch/XHR filtreleri
- Inline DASH manifesti ayrı bridge metoduyla iletmek
- Root MutationObserver’ı hafif hâle getirmek
- FAB/observer/context cleanup
- Targeted capture JavaScript API’si
- Aynı DOM video elementinin yeniden kullanımını algılamak

Bu ajan Kotlin dosyalarını değiştirmez.

---

## Alt Ajan 3 — Native Bridge, Coordinator, CandidateStore ve Resolver

Tek değiştirebileceği üretim dosyaları:

```text
app/src/main/java/com/sirketadi/videocep/browser/MediaJavascriptBridge.kt
app/src/main/java/com/sirketadi/videocep/browser/FacebookVideoContext.kt
app/src/main/java/com/sirketadi/videocep/browser/MediaModels.kt
app/src/main/java/com/sirketadi/videocep/browser/CandidateStore.kt
app/src/main/java/com/sirketadi/videocep/browser/UniversalMediaResolver.kt
app/src/main/java/com/sirketadi/videocep/browser/BrowserScreen.kt
```

Ekleyebileceği sınıflar:

```text
FacebookFabRequest.kt
FacebookInlineDashPayload.kt
FacebookVideoDownloadCoordinator.kt
FacebookInlineDashStore.kt
FacebookResolutionState.kt
```

Sorumlulukları:

- Context snapshot’ı doğrudan resolver’a vermek
- Generic playback-session callback’ine geri dönmemek
- Inline DASH’i native parser’a vermek
- Sıkı context dedupe
- Targeted capture fallback akışı
- Context’e özel progress/error/quality UI state

---

## Alt Ajan 4 — Network Context Registry, Service Worker ve Probe

Tek değiştirebileceği üretim dosyaları:

```text
app/src/main/java/com/sirketadi/videocep/browser/MediaWebViewClient.kt
app/src/main/java/com/sirketadi/videocep/browser/ServiceWorkerMediaCapture.kt
app/src/main/java/com/sirketadi/videocep/browser/PassiveMediaResponseProbe.kt
app/src/main/java/com/sirketadi/videocep/browser/SiteRequestContextStore.kt
```

Ekleyebileceği sınıflar:

```text
FacebookRequestContextRegistry.kt
FacebookNetworkContext.kt
FacebookTargetedCapture.kt
MediaRequestFingerprint.kt
```

Sorumlulukları:

- Meta ailesi için tek global `platformMediaId` kullanımını kaldırmak
- Sekme bazlı ve TTL’li context registry
- JS’den gelen medya URL/context eşlemesini kaydetmek
- Network/Service Worker/probe adaylarını zenginleştirmek
- İki Facebook sekmesini kesin ayırmak
- Belirsiz isteği yanlış context’e bağlamamak

---

## Alt Ajan 5 — Tarayıcı Profil, Recovery ve External Scheme Eksikleri

Tek değiştirebileceği üretim dosyaları:

```text
app/src/main/java/com/sirketadi/videocep/browser/BrowserCompatibilityProfile.kt
app/src/main/java/com/sirketadi/videocep/browser/BlankScreenRecoveryStateMachine.kt
app/src/main/java/com/sirketadi/videocep/browser/BrowserViewModel.kt
app/src/main/java/com/sirketadi/videocep/browser/MediaWebViewClient.kt
app/src/main/java/com/sirketadi/videocep/browser/engine/BrowserWebViewHost.kt
```

`MediaWebViewClient.kt` Alt Ajan 4 ile ortaktır. Aynı anda değiştirmeyeceklerdir:

1. Önce Alt Ajan 4 network bölümünü bitirir ve commit eder.
2. Ana ajan commit’i review eder.
3. Sonra Alt Ajan 5 navigasyon/recovery bölümünü değiştirir.

Sorumlulukları:

- Yalnız `DESKTOP_COMPATIBILITY` desktop UA
- `LEGACY_MEDIA` mobil UA
- Navigation-scoped recovery
- Profil değişince gerçek reload
- Hard recovery state/history/scroll restore
- External schemes
- Service Worker dışındaki tarayıcı regresyonları

---

## Alt Ajan 6 — Test, Build, CI ve Kabul Kapıları

Değiştirebileceği alanlar:

```text
app/src/test/
app/src/androidTest/
.github/workflows/android.yml
test fixture ve yardımcı sınıflar
```

Üretim kodunda yalnızca test edilebilirlik için minimal constructor/interface değişikliği önerebilir; dosya sahibi uygular.

Sorumlulukları:

- Unit testler
- Bridge/coordinator entegrasyon testi
- JavaScript fixture testi
- İki sekme Service Worker testi
- DASH testi
- Cleanup testi
- Gradle test/lint/debug/release
- GitHub Actions branch filtresi
- Son kabul tablosu

---

# 2. AJAN ÇALIŞMA SIRASI

Kesin sıra:

```text
1. Alt Ajan 1 — salt okunur denetim
2. Ana ajan — veri sözleşmelerini ve dosya sahipliğini kilitler
3. Alt Ajan 2 + Alt Ajan 4 — birbirinden bağımsız dosyalarda paralel
4. Alt Ajan 3 — JS ve registry sözleşmeleri tamamlanınca native entegrasyon
5. Alt Ajan 5 — network commit’i tamamlandıktan sonra recovery/profile
6. Alt Ajan 6 — her aşamada test, finalde tam test
7. Ana ajan — son review, build, push, Actions
```

Ajanlar aynı production dosyasına paralel commit yapamaz.

---

# 3. REPO VE DAL

Eski repo kullanılmayacaktır:

```text
https://github.com/lsdmediainfo-a11y/gelvideocep
```

Yeni ve tek repo:

```text
https://github.com/gamedevoloperinfo-byte/gelvideocep
```

Doğrula:

```bash
git remote -v
```

Gerekirse:

```bash
git remote set-url origin https://github.com/gamedevoloperinfo-byte/gelvideocep.git
```

Çalışma dalı:

```bash
git checkout -b fix/facebook-context-final
```

Dal varsa:

```bash
git checkout fix/facebook-context-final
```

Yasak:

```text
reset --hard
force push
kullanıcı değişikliklerini silme
eski repoya push
başarısız testle tamamlandı deme
```

---

# 4. SON2’DEKİ ANA HATANIN KESİN DÜZELTİLMESİ

## 4.1 Şu anki hatalı akış

`BrowserScreen.kt` içinde Facebook callback’i:

```kotlin
val candidates = session.candidateStore.snapshotForContext(...)
candidates.forEach { candidate ->
    session.variants.add(candidateToVariant(candidate))
}
onDownloadSessionRequestedCb(request.playbackSessionId)
```

çağrısı yapıyor.

Daha sonra generic `openDownloadSheet()`:

```kotlin
val snapshot = session.candidateStore.snapshot(requestedSessionId)
variants.clear()
val resolved = resolver.resolve(snapshot, ...)
```

çalıştırıyor.

Bunun sonucu:

```text
Doğru context snapshot bulundu
→ geçici variant listesine eklendi
→ generic callback çağrıldı
→ listeler temizlendi
→ playbackSessionId snapshot’ına dönüldü
→ context izolasyonu kayboldu
```

## 4.2 Hatalı bloğu kaldır

Facebook callback’inde şu yaklaşım tamamen kaldırılmalıdır:

```kotlin
candidates.forEach { candidate ->
    val variant = MediaVariant(...)
    session.variants.add(variant)
}
onDownloadSessionRequestedCb(request.playbackSessionId)
```

Facebook context callback’i generic `onDownloadSessionRequestedCb` çağırmayacaktır.

## 4.3 Yeni coordinator

Yeni dosya:

```text
app/src/main/java/com/sirketadi/videocep/browser/FacebookVideoDownloadCoordinator.kt
```

Örnek sözleşme:

```kotlin
package com.sirketadi.videocep.browser

class FacebookVideoDownloadCoordinator(
    private val candidateStore: CandidateStore,
    private val inlineDashStore: FacebookInlineDashStore,
    private val resolver: UniversalMediaResolver,
) {
    sealed interface Result {
        data class Resolved(
            val variants: List<MediaVariant>,
            val message: String?,
        ) : Result

        data object ContextExpired : Result
        data object NoCandidateYet : Result
        data class Failed(val safeMessage: String) : Result
    }

    suspend fun resolve(
        request: FacebookFabRequest,
        capturedSubtitles: List<MediaSubtitle>,
        userAgent: String,
        currentMediaTitle: String?,
        cookieProvider: (String) -> String?,
    ): Result {
        val candidates = candidateStore.snapshotForFacebookRequest(request)
        val inlineDash = inlineDashStore.snapshotForContext(
            mediaContextId = request.contextId,
            platformMediaId = request.platformMediaId,
            postId = request.postId,
        )

        if (candidates.isEmpty() && inlineDash.isEmpty()) {
            return Result.NoCandidateYet
        }

        val resolved = resolver.resolve(
            candidates = candidates,
            inlineDashManifests = inlineDash,
            capturedSubtitles = capturedSubtitles,
            userAgent = userAgent,
            currentMediaTitle = currentMediaTitle,
            cookieProvider = cookieProvider,
        )

        return Result.Resolved(
            variants = resolved.variants,
            message = resolved.message,
        )
    }
}
```

İsimler gerçek projeye göre uyarlanabilir; ancak bu sorumluluk BrowserScreen içinde dağınık bırakılmamalıdır.

---

# 5. FACEBOOK FAB REQUEST MODELİ

Mevcut `FacebookVideoContext` hem DOM context hem tıklama isteği olarak kullanılıyor. Bunları ayır.

## 5.1 Yeni `FacebookFabRequest`

Yeni dosya:

```text
FacebookFabRequest.kt
```

```kotlin
package com.sirketadi.videocep.browser

data class FacebookFabRequest(
    val contextId: String,
    val playbackSessionId: String?,
    val domVideoId: String?,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val sourceFingerprint: String?,
    val containerFingerprint: String?,
    val requestGroupId: String?,
    val elementGeneration: Long?,
    val pageUrl: String?,
    val clickedAt: Long,
)
```

Kurallar:

- `contextId` zorunlu
- `clickedAt` zorunlu
- Diğer alanlar opsiyonel
- `getString()` ile boş alanlarda exception üretme
- `optString(...).takeIf(String::isNotBlank)` kullan
- `elementGeneration` `Long?`
- Payload maksimum boyutu sınırlandır

## 5.2 Bridge parse

`MediaJavascriptBridge.kt`:

```kotlin
private val onFacebookVideoDownloadRequested:
    (FacebookFabRequest) -> Unit
```

olmalıdır.

No-op default kaldırılmalıdır.

Hatalı:

```kotlin
private val onFacebookVideoDownloadRequested:
    (FacebookVideoContext) -> Unit = {}
```

Doğru yaklaşım:

```kotlin
private val onFacebookVideoDownloadRequested:
    (FacebookFabRequest) -> Unit
```

Bu callback verilmeden bridge oluşturulamamalıdır.

Parse örneği:

```kotlin
@JavascriptInterface
fun requestDownloadForFacebookVideo(payloadJson: String) {
    if (payloadJson.length > MAX_FACEBOOK_PAYLOAD_LENGTH) return

    runCatching {
        val json = JSONObject(payloadJson)
        val contextId = json.optString("contextId").trim()
        if (contextId.isEmpty()) return

        FacebookFabRequest(
            contextId = contextId,
            playbackSessionId = json.optString("playbackSessionId")
                .takeIf(String::isNotBlank),
            domVideoId = json.optString("domVideoId")
                .takeIf(String::isNotBlank),
            platformMediaId = json.optString("platformMediaId")
                .takeIf(String::isNotBlank),
            postId = json.optString("postId")
                .takeIf(String::isNotBlank),
            permalink = json.optString("permalink")
                .takeIf(String::isNotBlank),
            sourceFingerprint = json.optString("sourceFingerprint")
                .takeIf(String::isNotBlank),
            containerFingerprint = json.optString("containerFingerprint")
                .takeIf(String::isNotBlank),
            requestGroupId = json.optString("requestGroupId")
                .takeIf(String::isNotBlank),
            elementGeneration = json.optLong("elementGeneration")
                .takeIf { json.has("elementGeneration") },
            pageUrl = json.optString("pageUrl").takeIf(::isHttpUrl),
            clickedAt = json.optLong("clickedAt", System.currentTimeMillis()),
        )
    }.onSuccess(onFacebookVideoDownloadRequested)
     .onFailure {
         DebugLogger.log(
             "FACEBOOK_FAB_PAYLOAD_REJECTED",
             "type=${it.javaClass.simpleName}",
         )
     }
}
```

Loglarda URL query, cookie veya token olmayacaktır.

---

# 6. BROWSERSCREEN’DE DOĞRU FACEBOOK AKIŞI

`BrowserScreen.kt` içindeki Facebook callback doğrudan coordinator’ı çağırmalıdır.

Örnek:

```kotlin
onFacebookVideoDownloadRequested = { request ->
    if (session.webViewGeneration != factoryGeneration) {
        DebugLogger.log(
            "FACEBOOK_STALE_FAB_REQUEST",
            "sessionId=${session.sessionId}",
        )
        return@MediaJavascriptBridge
    }

    session.webViewInstance?.post {
        facebookResolveState = FacebookResolutionState.Resolving(
            contextId = request.contextId,
        )
        showSheet = true
        targetPlaybackSessionId = request.playbackSessionId
    }

    viewModel.viewModelScope.launch {
        val result = session.facebookDownloadCoordinator.resolve(
            request = request,
            capturedSubtitles = capturedSubtitles,
            userAgent = session.webViewInstance
                ?.settings
                ?.userAgentString
                .orEmpty(),
            currentMediaTitle = session.webViewInstance
                ?.title
                ?.trim()
                ?.takeIf(String::isNotBlank),
            cookieProvider = { url ->
                CookieManager.getInstance().getCookie(url)
            },
        )

        session.webViewInstance?.post {
            when (result) {
                is FacebookVideoDownloadCoordinator.Result.Resolved -> {
                    variants.clear()
                    result.variants
                        .distinctBy(MediaVariant::stableId)
                        .forEach(variants::add)
                    resolverMessage = result.message
                    resolving = false
                    facebookResolveState =
                        FacebookResolutionState.Resolved(request.contextId)
                }

                FacebookVideoDownloadCoordinator.Result.NoCandidateYet -> {
                    startFacebookTargetedCapture(session, request)
                }

                FacebookVideoDownloadCoordinator.Result.ContextExpired -> {
                    resolving = false
                    resolverMessage =
                        "Bu video Facebook akışı tarafından yenilendi. Videoyu tekrar oynatıp indirme düğmesine basın."
                }

                is FacebookVideoDownloadCoordinator.Result.Failed -> {
                    resolving = false
                    resolverMessage = result.safeMessage
                }
            }
        }
    }
}
```

Kesin kural:

```text
Facebook callback içinde onDownloadSessionRequestedCb çağrılmayacak.
```

Generic global FAB akışı korunabilir; Facebook per-video FAB ayrı akıştır.

---

# 7. CANDIDATESTORE CONTEXT SORGUSU

Mevcut:

```kotlin
snapshotForContext(
    mediaContextId,
    platformMediaId,
    permalink
)
```

fonksiyonu gevşek `OR` eşleşmesi yapıyor. Bu, bir aday yalnız `platformMediaId` eşleştiği için yanlış context’e girebilir.

## 7.1 Yeni metot

```kotlin
suspend fun snapshotForFacebookRequest(
    request: FacebookFabRequest,
): List<MediaCandidate> = mutex.withLock {
    val now = System.currentTimeMillis()

    _candidates
        .asSequence()
        .filter { candidate ->
            matchesFacebookRequest(
                candidate = candidate,
                request = request,
                now = now,
            )
        }
        .sortedWith(
            compareByDescending<MediaCandidate> {
                facebookMatchScore(it, request)
            }.thenByDescending(MediaCandidate::timestamp),
        )
        .toList()
}
```

## 7.2 Exact eşleşme kuralları

```kotlin
private fun matchesFacebookRequest(
    candidate: MediaCandidate,
    request: FacebookFabRequest,
    now: Long,
): Boolean {
    if (candidate.mediaContextId != null) {
        return candidate.mediaContextId == request.contextId
    }

    if (
        request.platformMediaId != null &&
        candidate.platformMediaId != null
    ) {
        return candidate.platformMediaId == request.platformMediaId
    }

    if (
        request.postId != null &&
        candidate.postId != null
    ) {
        return candidate.postId == request.postId
    }

    if (
        request.requestGroupId != null &&
        candidate.requestGroupId != null
    ) {
        return candidate.requestGroupId == request.requestGroupId
    }

    if (
        request.permalink != null &&
        candidate.permalink != null
    ) {
        return normalizePermalink(candidate.permalink) ==
            normalizePermalink(request.permalink)
    }

    return false
}
```

Belirsiz aday otomatik olarak context’e eklenmeyecektir.

## 7.3 Skor

```kotlin
private fun facebookMatchScore(
    candidate: MediaCandidate,
    request: FacebookFabRequest,
): Int = when {
    candidate.mediaContextId == request.contextId -> 1000
    request.platformMediaId != null &&
        candidate.platformMediaId == request.platformMediaId -> 800
    request.postId != null &&
        candidate.postId == request.postId -> 700
    request.requestGroupId != null &&
        candidate.requestGroupId == request.requestGroupId -> 600
    request.permalink != null &&
        normalizePermalink(candidate.permalink) ==
            normalizePermalink(request.permalink) -> 500
    else -> 0
}
```

## 7.4 Kaldırılacak ölü sabit

`FACEBOOK_ACTIVE_CONTEXT_WINDOW_MS` ya gerçek targeted capture içinde kullanılmalı ya da kaldırılmalıdır. Tanımlı ama kullanılmayan sabit kalmayacaktır.

---

# 8. DEDUPE KURALLARI

`MediaCandidateFilter.isSameVariant()` içinde session null jokeri Facebook için kullanılmamalıdır.

CandidateStore, dedupe öncesi:

```kotlin
private fun contextsCompatible(
    first: MediaCandidate,
    second: MediaCandidate,
): Boolean {
    if (
        first.mediaContextId != null ||
        second.mediaContextId != null
    ) {
        return first.mediaContextId != null &&
            second.mediaContextId != null &&
            first.mediaContextId == second.mediaContextId
    }

    if (
        first.platformMediaId != null ||
        second.platformMediaId != null
    ) {
        return first.platformMediaId != null &&
            second.platformMediaId != null &&
            first.platformMediaId == second.platformMediaId
    }

    if (
        first.requestGroupId != null ||
        second.requestGroupId != null
    ) {
        return first.requestGroupId != null &&
            second.requestGroupId != null &&
            first.requestGroupId == second.requestGroupId
    }

    return first.playbackSessionId == second.playbackSessionId
}
```

Index araması:

```kotlin
val index = _candidates.indexOfFirst {
    contextsCompatible(it, effectiveCandidate) &&
        MediaCandidateFilter.isSameVariant(it, effectiveCandidate)
}
```

Context’li aday ile context’siz aday otomatik birleşmeyecektir.

---

# 9. MEDIAVARIANT CONTEXT KAYBI

Mevcut `MediaVariant` yalnız `playbackSessionId` taşıyor. Resolver sonrası context bilgisi kaybolabilir.

`MediaVariant` içine opsiyonel alanlar ekle:

```kotlin
val mediaContextId: String? = null,
val platformMediaId: String? = null,
val postId: String? = null,
val requestGroupId: String? = null,
```

`stableId`:

```kotlin
val stableId: String = listOf(
    mediaContextId,
    platformMediaId,
    url,
    height,
    bandwidth,
    playbackSessionId,
).joinToString("|")
```

`UniversalMediaResolver` candidate context’ini resolved variant’a taşır:

```kotlin
variant.copy(
    source = variant.source ?: candidate.source,
    mediaTitle = variant.mediaTitle ?: currentMediaTitle,
    mediaContextId = candidate.mediaContextId,
    platformMediaId = candidate.platformMediaId,
    postId = candidate.postId,
    requestGroupId = candidate.requestGroupId,
    playbackSessionId =
        variant.playbackSessionId ?: candidate.playbackSessionId,
    subtitles = ...
)
```

Böylece farklı video context’lerinde aynı CDN yolu yanlışlıkla tek variant olmaz.

---

# 10. JAVASCRIPT FAB PAYLOAD

`media_capture.js` içinde FAB payload şu alanların tamamını göndermelidir:

```javascript
bridge.requestDownloadForFacebookVideo(JSON.stringify({
  contextId: String(video.__videoCepFbContextId || ""),
  playbackSessionId: String(playbackSessionId || ""),
  domVideoId: String(ensureElementId(video) || ""),
  platformMediaId: String(video.__videoCepFbPlatformMediaId || ""),
  postId: String(video.__videoCepFbPostId || ""),
  permalink: String(video.__videoCepFbPermalink || ""),
  sourceFingerprint: String(video.__videoCepFbSourceFingerprint || ""),
  containerFingerprint: String(
    video.__videoCepFbContainerFingerprint || ""
  ),
  requestGroupId: String(video.__videoCepFbLastRequestGroupId || ""),
  elementGeneration: Number(video.__videoCepFbGeneration || 0),
  pageUrl: String(location.href || ""),
  clickedAt: Date.now()
}));
```

`platformMediaId` payload’da kesin bulunmalıdır.

---

# 11. REQUEST GROUP VE CONTEXT KAYDI

## 11.1 Request group modeli

Her ilgili Facebook fetch/XHR için:

```javascript
const requestGroupId =
  "fb_req_" +
  Date.now().toString(36) +
  "_" +
  (++requestSequence).toString(36);
```

Rastgele ID tek başına yeterli değildir. Şunlarla eşleşmelidir:

```text
request URL
request body’den çıkarılan video/post ID
response’tan çıkarılan video/post ID
raporlanan CDN URL’ler
mediaContextId
```

## 11.2 Yeni bridge bildirimi

JS, response’tan medya bulduğunda aday raporunun içinde zaten context alanlarını taşır.

Ayrıca native registry için opsiyonel metot:

```javascript
bridge.reportFacebookRequestContext(JSON.stringify({
  requestGroupId,
  platformMediaId,
  postId,
  mediaContextId,
  requestUrl: safeRequestUrlWithoutSensitiveQuery,
  createdAt: Date.now()
}));
```

Tam GraphQL body veya token gönderilmez.

## 11.3 Native model

```kotlin
data class FacebookNetworkContext(
    val browserSessionId: String,
    val mediaContextId: String?,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val requestGroupId: String?,
    val mediaUrlIdentity: String?,
    val createdAt: Long,
    val expiresAt: Long,
)
```

---

# 12. FACEBOOK REQUEST CONTEXT REGISTRY

Yeni dosya:

```text
FacebookRequestContextRegistry.kt
```

Örnek:

```kotlin
class FacebookRequestContextRegistry(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val byMediaUrl =
        ConcurrentHashMap<String, FacebookNetworkContext>()
    private val byRequestGroup =
        ConcurrentHashMap<String, FacebookNetworkContext>()
    private val targetedCapture =
        AtomicReference<FacebookTargetedCapture?>(null)

    fun registerCandidate(candidate: MediaCandidate) {
        val context = candidate.toNetworkContext() ?: return

        candidate.requestGroupId?.let {
            byRequestGroup[it] = context
        }

        if (candidate.url.startsWith("http")) {
            byMediaUrl[MediaRequestFingerprint.of(candidate.url)] =
                context
        }

        prune()
    }

    fun resolve(
        requestUrl: String,
        requestGroupId: String? = null,
        referer: String? = null,
    ): FacebookNetworkContext? {
        prune()

        requestGroupId
            ?.let(byRequestGroup::get)
            ?.takeIf(::isValid)
            ?.let { return it }

        byMediaUrl[MediaRequestFingerprint.of(requestUrl)]
            ?.takeIf(::isValid)
            ?.let { return it }

        targetedCapture.get()
            ?.takeIf { it.expiresAt >= clock() }
            ?.let { capture ->
                return FacebookNetworkContext(
                    browserSessionId = capture.browserSessionId,
                    mediaContextId = capture.mediaContextId,
                    platformMediaId = capture.platformMediaId,
                    postId = capture.postId,
                    permalink = capture.permalink,
                    requestGroupId = capture.requestGroupId,
                    mediaUrlIdentity = null,
                    createdAt = capture.startedAt,
                    expiresAt = capture.expiresAt,
                )
            }

        return null
    }

    fun startTargetedCapture(capture: FacebookTargetedCapture) {
        targetedCapture.set(capture)
    }

    fun clearTargetedCapture(contextId: String) {
        targetedCapture.get()
            ?.takeIf { it.mediaContextId == contextId }
            ?.let { targetedCapture.compareAndSet(it, null) }
    }

    fun clear() {
        byMediaUrl.clear()
        byRequestGroup.clear()
        targetedCapture.set(null)
    }

    private fun prune() {
        val now = clock()
        byMediaUrl.entries.removeIf { it.value.expiresAt < now }
        byRequestGroup.entries.removeIf { it.value.expiresAt < now }
        targetedCapture.get()
            ?.takeIf { it.expiresAt < now }
            ?.let { targetedCapture.compareAndSet(it, null) }
    }

    private fun isValid(context: FacebookNetworkContext): Boolean =
        context.expiresAt >= clock()
}
```

TTL önerileri:

```text
Media URL exact map: 2 dakika
Request group: 20 saniye
Targeted capture: 5 saniye
```

Registry BrowserSession’a özeldir. Global Meta ailesi registry değildir.

---

# 13. SİTEREQUESTCONTEXTSTORE DÜZELTMESİ

Mevcut hata:

```kotlin
contextByFamily["meta"]["platformMediaId"] = lastId
```

Bu yapı kaldırılmalıdır.

`SiteRequestContextStore` yalnız authentication/header context’i tutmalıdır:

```text
authorization
x-asbd-id
x-ig-app-id
x-csrftoken
x-guest-token
```

Video kimliği burada global saklanmayacaktır.

Kaldır:

```kotlin
private val contextByFamily
getContext(...)
getPlatformMediaId(...) içindeki global fallback
```

Gerekirse yalnız request URL’den **anlık exact ID extraction** yardımcı metodu kalabilir:

```kotlin
fun extractPlatformMediaId(
    pageUrl: String,
    requestUrl: String,
): String?
```

Ama geçmişte görülen son ID’ye dönmez.

Per-video kimlik `FacebookRequestContextRegistry` tarafından tutulacaktır.

---

# 14. NETWORK ADAYLARINI ZENGİNLEŞTİRME

`MediaWebViewClient.kt` içinde candidate oluşturulmadan önce:

```kotlin
val facebookContext =
    delegate.facebookRequestContextRegistry.resolve(
        requestUrl = url,
        referer = request.requestHeaders
            .entries
            .firstOrNull { it.key.equals("referer", true) }
            ?.value,
    )
```

Candidate:

```kotlin
val candidate = MediaCandidate(
    url = url,
    pageUrl = candidatePageUrl,
    kind = kind,
    headers = contextualHeaders,
    source = "webview-request",
    observedInWebView = true,
    mediaContextId = facebookContext?.mediaContextId,
    platformMediaId =
        facebookContext?.platformMediaId
            ?: delegate.requestContextStore
                .extractPlatformMediaId(candidatePageUrl, url),
    postId = facebookContext?.postId,
    permalink = facebookContext?.permalink,
    requestGroupId = facebookContext?.requestGroupId,
)
```

Belirsiz context varsa alanlar null kalmalıdır. Son aktif video otomatik verilmez.

---

# 15. SERVICE WORKER SEKME VE CONTEXT İZOLASYONU

## 15.1 Registration genişlet

```kotlin
private data class Registration(
    @Volatile var pageUrl: String,
    @Volatile var isActive: Boolean,
    val browserSessionId: String,
    val onCandidate: (MediaCandidate) -> Unit,
    val onSubtitle: (MediaSubtitle) -> Unit,
    val requestContextStore: SiteRequestContextStore,
    val facebookContextRegistry:
        FacebookRequestContextRegistry,
)
```

## 15.2 Router tek veya exact session seçmeli

Mevcut host eşleşmesiyle birden fazla session döndürme kaldırılmalıdır.

Yeni sonuç:

```kotlin
data class RoutingDecision(
    val sessionId: String?,
    val reason: String,
)
```

Öncelik:

1. Exact context registry media URL
2. Exact referer URL/path
3. Exact active targeted capture
4. Tek matching host + aktif session
5. Tek açık session
6. Belirsiz → null

Aynı isteği iki Facebook sekmesine yayınlama.

Örnek:

```kotlin
fun selectSessionId(
    requestUrl: String,
    referer: String?,
    registrations: Map<String, RegistrationView>,
): RoutingDecision {
    val exactByContext = registrations
        .entries
        .filter {
            it.value.contextRegistry
                .resolve(requestUrl, referer = referer) != null
        }

    if (exactByContext.size == 1) {
        return RoutingDecision(
            exactByContext.single().key,
            "EXACT_CONTEXT",
        )
    }

    val exactReferer = registrations
        .filterValues {
            normalizePageIdentity(it.pageUrl) ==
                normalizePageIdentity(referer)
        }

    if (exactReferer.size == 1) {
        return RoutingDecision(
            exactReferer.keys.single(),
            "EXACT_REFERER",
        )
    }

    return RoutingDecision(null, "AMBIGUOUS")
}
```

## 15.3 Candidate zenginleştirme

Seçilen registration registry’si:

```kotlin
val context = registration.facebookContextRegistry.resolve(
    requestUrl = requestUrl,
    referer = referer,
)

MediaCandidate(
    // mevcut alanlar
    mediaContextId = context?.mediaContextId,
    platformMediaId = context?.platformMediaId,
    postId = context?.postId,
    permalink = context?.permalink,
    requestGroupId = context?.requestGroupId,
)
```

---

# 16. PASSIVE PROBE CONTEXT’İ

Probe callback’i ilk registration bilgisini bütün session’lara yayınlamayacaktır.

Mevcut şu yaklaşım kaldırılmalı:

```text
firstRegistration seç
→ probe yap
→ aynı sonucu bütün sessionIds’e gönder
```

Doğru:

```text
router tek session seçer
→ o session’ın registry/header context’iyle probe
→ sonuç yalnız aynı session’a gider
```

Probe sonucu:

```kotlin
candidate.copy(
    mediaContextId =
        candidate.mediaContextId ?: context?.mediaContextId,
    platformMediaId =
        candidate.platformMediaId ?: context?.platformMediaId,
    postId = candidate.postId ?: context?.postId,
    permalink = candidate.permalink ?: context?.permalink,
    requestGroupId =
        candidate.requestGroupId ?: context?.requestGroupId,
)
```

---

# 17. INLINE FACEBOOK DASH MANIFEST

Mevcut hatalı JS:

```javascript
URL.createObjectURL(
  new Blob([manifest], { type: "application/dash+xml" })
)
```

Bu `blob:` URL `MediaCandidateFilter` tarafından reddedilir.

## 17.1 Blob üretimini kaldır

JS, manifesti URL gibi `reportCandidate` ile göndermeyecektir.

Yeni metot:

```javascript
const reportFacebookDashManifest = (
  manifest,
  details
) => {
  if (
    typeof manifest !== "string" ||
    !manifest.includes("<MPD") ||
    manifest.length > MAX_INLINE_DASH_CHARS ||
    typeof bridge.reportFacebookDashManifest !== "function"
  ) {
    return;
  }

  bridge.reportFacebookDashManifest(JSON.stringify({
    manifest,
    mediaContextId: String(details.mediaContextId || ""),
    platformMediaId: String(details.platformMediaId || ""),
    postId: String(details.postId || ""),
    permalink: String(details.permalink || ""),
    requestGroupId: String(details.requestGroupId || ""),
    pageUrl: String(location.href || ""),
    reportedAt: Date.now()
  }));
};
```

Önerilen JS limit:

```text
MAX_INLINE_DASH_CHARS = 2_000_000
```

## 17.2 Native payload

```kotlin
data class FacebookInlineDashPayload(
    val manifest: String,
    val mediaContextId: String?,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val requestGroupId: String?,
    val pageUrl: String,
    val reportedAt: Long,
)
```

Bridge:

```kotlin
@JavascriptInterface
fun reportFacebookDashManifest(payloadJson: String) {
    if (payloadJson.length > MAX_DASH_PAYLOAD_LENGTH) return

    runCatching {
        val json = JSONObject(payloadJson)
        val manifest = json.optString("manifest")
        require(manifest.length <= MAX_INLINE_DASH_LENGTH)
        require(manifest.contains("<MPD", ignoreCase = true))

        FacebookInlineDashPayload(
            manifest = manifest,
            mediaContextId = json.optString("mediaContextId")
                .takeIf(String::isNotBlank),
            platformMediaId = json.optString("platformMediaId")
                .takeIf(String::isNotBlank),
            postId = json.optString("postId")
                .takeIf(String::isNotBlank),
            permalink = json.optString("permalink")
                .takeIf(String::isNotBlank),
            requestGroupId = json.optString("requestGroupId")
                .takeIf(String::isNotBlank),
            pageUrl = json.optString("pageUrl")
                .takeIf(::isHttpUrl)
                ?: pageUrlProvider(),
            reportedAt = json.optLong(
                "reportedAt",
                System.currentTimeMillis(),
            ),
        )
    }.onSuccess(onFacebookDashManifest)
}
```

## 17.3 Inline store

```kotlin
class FacebookInlineDashStore(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val entries =
        ConcurrentHashMap<String, FacebookInlineDashPayload>()

    fun put(payload: FacebookInlineDashPayload) {
        val key = payload.mediaContextId
            ?: payload.platformMediaId
            ?: payload.postId
            ?: return
        entries[key] = payload
        prune()
    }

    fun snapshotForContext(
        mediaContextId: String,
        platformMediaId: String?,
        postId: String?,
    ): List<FacebookInlineDashPayload> {
        prune()
        return entries.values.filter {
            it.mediaContextId == mediaContextId ||
                (
                    platformMediaId != null &&
                    it.platformMediaId == platformMediaId
                ) ||
                (
                    postId != null &&
                    it.postId == postId
                )
        }
    }

    fun clear() = entries.clear()

    private fun prune() {
        val oldest = clock() - INLINE_DASH_TTL_MS
        entries.entries.removeIf {
            it.value.reportedAt < oldest
        }
    }
}
```

## 17.4 UniversalMediaResolver overload

```kotlin
suspend fun resolve(
    candidates: List<MediaCandidate>,
    inlineDashManifests:
        List<FacebookInlineDashPayload> = emptyList(),
    capturedSubtitles: List<MediaSubtitle>,
    userAgent: String,
    currentMediaTitle: String?,
    cookieProvider: (String) -> String?,
): Result
```

Inline parse:

```kotlin
val inlineVariants = inlineDashManifests.flatMap { payload ->
    val headers = MediaRequestHeaders.build(
        captured = emptyMap(),
        mediaUrl = payload.pageUrl,
        pageUrl = payload.pageUrl,
        userAgent = userAgent,
        cookieProvider = cookieProvider,
    )

    val parsed = runCatching {
        DashManifestParser.parse(
            manifestUrl = payload.pageUrl,
            body = payload.manifest,
            headers = headers,
        )
    }.getOrElse {
        DebugLogger.log(
            "FACEBOOK_INLINE_DASH_PARSE_FAILED",
            "type=${it.javaClass.simpleName}",
        )
        return@flatMap emptyList()
    }

    if (parsed.protectedContent) {
        resolverMessage = parsed.drmReason
        emptyList()
    } else {
        parsed.variants.map { variant ->
            variant.copy(
                source = "facebook-inline-dash",
                mediaTitle = currentMediaTitle,
                mediaContextId = payload.mediaContextId,
                platformMediaId = payload.platformMediaId,
                postId = payload.postId,
                requestGroupId = payload.requestGroupId,
                subtitles = capturedSubtitles,
            )
        }
    }
}
```

Sonuç `network variants + inline variants` olarak birleştirilir.

---

# 18. FETCH/XHR PERFORMANS FİLTRESİ

Mevcut her `fetch` cevabına `clone().text()` uygulaması kaldırılmalıdır.

## 18.1 URL filtresi

```javascript
const shouldInspectFacebookResponse = (url, response) => {
  const value = String(url || "");
  if (
    !value.includes("/api/graphql") &&
    !value.includes("/graphql") &&
    !value.includes("graphql")
  ) {
    return false;
  }

  const contentType =
    response &&
    response.headers &&
    response.headers.get
      ? String(response.headers.get("content-type") || "")
      : "";

  if (
    contentType &&
    !contentType.includes("json") &&
    !contentType.includes("text")
  ) {
    return false;
  }

  const length = Number(
    response &&
    response.headers &&
    response.headers.get
      ? response.headers.get("content-length")
      : 0
  );

  return !length || length <= MAX_FACEBOOK_RESPONSE_BYTES;
};
```

## 18.2 Fetch

```javascript
window.fetch = async function(input, init) {
  const requestUrl =
    typeof input === "string"
      ? input
      : String((input && input.url) || "");

  const requestGroupId = generateRequestGroupId();
  const response = await originalFetch.apply(this, arguments);

  if (!shouldInspectFacebookResponse(requestUrl, response)) {
    return response;
  }

  try {
    const clone = response.clone();
    clone.text().then((text) => {
      if (text.length <= MAX_FACEBOOK_RESPONSE_CHARS) {
        parseGraphqlResponse(
          text,
          requestGroupId,
          requestUrl
        );
      }
    }).catch(() => {});
  } catch (_) {}

  return response;
};
```

## 18.3 XHR

`open` sırasında URL kaydet. Yalnız ilgili GraphQL URL’sinde load listener ekle.

```javascript
XMLHttpRequest.prototype.send = function(body) {
  const requestUrl = String(this.__videoCepUrl || "");
  if (!isFacebookGraphqlUrl(requestUrl)) {
    return originalSend.apply(this, arguments);
  }

  const requestGroupId = generateRequestGroupId();

  this.addEventListener("load", function onLoad() {
    try {
      const contentType =
        String(this.getResponseHeader("content-type") || "");
      if (
        (this.responseType === "" ||
         this.responseType === "text") &&
        (!contentType ||
         contentType.includes("json") ||
         contentType.includes("text")) &&
        this.responseText.length <=
          MAX_FACEBOOK_RESPONSE_CHARS
      ) {
        parseGraphqlResponse(
          this.responseText,
          requestGroupId,
          requestUrl
        );
      }
    } catch (_) {}
  }, { once: true });

  return originalSend.apply(this, arguments);
};
```

## 18.4 Recursive sınır

```javascript
const extractMediaFromObj = (
  obj,
  context,
  depth = 0,
  counter = { value: 0 }
) => {
  if (
    !obj ||
    typeof obj !== "object" ||
    depth > MAX_GRAPHQL_DEPTH ||
    counter.value++ > MAX_GRAPHQL_NODES
  ) {
    return;
  }

  // alanları işle

  Object.values(obj).forEach((child) => {
    extractMediaFromObj(
      child,
      context,
      depth + 1,
      counter
    );
  });
};
```

Öneri:

```text
MAX_GRAPHQL_DEPTH = 20
MAX_GRAPHQL_NODES = 20_000
MAX_FACEBOOK_RESPONSE_CHARS = 4_000_000
```

Gerçek cihaz ölçümüne göre küçültülebilir.

---

# 19. GRAPHQL VİDEO CONTEXT EŞLEŞTİRMESİ

Response içinden:

```text
id
video_id
story_fbid
feedback.id
permalink_url
url
shortcode
```

alanları kontrollü çıkar.

Platform ID bulunduğunda JS context map’te eşleşme ara:

```javascript
const findFacebookContext = ({
  platformMediaId,
  postId,
  permalink
}) => {
  for (const context of fbContextMap.values()) {
    if (
      platformMediaId &&
      context.platformMediaId === platformMediaId
    ) {
      return context;
    }
    if (
      postId &&
      context.postId === postId
    ) {
      return context;
    }
    if (
      permalink &&
      normalizePermalink(context.permalink) ===
        normalizePermalink(permalink)
    ) {
      return context;
    }
  }
  return null;
};
```

Aday:

```javascript
const matchedContext = findFacebookContext({
  platformMediaId,
  postId,
  permalink
});

reportFacebookContextCandidate(url, {
  mime: "video/mp4",
  source: "facebook-graphql",
  mediaContextId:
    matchedContext ? matchedContext.contextId : "",
  platformMediaId,
  postId,
  permalink,
  requestGroupId
});
```

Exact context bulunmuyorsa global `currentPlaybackSessionId` verme.

---

# 20. MUTATIONOBSERVER DÜZELTMESİ

Mevcut `fallbackRoot = document` ile her mutation sonrası tüm video listesini tarama kaldırılmalıdır.

Doğru:

```javascript
mediaObserver = new MutationObserver((mutations) => {
  const roots = new Set();

  for (const mutation of mutations) {
    for (const node of mutation.addedNodes) {
      if (!(node instanceof Element)) continue;

      if (
        node.matches &&
        node.matches("video,audio,source,track")
      ) {
        roots.add(node);
        continue;
      }

      if (
        node.querySelector &&
        node.querySelector("video,audio,source,track")
      ) {
        roots.add(node);
      }
    }

    if (
      mutation.type === "attributes" &&
      mutation.target instanceof Element
    ) {
      roots.add(mutation.target);
    }
  }

  scheduleMutationRoots(roots);
});
```

`document` fallback sadece ilk kurulumda bir defa kullanılabilir.

İlk kurulum:

```javascript
inspectRoot(document);
```

Sonraki mutation’larda full document scan yok.

---

# 21. FAB VE OBSERVER CLEANUP

Her video için resource object sakla:

```javascript
const fbVideoResources = new WeakMap();
const activeFacebookResources = new Set();

const resources = {
  video,
  button,
  intersectionObserver,
  resizeObserver,
  onPlay,
  onPlaying,
  contextId,
  lastSeenAt: Date.now()
};
```

Observer oluştur:

```javascript
const intersectionObserver =
  window.IntersectionObserver
    ? new IntersectionObserver(updateButtonPosition)
    : null;

intersectionObserver?.observe(video);

const resizeObserver =
  window.ResizeObserver
    ? new ResizeObserver(updateButtonPosition)
    : null;

resizeObserver?.observe(video);
```

Cleanup:

```javascript
const cleanupFacebookVideo = (resources) => {
  try {
    resources.intersectionObserver?.disconnect();
    resources.resizeObserver?.disconnect();
    resources.video?.removeEventListener(
      "play",
      resources.onPlay
    );
    resources.video?.removeEventListener(
      "playing",
      resources.onPlaying
    );
    resources.button?.remove();
    fbContextMap.delete(resources.contextId);
    activeFacebookResources.delete(resources);
  } catch (_) {}
};
```

Stale sweep debug/olay tabanlı:

```javascript
const sweepDisconnectedFacebookVideos = () => {
  for (const resources of activeFacebookResources) {
    if (!resources.video.isConnected) {
      cleanupFacebookVideo(resources);
    }
  }
};
```

Her saniye full scan yapma. Mutation removal veya sınırlı aralık/idle callback kullanılabilir.

Sayfa unload:

```javascript
window.addEventListener("pagehide", () => {
  for (const resources of activeFacebookResources) {
    cleanupFacebookVideo(resources);
  }
  mediaObserver?.disconnect();
}, { once: true });
```

---

# 22. TARGETED CAPTURE

Context snapshot ve inline DASH boşsa 5 saniyelik targeted capture kullan.

## Native

```kotlin
data class FacebookTargetedCapture(
    val browserSessionId: String,
    val mediaContextId: String,
    val platformMediaId: String?,
    val postId: String?,
    val permalink: String?,
    val requestGroupId: String,
    val startedAt: Long,
    val expiresAt: Long,
)
```

Başlat:

```kotlin
private fun startFacebookTargetedCapture(
    session: BrowserSession,
    request: FacebookFabRequest,
) {
    val now = System.currentTimeMillis()
    val capture = FacebookTargetedCapture(
        browserSessionId = session.sessionId,
        mediaContextId = request.contextId,
        platformMediaId = request.platformMediaId,
        postId = request.postId,
        permalink = request.permalink,
        requestGroupId =
            request.requestGroupId
                ?: "target_${UUID.randomUUID()}",
        startedAt = now,
        expiresAt = now + 5_000L,
    )

    session.facebookRequestContextRegistry
        .startTargetedCapture(capture)

    session.webViewInstance?.evaluateJavascript(
        """
        window.__videoCepCaptureFacebookContext &&
        window.__videoCepCaptureFacebookContext(
          ${JSONObject.quote(request.contextId)}
        );
        """.trimIndent(),
        null,
    )
}
```

5 saniye sonunda coordinator bir kez daha context snapshot çözer. Sonsuz tekrar yok.

## JavaScript API

```javascript
window.__videoCepCaptureFacebookContext =
  function(contextId) {
    const context = fbContextMap.get(String(contextId));
    if (!context || !context.video) return false;

    const video = context.video;
    inspectMedia(video);

    const src = String(video.currentSrc || video.src || "");
    if (src && !src.startsWith("blob:")) {
      reportFacebookContextCandidate(src, {
        mediaContextId: context.contextId,
        platformMediaId: context.platformMediaId,
        postId: context.postId,
        permalink: context.permalink,
        requestGroupId:
          context.lastRequestGroupId || ""
      });
    }

    return true;
  };
```

---

# 23. PROFILE VE RECOVERY EKSİKLERİ

## 23.1 Yalnız desktop profili desktop

`BrowserCompatibilityProfile.kt`:

```text
LEGACY_MEDIA.uaMode = mobile
SAFE_RECOVERY.uaMode = mobile
SOCIAL_MEDIA.uaMode = mobile
LIGHTWEIGHT.uaMode = mobile
DESKTOP_COMPATIBILITY.uaMode = desktop
```

`BrowserWebViewHost.kt`:

Hatalı:

```kotlin
session.desktopCompatibilityMode ||
    profile.uaMode == "desktop"
```

Doğru canonical kontrol:

```kotlin
val useDesktopUserAgent =
    profile.type ==
        ProfileType.DESKTOP_COMPATIBILITY
```

`desktopCompatibilityMode` eski state ise canonical profile’a migrate et ve ikili karar kaynağını kaldır.

## 23.2 Navigation-scoped recovery

`BlankScreenRecoveryStateMachine.onNavigationChanged()` üretimden çağrılmalıdır.

`MediaWebViewClient.onPageStarted`:

```kotlin
override fun onPageStarted(
    view: WebView?,
    url: String?,
    favicon: Bitmap?,
) {
    super.onPageStarted(view, url, favicon)
    val safeUrl = url.orEmpty()

    recoveryStateMachine.onNavigationChanged(
        navigationId =
            delegate.nextNavigationId(safeUrl),
        newUrl = safeUrl,
    )

    // normal akış
}
```

Aynı recovery reload’unu yeni kullanıcı navigasyonu saymamak için `NavigationOrigin` kullan:

```text
USER
REDIRECT
RELOAD
RECOVERY
RESTORE
```

## 23.3 Profil değişince reload

```kotlin
private fun attemptProfileSwitch(...) {
    onProfileSwitch(session, switchTo)

    session.webViewInstance?.post {
        session.webViewInstance?.reload()
    }
}
```

UA yalnız değişip mevcut sayfa kontrol edilmeyecek.

## 23.4 Hard restore

`restoreState` sonucu:

```kotlin
val restored = snapshot.webViewState
    ?.let(webView::restoreState)
    != null

if (!restored) {
    webView.loadUrl(snapshot.url)
}
```

Visual commit sonrası:

```kotlin
webView.postVisualStateCallback(
    snapshot.navigationId,
) {
    webView.scrollTo(
        snapshot.scrollX,
        snapshot.scrollY,
    )
    viewModel.consumeHardRecoverySnapshot(
        snapshot.navigationId
    )
}
```

Snapshot restore tamamlanmadan temizlenmez.

Hard recovery otomatik desktop’a geçmez.

---

# 24. EXTERNAL SCHEME

Yeni veya mevcut handler:

```kotlin
sealed interface ExternalNavigationResult {
    data object OpenedExternally
    data class LoadFallback(val url: String)
    data class Failed(val message: String)
    data object NotHandled
}
```

Destek:

```text
intent
mailto
tel
sms
market
tg
whatsapp
```

Yalnız kullanıcı gesture ile:

```kotlin
if (!request.hasGesture()) {
    return ExternalNavigationResult.Failed(
        "Harici bağlantı kullanıcı etkileşimi gerektiriyor"
    )
}
```

`intent://`:

```kotlin
val intent = Intent.parseUri(
    url,
    Intent.URI_INTENT_SCHEME,
)
val fallback = intent.getStringExtra(
    "browser_fallback_url"
)
```

Paket yoksa HTTPS fallback yüklenir.

`javascript:`, `file:`, `data:` dış navigasyon olarak açılmaz.

---

# 25. TEST DOSYALARI VE ZORUNLU KODLAR

## 25.1 `CandidateStoreFacebookContextTest.kt`

```kotlin
@Test
fun `context A snapshot never returns context B`() = runTest {
    val store = CandidateStore("test", this)

    store.recordCandidate(
        candidate(
            url = "https://video.fbcdn.net/a.mp4",
            contextId = "A",
            platformId = "101",
        ),
        store.getCurrentSessionGeneration(),
    )
    store.recordCandidate(
        candidate(
            url = "https://video.fbcdn.net/b.mp4",
            contextId = "B",
            platformId = "202",
        ),
        store.getCurrentSessionGeneration(),
    )

    advanceUntilIdle()

    val result = store.snapshotForFacebookRequest(
        FacebookFabRequest(
            contextId = "A",
            playbackSessionId = null,
            domVideoId = null,
            platformMediaId = "101",
            postId = null,
            permalink = null,
            sourceFingerprint = null,
            containerFingerprint = null,
            requestGroupId = null,
            elementGeneration = null,
            pageUrl = "https://facebook.com/",
            clickedAt = 1L,
        ),
    )

    assertEquals(
        listOf("https://video.fbcdn.net/a.mp4"),
        result.map(MediaCandidate::url),
    )
}
```

## 25.2 Context’siz joker testi

```kotlin
@Test
fun `context candidate does not merge with unassigned candidate`() {
    // Same URL but one candidate A context, other null.
    // Store must keep them separate unless exact request group evidence exists.
}
```

## 25.3 Coordinator testi

```kotlin
@Test
fun `facebook coordinator passes exact context snapshot to resolver`() =
    runTest {
        // Fake CandidateStore A+B
        // Fake resolver records candidates
        // Resolve A
        // Assert resolver input only A
    }
```

Bu test `son2`deki ana regresyonu yakalamalıdır.

## 25.4 Bridge testi

```kotlin
@Test
fun `facebook bridge invokes callback exactly once with all fields`() {
    var captured: FacebookFabRequest? = null

    val bridge = MediaJavascriptBridge(
        pageUrlProvider = { "https://facebook.com/" },
        onCandidate = {},
        onSubtitle = {},
        onFacebookVideoDownloadRequested = {
            check(captured == null)
            captured = it
        },
        onFacebookDashManifest = {},
    )

    bridge.requestDownloadForFacebookVideo(
        """
        {
          "contextId":"ctx-A",
          "platformMediaId":"123",
          "postId":"456",
          "requestGroupId":"req-A",
          "clickedAt":99
        }
        """.trimIndent(),
    )

    assertEquals("ctx-A", captured?.contextId)
    assertEquals("123", captured?.platformMediaId)
    assertEquals("req-A", captured?.requestGroupId)
}
```

## 25.5 Inline DASH testi

```kotlin
@Test
fun `inline dash is parsed without blob url`() = runTest {
    val payload = FacebookInlineDashPayload(
        manifest = validDashFixture,
        mediaContextId = "ctx-A",
        platformMediaId = "123",
        postId = "456",
        permalink = null,
        requestGroupId = "req-A",
        pageUrl = "https://facebook.com/reel/123",
        reportedAt = 1L,
    )

    // Universal resolver inline path
    // Assert variants not empty
    // Assert kind DASH
    // Assert context ctx-A
}
```

## 25.6 Registry testi

```kotlin
@Test
fun `request groups A and B never cross`() {
    val registry = FacebookRequestContextRegistry(
        clock = { 1_000L }
    )

    registry.registerCandidate(
        candidate(
            url = "https://fbcdn.net/a.mp4",
            contextId = "A",
            requestGroupId = "req-A",
        ),
    )
    registry.registerCandidate(
        candidate(
            url = "https://fbcdn.net/b.mp4",
            contextId = "B",
            requestGroupId = "req-B",
        ),
    )

    assertEquals(
        "A",
        registry.resolve(
            "https://fbcdn.net/a.mp4"
        )?.mediaContextId,
    )
    assertEquals(
        "B",
        registry.resolve(
            "https://fbcdn.net/b.mp4"
        )?.mediaContextId,
    )
}
```

## 25.7 Service Worker iki sekme

```kotlin
@Test
fun `same host facebook tabs are isolated by context`() {
    // Session A registry knows a.mp4
    // Session B registry knows b.mp4
    // Router a.mp4 -> only A
    // Router b.mp4 -> only B
}
```

## 25.8 Recovery tests

- `LEGACY_MEDIA` mobile UA
- only desktop compatibility uses desktop
- navigation change resets recovery
- profile switch reloads
- restore fallback loadUrl
- scroll restored once

---

# 26. JAVASCRIPT TESTLERİ

En az fixture testleri:

```text
facebook_new_video_without_play.html
facebook_reused_video_element.html
facebook_graphql_two_videos.html
facebook_inline_dash.html
facebook_cleanup_100_videos.html
```

Kontroller:

1. Yeni video play olmadan context/FAB alır.
2. Aynı video elementinin container/fingerprint’i değişince yeni context oluşur.
3. A ve B GraphQL response’ları ayrı request group/context taşır.
4. Inline DASH blob URL üretmez.
5. 100 video ekle/çıkar sonrası resource set sınırsız büyümez.
6. Facebook dışı fetch response parse edilmez.
7. Binary response text’e çevrilmez.
8. Full document mutation scan tekrarlanmaz.

`node --check` zorunlu ama tek başına yeterli değildir.

---

# 27. WORKFLOW DÜZELTMESİ

Mevcut workflow sadece:

```yaml
branches: ["main", "codex/**"]
```

ise yeni dal push’unda CI çalışmaz.

`.github/workflows/android.yml`:

```yaml
on:
  push:
    branches:
      - main
      - "codex/**"
      - "fix/**"
  pull_request:
    branches:
      - main
```

Workflow’da en az:

```text
unit tests
lint
assembleDebug
```

olmalıdır.

Mümkünse:

```text
assembleRelease
```

keystore gerektirmeyen unsigned release compile kontrolü olarak eklenebilir.

---

# 28. COMMIT PLANI

Kesin commit sırası:

```text
01-audit-son2-facebook-call-chain
02-facebook-request-payload-contract
03-facebook-js-request-group-and-filtering
04-facebook-inline-dash-native-bridge
05-facebook-js-observer-resource-cleanup
06-facebook-session-request-context-registry
07-facebook-network-candidate-context-enrichment
08-facebook-serviceworker-exact-tab-routing
09-facebook-passive-probe-session-isolation
10-facebook-context-scoped-candidate-dedupe
11-facebook-context-direct-resolver-coordinator
12-facebook-targeted-capture-fallback
13-facebook-variant-context-preservation
14-browser-profile-recovery-final-repair
15-browser-external-scheme-final-repair
16-facebook-context-unit-tests
17-facebook-js-fixture-tests
18-facebook-two-tab-integration-tests
19-ci-fix-branch-and-quality-gates
20-final-facebook-browser-regression
```

Her committen sonra uygun olarak:

```bash
./gradlew test
./gradlew lint
./gradlew assembleDebug
```

Final:

```bash
./gradlew test
./gradlew lint
./gradlew assembleDebug
./gradlew assembleRelease
```

Gerçek görev isimleri modüle göre doğrulanacaktır.

---

# 29. MANUEL TEST MATRİSİ

Zorunlu gerçek cihaz testleri:

1. Facebook ana feed 5 farklı video
2. FAB A/B/C ayrı kalite listesi
3. İlk video linki B ve C’de yok
4. Sonraki video preload edilirken A açık
5. Aynı DOM video elementi yeniden kullanılıyor
6. İki video aynı anda kısmen görünür
7. Autoplay açık
8. Autoplay kapalı
9. Reels hızlı aşağı kaydırma
10. Yukarı geri dönme
11. `/watch`
12. SD + HD
13. DASH video + audio
14. Reklam videosu ayrımı
15. Aynı videoya çift FAB tıklama
16. İki Facebook sekmesi
17. Sekme A’da video A, sekme B’de video B
18. Arka plan/geri dönüş
19. Renderer recovery
20. 30 dakika Reels
21. 100+ video node
22. Bellek/observer/context sayısı

Her testte debug raporu:

```text
FAB_CONTEXT_ID:
PLATFORM_MEDIA_ID:
REQUEST_GROUP_ID:
RESOLVER_INPUT_URLS:
RESOLVED_VARIANTS:
WRONG_CONTEXT_COUNT:
ACTIVE_RESOURCE_COUNT:
```

`WRONG_CONTEXT_COUNT` her testte `0` olmalıdır.

---

# 30. TAMAMLAMA KAPILARI

Görev aşağıdakilerin tamamı olmadan bitmeyecektir:

## Kod kapısı

- Facebook callback no-op değil.
- `FacebookFabRequest` tüm alanları taşıyor.
- Generic callback’e geri dönüş yok.
- Context snapshot doğrudan resolver girdisi.
- Candidate dedupe context-safe.
- Variant context korunuyor.
- Request registry session bazlı.
- SiteRequestContextStore son video ID tutmuyor.
- Network candidate context’li.
- Service Worker tek doğru sekmeye gider.
- Probe tek doğru sekmeye gider.
- Inline DASH blob kullanmıyor.
- Inline DASH native parser’a gidiyor.
- Fetch/XHR filtreli.
- Recursive/response boyut sınırı var.
- Mutation full document fallback yok.
- FAB observer cleanup var.
- Targeted capture maksimum bir kez.
- Yalnız desktop profile desktop.
- Recovery navigation bazlı.
- Hard restore fallback/scroll var.
- External schemes çalışıyor.

## Test kapısı

- Tüm yeni unit testler yeşil.
- JS syntax ve fixture testleri yeşil.
- İki sekme testi yeşil.
- Inline DASH testi yeşil.
- Coordinator resolver-input testi yeşil.
- Recovery testleri yeşil.
- Lint yeşil.
- Debug build yeşil.
- Release compile yeşil.
- GitHub Actions yeşil.

## Manuel kapı

- FAB A → yalnız A
- FAB B → yalnız B
- FAB C → yalnız C
- İki sekme karışmıyor
- DASH kalite geliyor
- 30 dakikada belirgin leak yok
- İlk video linki sonraki FAB’lara sızmıyor

---

# 31. SON RAPOR ŞABLONU

Her ajan:

```text
AJAN:
DOSYA SAHİPLİĞİ:
KÖK NEDEN:
DEĞİŞEN DOSYALAR:
ÖNCEKİ ÇAĞRI ZİNCİRİ:
YENİ ÇAĞRI ZİNCİRİ:
KALDIRILAN HATALI KOD:
EKLENEN TEST:
TEST SONUCU:
COMMIT:
KALAN RİSK:
```

Ana ajan final:

```text
FACEBOOK FAB DIRECT RESOLVER:
PASS / FAIL

CONTEXT A-B-C ISOLATION:
PASS / FAIL

NETWORK CONTEXT:
PASS / FAIL

SERVICE WORKER TWO TAB:
PASS / FAIL

PASSIVE PROBE ISOLATION:
PASS / FAIL

INLINE DASH:
PASS / FAIL

REQUEST GROUP:
PASS / FAIL

OBSERVER CLEANUP:
PASS / FAIL

TARGETED CAPTURE:
PASS / FAIL

PROFILE/RECOVERY:
PASS / FAIL

UNIT:
PASS / FAIL

LINT:
PASS / FAIL

DEBUG BUILD:
PASS / FAIL

RELEASE BUILD:
PASS / FAIL

GITHUB ACTIONS:
PASS / FAIL

MANUAL MATRIX:
x / 22 PASSED

AÇIK KALAN RİSKLER:
```

Herhangi bir temel madde `FAIL` ise “tamamlandı” denmeyecektir.

---

# 32. SON TALİMAT

Bu görevin ana hatası şudur:

```text
Doğru context snapshot alınıyor
ama resolver’a doğrudan verilmiyor.
```

İlk düzeltme bunu kesin olarak çözmektir.

Nihai zorunlu zincir:

```text
Facebook FAB
→ FacebookFabRequest
→ FacebookVideoDownloadCoordinator
→ CandidateStore.snapshotForFacebookRequest
→ exact context candidates
→ inline DASH payloads
→ UniversalMediaResolver
→ context-preserving MediaVariants
→ kalite listesi
→ DownloadEnqueuer
```

Network zinciri:

```text
JS candidate/context
→ FacebookRequestContextRegistry
→ MediaWebViewClient / Service Worker / Probe
→ context-enriched MediaCandidate
→ CandidateStore
```

Hiçbir noktada:

```text
global last platformMediaId
currentPlaybackSessionId fallback
30 saniyelik toplu sahiplenme
bütün sekmelere broadcast
blob DASH URL
her fetch response clone.text
```

kullanılmayacaktır.

Bütün değişiklikleri gerçek kaynak koduna göre uygula, test et, yalnız yeni repoya push et ve GitHub Actions başarıyla tamamlanmadan görevi bitirme.
