# VideoCep Tarayıcı Motoru Performans Raporu ve Yol Haritası

Bu doküman, VideoCep Browser bileşeninin "Chrome akıcılığı, sıfır gereksiz recomposition, sıfır gereksiz WebView yeniden oluşturulması ve en düşük kaynak kullanımı" seviyesine ulaştırılması için gereken tüm optimizasyon adımlarını içermektedir. Dokümandaki sıra ve mimari kararlar gelecekteki geliştirmelerin tek resmi kılavuzudur. 

**DOKUNULMAYACAK SİSTEMLER:**
Mevcut mimaride yer alan; Resolver Chain, Universal Resolver, Media Detection, HLS, DASH, MP4 Detection, Download Worker, DownloadExecutionCoordinator, Fast Cancel, Pause, Resume, Delete, Retry, CookieManager, SessionHeaderStore, Header aktarımı, Referer, Origin, JS Bridge, Logger, Facebook/Instagram/Vimeo/Dailymotion destekleri ve Browser Download sistemi **kesinlikle korunacaktır.**

---

## 1. Mevcut Browser Mimarisi

Şu anki mimari tamamen Jetpack Compose üzerinde `AndroidView` kullanarak çalışan tekil bir WebView wrapper yapısıdır:
*   **BrowserScreen**: UI bileşenlerini (Arama çubuğu, Floating Action Button, BottomSheet) ve `AndroidView` blokunu birleştirir. Tüm state'ler (`address`, `pageUrl`, `candidates`, `variants`) Compose içerisinde `mutableStateOf` ve `mutableStateListOf` ile tutulur. 
*   **BrowserViewModel**: Yoktur. (State'ler doğrudan BrowserScreen'de tutulmaktadır).
*   **MediaWebViewClient**: `WebViewClient` sınıfını miras alır. Sayfa başlangıç, bitişini izler, reklam engelleme (`AdBlockRules`) için `shouldOverrideUrlLoading` kullanır. `shouldInterceptRequest` içinde her ağ isteğini yakalayıp `MediaClassifier` üzerinden medya kontrolü yapar.
*   **MediaWebChromeClient**: Tam ekran video (Custom View) gösterme süreçlerini (`onShowCustomView`, `onHideCustomView`) yönetir.
*   **JS Bridge (`MediaJavascriptBridge`)**: Java-Javascript arayüzüdür (`@JavascriptInterface`). JS üzerinden gelen JSON nesnelerini Native nesnelere dönüştürür ve `BrowserScreen` içindeki callback'lere iletir.
*   **media_capture.js**: Dokümanın shadow-root'larını `MutationObserver` ile dinler, `fetch` ve `XMLHttpRequest` metodlarını sararak (monkey-patch) kancalar atar, her medya varyantını JS Bridge ile Native ortama yollar. Ayrıca `setInterval` ile sürekli belirli player frame'lerini denetler.
*   **Popup Sistemi**: Devre dışıdır. `settings.setSupportMultipleWindows(false)` ile yeni pencere açılması kapatılmıştır.

## 2. Veri Akışı

Mevcut tarayıcıdaki bir video yakalama döngüsü şu şekilde çalışır:

1.  **Kullanıcı URL girer** -> Adres çubuğundan URL alınır.
2.  **WebView** -> `loadUrl(url)` ile istek başlatılır.
3.  **Intercept / JS Injection** -> Hem `WebViewClient.shouldInterceptRequest` ağ trafiğini dinler, hem de JS tarafındaki `media_capture.js` `XHR/fetch` metodlarını intercept eder.
4.  **Candidate (Aday) Oluşumu** -> JS'ten `reportCandidate` veya WebViewClient'tan intercept sonucu oluşan medya URL'leri `onCandidate` callback'i üzerinden Native'e gelir.
5.  **Recomposition** -> `BrowserScreen` içinde bulunan `candidates` listesine ekleme yapılır, Floating Action Button üzerindeki badge sayacı güncellenir.
6.  **Resolver** -> Kullanıcı FAB'a tıklayınca, tüm adaylar toplanıp coroutine üzerinden `NetworkMediaResolver`'a yollanır. Headers, Cookie'ler enjekte edilir.
7.  **BottomSheet** -> Resolver'dan dönen kesin URL'ler varyant olarak (`MediaVariant`) BottomSheet'te listelenir.
8.  **Download** -> Kullanıcı bir varyanta tıkladığında, `DownloadEnqueuer` ile istek Worker'lara gönderilir ve indirme başlatılır.

## 3. Kesin Darboğazlar

1.  **Compose Recomposition Darboğazı (`BrowserScreen`):**
    `BrowserScreen.kt` içerisindeki `candidates.add(candidate)` veya update işlemleri, `candidates` listesinin (SnapshotStateList) mutate edilmesine neden olur. Listelerde mutasyon yapıldığında, onu kullanan Scope (`BrowserScreen` içeriği) tamamen Recompose olur.
2.  **Ağ Interception Darboğazı İhtimali (`AdBlockRules`):**
    `MediaWebViewClient` içinde `shouldInterceptRequest` tetiklenirken her kaynak için `AdBlockRules.shouldBlock(url)` çağrılır. Burada `URI(url).host` metodu kullanıldığında java parsing işlemi yapılır. Bu, ölçümlerle doğrulanması gereken potansiyel bir darboğazdır.
3.  **WebView Yok Edilmesi (`WebView destroy`):**
    `BrowserScreen` recompose edildiğinde değil ama Navigation sonucu dispose olduğunda, `DisposableEffect` içinde `webView.destroy()` çağrılır. Geri dönüldüğünde baştan yaratılması gerekir ve tüm JIT/Cache sıfırlanır.

## 4. WebView Lifecycle Kuralları

*   **Remember ediliyor mu?:** Evet, sadece mevcut Compose Lifecycle'ı için (`remember { mutableStateOf<WebView?> }`).
*   **Destroy oluyor mu?:** Evet, ekrandan çıkıldığında (Dispose) silinir.
*   **Sahiplik ve Context Kuralları:**
    *   WebView **doğrudan Singleton içinde Activity Context ile tutulmayacaktır.**
    *   Process-scope sınırsız global WebView havuzu kurulmayacaktır.
    *   WebView lifecycle sahibi (örn. dar kapsamlı bir ViewModel) açıkça tanımlanacaktır.
    *   Activity/Navigation lifecycle ile ilişki kesildiğinde memory leak oluşmamalıdır. Context sızıntısı testi kesinlikle yapılmalıdır.
    *   WebView parent değiştirilirken önce eski parent'tan (örneğin AndroidView'dan) güvenli biçimde ayrılmalıdır (detach).
    *   Application Context kullanımı körü körüne uygulanmamalı; WebView tema, pencere ve izin davranışları dikkate alınmalıdır.
    *   İlk aşamada çoklu sekme veya WebView pool **kurulmayacaktır.** Önce tek mevcut WebView'ın ekran geçişlerinde güvenli biçimde korunması çözülecektir.

## 5. Compose Analizi ve BrowserViewModel Sınırı

**İzole Edilmeli:** Kesinlikle `candidates` listesi `BrowserScreen` kökünden koparılmalıdır. 
Eğer bu işlem için bir `BrowserViewModel` oluşturulacaksa sınırlar şöyledir:

**BrowserViewModel yalnızca şunları tutabilir:**
*   Mevcut URL, Başlık ve Yükleme durumu
*   WebView instance sahipliği için gerekli dar state
*   Candidate count veya candidate deposuna referans
*   Render recovery bilgisi

**BrowserViewModel'a kesinlikle taşınmayacak olanlar:**
*   Resolver motoru, Download motoru
*   HLS/DASH logic
*   Cookie/session altyapısının tamamı
*   Tüm BrowserScreen UI mantığı ve Büyük mimari refactor

## 6. Candidate Sistemi İzolasyonu Başarı Kriteri

Candidate izolasyonu (Aşama 2 veya 3) yapıldığında aşağıdaki kriterler KESİN olarak sağlanmalıdır:
Yeni bir medya adayı geldiğinde:
*   AndroidView/WebView yeniden oluşturulmamalıdır.
*   WebView update bloğu gereksiz çalışmamalıdır.
*   AddressBar, Toolbar ve Bottom navigation recompose **olmamalıdır.**
*   Yalnızca candidate badge ve açık ise candidate BottomSheet güncellenmelidir.
*   Aynı candidate tekrar geldiğinde UI emission üretilmemelidir.

## 7. JavaScript Optimizasyonu Kuralları

*   `media_capture.js` ilk aşamalarda değiştirilmez.
*   `setInterval` doğrudan kaldırılmaz. Önce injection sayısı, interval çalışma sıklığı, duplicate candidate sayısı ve CPU etkisi ölçülür.
*   Video yakalama başarısını azaltacak hiçbir değişiklik ölçümsüz yapılmaz.
*   document-start injection ve onPageFinished injection'ın gerçekten aynı script'i iki kez kurduğu doğrulanırsa, ayrıca dar bir aşamada ele alınır.

## 8. Network ve AdBlock Kuralları

**Şu an nasıl?:** `AdBlockRules.shouldBlock(url)` metodu içinde URL önce `URI(url).host` çağrısıyla ayrıştırılır.
**Kural:**
*   Önce AdBlockRules benchmark edilecektir.
*   `URI(url).host` çağrısının gerçek süre ve CPU maliyeti ölçülecektir.
*   `shouldInterceptRequest` başına ortalama ve maksimum süre raporlanacaktır.
*   **Yalnızca ölçüm gerçek darboğaz olduğunu kanıtlarsa** optimize edilecektir.
*   Doğruluk kaybına neden olacak kırılgan substring parser kullanılmayacaktır. Gerekirse güvenli, allocation azaltılmış host extraction veya cache yaklaşımı değerlendirilecektir. IPv6, port, encoded URL, punycode ve bozuk URL davranışı korunacaktır.
*   Aşama 1 kapsamında `AdBlockRules` **kesinlikle değiştirilmeyecektir.**

## 9. RenderProcessGone (Recovery) Kuralları

**Mevcut durum:** Uygulanmamıştır.
**Kurallar:**
*   `onRenderProcessGone` desteği eklenecektir.
*   Çökmüş WebView yeniden kullanılmayacaktır.
*   Son URL ve tab/session kimliği korunacaktır.
*   CookieManager temizlenmeyecektir.
*   Otomatik recovery aynı sekme için kısa zaman aralığında **en fazla 2 kez** denenecektir.
*   Tekrarlayan crash'te sonsuz döngü yerine kullanıcıya yeniden yükleme seçeneği gösterilecektir.
*   RenderProcessGone, normal navigation/dispose davranışıyla karıştırılmayacaktır.
*   Bu özellik Aşama 1'e eklenmeyecek; lifecycle kararlı hale geldikten sonra ayrı commit ve ayrı test ile uygulanacaktır.

## 10. Performans Ölçümleri (Zorunlu)

Her aşamada veya darboğaz testinde ölçülecekler:
*   WebView oluşturma süresi
*   Ekrandan çıkıp geri dönme süresi
*   WebView'ın yeniden yaratılma sayısı
*   `loadUrl` tekrar sayısı
*   İlk sayfa görünme süresi, `onPageStarted` → `onPageFinished` süresi
*   İlk etkileşime hazır olma süresi
*   Scroll sırasında jank/dropped frame
*   BrowserScreen recomposition sayısı
*   AndroidView factory ve update çağrı sayısı
*   Candidate callback sayısı ve duplicate candidate oranı
*   `shouldInterceptRequest` çağrı sayısı ve ortalama süresi
*   JS injection sayısı
*   RAM, CPU, GC
*   Renderer crash/recovery sayısı

## 11. Aşamalar Arası Geçiş Kuralı

Her aşama şu sırayla tamamlanmadan sonraki aşamaya geçilmez:
1. Dar analiz
2. Değişecek kesin dosyalar
3. Kullanıcı onayı
4. Küçük uygulama
5. Unit/build/lint
6. Commit ve push
7. GitHub Actions sonucu
8. Gerçek cihaz testi
9. Yeni log analizi
10. Regresyon onayı

*(Build'in başarılı olması tek başına aşamayı kapatmaz.)*

## 12. Uygulama Sırası

Performans hedefine ulaşmak için aşağıdaki sıralama KESİN uygulanacaktır:

*   **AŞAMA 1 - WebView Lifecycle:** WebView'ı Dispose/Destroy sarmalından kurtarıp, kalıcı hale getirmek (Çoklu sekme/pool olmadan, Context leak'leri engelleyerek).
*   **AŞAMA 2 - Compose İzolasyonu:** Recomposition sorunlarını (BrowserScreen) granular state ile izole etmek.
*   **AŞAMA 3 - Candidate İzolasyonu:** Aday listesinin ana UI'ı çizdirme problemini bitirmek.
*   **AŞAMA 4 - JS Optimizasyonu:** Ölçümler doğrultusunda JS iyileştirmeleri yapmak.
*   **AŞAMA 5 - Network Optimizasyonu:** Ölçümler kanıtlarsa AdBlock/URI optimizasyonları yapmak.
*   **AŞAMA 6 - Tab Manager:** Çoklu sekme yönetimine geçiş.
*   **AŞAMA 7 - RenderProcessGone:** Crash anında otomatik Recovery sağlanması.
*   **AŞAMA 8 - Yeni Home:** Sekme seçimi/hızlı erişim ekranının tasarlanması.

## 13. Aşama 1 Log Standardı
Geliştirme sırasında kod içine aşağıdaki formata uygun Logger çağrıları yerleştirilecektir:
`WEBVIEW_INSTANCE_CREATED`, `WEBVIEW_INSTANCE_ATTACHED`, `WEBVIEW_INSTANCE_DETACHED`, `WEBVIEW_INSTANCE_REUSED`, `WEBVIEW_INSTANCE_DESTROYED`, `WEBVIEW_LOAD_URL_REQUESTED`, `WEBVIEW_LOAD_URL_SKIPPED`, `WEBVIEW_LIFECYCLE_SUMMARY`.
Her logda mümkünse: instanceId, currentUrl, lifecycleOwner, parent bilgisi, creationReason, detachReason, destroyReason, timestamp, elapsedMs bulunacaktır.
