# 28 — VideoCep Referans Tarayıcıya %95 Davranışsal Yakınlık ve Üretim Stabilizasyon Promptu

## 0. GÖREVİN ÖZÜ

Güncel VideoCep Android/Kotlin projesinin tarayıcı katmanını, referans uygulamanın gözlenen tarayıcı davranışına **tanımlı test matrisi içinde yaklaşık %95 oranında yaklaştır**.

Bu hedef:

- Kaynak kodun yüzde 95 benzemesi,
- Referansın eski sınıflarını kopyalamak,
- Referanstaki güvenlik zayıflıklarını almak,
- Dünyadaki bütün sitelerin kesin açılacağını iddia etmek

anlamına gelmez.

Bu hedef şu ölçülebilir alanlarda davranışsal yakınlık anlamına gelir:

1. Site açılış başarısı
2. İlk dokunmaya tepki
3. Sayfa çizim süresi
4. Beyaz ekran oluşmaması
5. Popup ve yeni pencere çalışması
6. Geri/ileri davranışı
7. Form ve HTTP authentication desteği
8. Hata halinde anlaşılır ekran
9. Renderer çökmesinde otomatik kurtarma
10. Sekme yaşam döngüsü
11. Uzun kullanımda performansın bozulmaması
12. Medya yakalama katmanlarının gezinmeyi yavaşlatmaması
13. Referansın açtığı DRM dışı test sitelerinin VideoCep’te de açılması
14. Çalışan resolver ve indirme motorunun korunması

Görev sonunda “yaklaşık %95” ifadesi yalnızca aşağıda tanımlanan karşılaştırmalı test puanıyla desteklenebilir. Test yapılmadan veya ölçüm sunulmadan bu oran raporlanmayacaktır.

---

# 1. GITHUB VE REPO KURALI

Eski GitHub reposunun Actions/CI limiti dolmuştur ve hedef değildir:

```text
https://github.com/lsdmediainfo-a11y/gelvideocep
```

Eski repoya commit veya push yapma.

Yeni ve tek hedef repo:

```text
https://github.com/gamedevoloperinfo-byte/gelvideocep
```

Remote doğrulaması:

```bash
git remote -v
```

Gerekirse:

```bash
git remote set-url origin https://github.com/gamedevoloperinfo-byte/gelvideocep.git
```

Çalışma dalı:

```bash
git checkout -b browser-reference-95-stabilization
```

Dal zaten varsa kullan.

Yasaklar:

- `git reset --hard`
- Kullanıcının yerel değişikliklerini silmek
- Zorla push
- Eski repoya push
- Ana dalda test edilmemiş büyük değişiklik
- CI testini kapatarak yeşile çevirmek
- Hataları `try/catch` ile sessizce yutmak
- Güvenlik kontrollerini global kapatmak
- Referansın decompile kodunu doğrudan kopyalamak

---

# 2. ÖN KOŞUL VE BELGE SIRASI

Bu çalışma başlamadan önce:

- `23.md`
- `24.md`
- `25.md`
- `27.md`

okunmalıdır.

`27.md` tamamlanmamışsa, 28’in değişiklikleri 27 ile çakıştırılmayacaktır. Önce 27’deki Facebook FAB ve profil/recovery entegrasyon eksikleri giderilecek veya açık bir bağımlılık raporu oluşturulacaktır.

`28.md`, 27’nin yerine geçmez. Şu ek alanları tamamlar:

- Referansla sistematik tarayıcı karşılaştırması
- Browser Safe Baseline
- Katman izolasyon sistemi
- Ana frame hata UI’ı
- SSL ve HTTP hata UI’ı
- HTTP auth ve form resubmission
- WebView prewarm
- Probe/adblock performans bütçesi
- Otomatik site uyumluluk öğrenimi
- Loading ve visual readiness yönetimi
- Tarayıcı sağlık izleme
- Karşılaştırmalı %95 puanlama

---

# 3. DEĞİŞMEZ KORUMA ALANI

Aşağıdaki sistemleri gerekmedikçe değiştirme:

- `UniversalMediaResolver`
- `NetworkMediaResolver`
- `HlsManifestParser`
- `DashManifestParser`
- `CandidateStore`
- `MediaCandidateFilter`
- `DownloadEnqueuer`
- `VideoDownloadWorker`
- FFmpeg ve medya birleştirme
- Pause/resume/retry/cancel
- DRM reddetme
- Header/cookie aktarımı
- Instagram üretim resolver çalışması
- Facebook per-video context çalışması
- Library
- Downloads
- Settings
- Play Store güvenlik ve gizlilik kuralları

Tarayıcı stabilizasyonu sırasında resolver veya downloader değişikliği zorunlu olursa:

1. Kök neden kanıtlanacak.
2. Ayrı commit yapılacak.
3. Minimum satır değişecek.
4. Regresyon testi eklenecek.
5. Değişiklik tarayıcı dışı sitelerde test edilecek.

---

# 4. ALT AJAN MİMARİSİ

Bu görevi:

```text
1 ana orkestratör + 7 uzman alt ajan
```

olarak yürüt.

Yedi alt ajandan fazlasını aynı anda üretim koduna sokma. Aynı dosyayı iki ajan eşzamanlı değiştirmemelidir.

## Ana Orkestratör

Sorumlulukları:

- Bütün belgeleri okumak
- Ön denetim raporunu birleştirmek
- Dosya sahipliği tablosunu kilitlemek
- Ajanların commitlerini incelemek
- Çakışmaları çözmek
- Entegrasyon testlerini çalıştırmak
- Karşılaştırmalı puanı hesaplamak
- Yeni repoya push yapmak
- GitHub Actions’ı takip etmek
- Kanıt olmadan tamamlandı dememek

Ana ajan büyük dosyaları doğrudan yeniden yazmamalı. Önceliği koordinasyon, review ve son entegrasyondur.

---

## Alt Ajan 1 — Referans ve Güncel Tarayıcı Denetimi

**Sadece analiz yapar. Üretim kodu değiştirmez.**

İnceleyeceği alanlar:

- Referans `LightningView`
- Referans `LightningWebClient`
- Referans `LightningChromeClient`
- Referans loading/error ekranları
- Referans HTTP/cleartext davranışı
- Referans popup ve intent davranışı
- Güncel VideoCep WebView oluşturma akışı
- Profil sistemleri
- Recovery
- Adblock
- JS capture
- Service Worker
- Probe
- Compose lifecycle
- Error handling

Çıktı:

```text
REFERANS DAVRANIŞ:
VİDEOCEP DAVRANIŞ:
FARK:
ETKİ:
İLGİLİ DOSYALAR:
ÖNERİLEN DÜZELTME:
RİSK:
TEST:
```

Referansta davranış kesin olarak okunamıyorsa tahmin yapma; “gözlenen davranış” ve “kaynakla doğrulanan davranış” ayrımını yaz.

---

## Alt Ajan 2 — WebView Çekirdeği, Ayarlar ve Prewarm

Dosya sahipliği:

- WebView factory
- WebView settings factory
- BrowserWebViewHost
- Prewarm sınıfı
- Canonical profile uygulaması

Görevleri:

- Tek WebView settings kaynağı
- Gerçek varsayılan User-Agent
- Profil bazlı settings
- WebView prewarm
- Cookie ve storage başlangıcı
- Safe Browsing
- Hardware acceleration kontrolü
- Renderer priority policy
- İlk açılış gecikmesini azaltma

Bu ajan recovery veya error UI dosyalarını değiştirmeyecek.

---

## Alt Ajan 3 — Navigasyon, Popup, Form ve Kimlik Doğrulama

Dosya sahipliği:

- `MediaWebViewClient`
- Navigation handler
- External scheme handler
- Popup handler
- HTTP auth handler
- Form resubmission handler

Görevleri:

- `shouldOverrideUrlLoading`
- Main-frame/subresource ayrımı
- Popup/new window
- `intent://`
- `mailto:`
- `tel:`
- `sms:`
- `market:`
- `tg:`
- `whatsapp:`
- HTTP authentication dialogu
- Form resubmission
- Redirect loop kontrolü
- Download navigation ayrımı

Bu ajan blank recovery state machine veya JS capture dosyasına dokunmayacak.

---

## Alt Ajan 4 — Hata UI, Beyaz Ekran ve Renderer Recovery

Dosya sahipliği:

- Blank page detector
- Browser recovery controller
- Renderer recovery
- Main-frame error state
- SSL error UI
- HTTP error UI
- Loading/visual readiness UI
- Hard recovery snapshot restore

Görevleri:

- Navigation bazlı recovery state
- Dinamik sayfalar için doğru bekleme
- Soft reload
- Profil recovery
- Hard recreation
- History/scroll restore
- DNS/timeout/HTTP/SSL hata ekranı
- Sonsuz döngü koruması
- Kullanıcıya retry/open externally/back seçenekleri

Bu ajan WebView settings’in canonical modelini değiştirmeyecek.

---

## Alt Ajan 5 — Capture, Probe, Service Worker ve Adblock İzolasyonu

Dosya sahipliği:

- `media_capture.js`
- Passive response probe
- Service Worker capture
- Adblock request policy
- Capture feature flags
- Per-site layer configuration

Görevleri:

- Safe Baseline katman kapatma
- Capture PASSIVE/ACTIVE
- Probe bütçesi
- Service Worker doğru sekme yönlendirmesi
- Adblock fail-open
- Kaynak türüne uygun blok cevabı
- Site bazlı otomatik compatibility
- Ana thread yükünü azaltma

Bu ajan Facebook context tarafında 27’de yapılan davranışları bozmayacaktır.

---

## Alt Ajan 6 — Sekmeler, Compose ve Yaşam Döngüsü

Dosya sahipliği:

- BrowserViewModel
- BrowserSession
- BrowserScreen’in WebView host bağlantıları
- Sekme repository/state
- Save/restore
- Pause/resume/release

Görevleri:

- WebView’i recomposition’dan ayırma
- İlk ve sonraki sekmelerin aynı davranması
- Arka plan/geri dönüş
- Süreç ölümü sonrası state
- Sekme kapatma cleanup
- Aktif olmayan sekmede ağır katmanları durdurma
- WebView parent/destroy güvenliği

Bu ajan resolver veya downloader koduna dokunmayacak.

---

## Alt Ajan 7 — Test, Ölçüm, CI ve Karşılaştırmalı Puan

Sorumlulukları:

- Unit test
- Instrumentation test
- JS test
- Macrobenchmark
- Baseline Profile testi
- 30 dakikalık soak senaryosu
- Site matrisi
- Referans/VideoCep puan tablosu
- Gradle/lint/debug/release/AAB
- GitHub Actions

Üretim kodunda yalnızca test edilebilirlik için minimal interface/clock abstraction değişikliği yapabilir. Büyük üretim değişikliği yapmaz.

---

# 5. AJAN ÇALIŞMA SIRASI

Hepsini aynı anda başlatma.

```text
1. Alt Ajan 1 — Denetim
2. Ana ajan — Dosya sahipliğini kilitle
3. Alt Ajan 2 + Alt Ajan 3 — Paralel
4. Alt Ajan 4 — 2 ve 3’ün API’leri sabitlenince
5. Alt Ajan 5 — Safe Baseline ve katman izolasyonu
6. Alt Ajan 6 — Çekirdek ve recovery stabil olduktan sonra
7. Alt Ajan 7 — Her aşamada test, finalde tam regresyon
8. Ana ajan — Entegrasyon, push ve Actions
```

Aynı dosyayı değiştirme ihtiyacı varsa ajanlar doğrudan merge etmez; ana ajan interface sınırı belirler.

---

# 6. REFERANSA YAKINLIK PUANLAMASI

“%95” aşağıdaki ağırlıklı puanla ölçülecektir.

## Puan kategorileri

| Kategori | Ağırlık |
|---|---:|
| Site açılış başarısı | 25 |
| Beyaz ekran ve hata kurtarma | 15 |
| Dokunma/navigasyon tepkisi | 15 |
| Popup/yeni pencere/form/auth | 10 |
| Sekme ve lifecycle | 10 |
| Uzun kullanım performansı | 10 |
| Renderer ve süreç kurtarma | 5 |
| Medya yakalama regresyonsuzluğu | 5 |
| Güvenlik ve hata açıklığı | 5 |

Toplam: 100

## Başarı kuralı

```text
VideoCep puanı / Referans puanı × 100
```

Test matrisinde en az `%95` davranışsal yakınlık hedeflenir.

Ancak:

- Referans güvenli olmayan SSL’i sessiz geçiyorsa VideoCep bunu kopyalamaz.
- Referans bütün cleartext’i global açıyorsa VideoCep kontrollü politika kullanır.
- Güvenlik nedeniyle kasıtlı farklılıklar puan cezası olarak değerlendirilmez; kullanıcıya işlevsel ve anlaşılır alternatif sağlanmalıdır.

---

# 7. AŞAMA 0 — KARŞILAŞTIRMALI BASELINE

Kod değiştirmeden önce aynı cihaz veya aynı emulator image üzerinde referans ve VideoCep ölçülmelidir.

## Kaydedilecek bilgiler

- Android sürümü
- Android System WebView paket adı
- WebView sürümü
- Cihaz modeli
- RAM
- Ağ türü
- Test zamanı
- Uygulama sürümü
- User-Agent
- Profil
- Capture katmanları

## Ölçümler

- WebView ilk oluşturma süresi
- URL gönderme → `onPageStarted`
- `onPageStarted` → first visual
- `onPageStarted` → interactive
- `onPageFinished`
- İlk dokunma → navigation
- Geri/ileri süresi
- Popup açılma süresi
- Beyaz ekran sayısı
- Recovery sayısı
- Renderer crash
- Main-frame error
- Probe sayısı
- JS long task
- Aktif observer/context sayısı
- Bellek artışı

## Test tekrar sayısı

Her kritik site:

```text
en az 10 soğuk açılış
en az 10 sıcak açılış
```

Uzun kullanım:

```text
30 dakika
```

Baseline raporu olmadan “iyileşti” denmeyecektir.

---

# 8. BROWSER SAFE BASELINE MODU

En önemli yeni özelliklerden biri budur.

## Amaç

Sorunlu sitenin WebView motorundan mı yoksa VideoCep katmanlarından mı bozulduğunu kesin ayırmak.

## SAFE_BASELINE profili

Bu profil debug sürümünde ve kullanıcıya sunulan güvenli kurtarma seçeneğinde kullanılabilir.

Ayarlar:

```text
Gerçek varsayılan mobil User-Agent
JavaScript açık
DOM Storage açık
Database açık
Third-party cookie açık
Normal WebView navigation
Adblock kapalı
DOM media capture kapalı
Fetch/XHR hook kapalı
Service Worker capture kapalı
Passive response probe kapalı
Blank visual auto-recovery kapalı
Desktop fallback kapalı
Mixed content varsayılan güvenli mod
Resolver müdahalesi kapalı
```

Bu profil normal tarayıcı işlevini ölçer.

## Katman bisect modu

Katmanlar sırayla açılabilir:

```text
0. SAFE_BASELINE
1. + Adblock
2. + Hafif JS capture
3. + Network capture
4. + Passive probe
5. + Service Worker
6. + Blank recovery
```

Bir site hangi katmanda bozuluyorsa kök neden kaydedilir.

## Üretim davranışı

Kullanıcı beyaz ekran/hata yaşadığında:

```text
“Güvenli tarayıcı modunda tekrar dene”
```

seçeneği sunulabilir.

Safe mode başarılı olursa host için geçici compatibility profili oluşturulur.

---

# 9. CANONICAL WEBVIEW ÇEKİRDEĞİ

## Tek factory

Tüm ana, popup ve recovery WebView’leri aynı factory üzerinden oluşturulmalıdır:

```kotlin
interface BrowserWebViewFactory {
    fun create(
        context: Context,
        sessionId: String,
        profile: BrowserCompatibilityProfile,
        purpose: WebViewPurpose
    ): WebView
}
```

`WebViewPurpose`:

```text
MAIN_TAB
POPUP_HANDOFF
LOGIN_FLOW
RECOVERY
PREWARM
```

Her yerde doğrudan `WebView(context)` oluşturma yasaklanmalıdır.

## Tek settings uygulayıcısı

```kotlin
interface BrowserWebViewSettingsApplier {
    fun apply(
        webView: WebView,
        profile: BrowserCompatibilityProfile,
        purpose: WebViewPurpose
    )
}
```

Aşağıdaki ayarlar tek noktadan uygulanır:

- JavaScript
- DOM storage
- Database
- Cache mode
- User-Agent
- Wide viewport
- Overview
- Zoom
- Multiple windows
- JS popup
- Media gesture
- Mixed content
- Safe Browsing
- Text zoom
- Form data
- Geolocation
- File access
- Content access
- Third-party cookie
- Renderer priority

Çelişen ayarların başka dosyada tekrar uygulanması engellenmelidir.

---

# 10. WEBVIEW PREWARM

Referans ilk açılışta daha hızlı hissediyorsa WebView provider hazırlığı etkili olabilir.

Gizli veya reflection tabanlı `WebViewFactory.getProvider()` kopyalanmayacak.

## Güvenli prewarm

Application veya tarayıcıya girişten hemen önce:

1. UI thread’de küçük bir WebView oluştur.
2. Normal desteklenen API’lerle settings’e eriş.
3. `about:blank` yükle.
4. CookieManager ve WebStorage init et.
5. Kısa süre sonra parent’sız WebView’i güvenli şekilde destroy et.
6. Uygulama yaşamında yalnızca bir kez çalıştır.

Örnek interface:

```kotlin
interface WebViewPrewarmer {
    fun prewarm(context: Context)
}
```

Kurallar:

- Activity context leak etme.
- Application context ile WebView uyumluluğunu cihazlarda test et.
- Desteklenmeyen cihazda no-op.
- Ana thread’i uzun süre bloklama.
- Startup süresini kötüleştiriyorsa lazy prewarm kullan.
- WebView data directory suffix çoklu süreç varsa baştan ayarlanmalıdır.

Ölçüm olmadan prewarm başarı sayılmaz.

---

# 11. USER-AGENT VE PROFİL SİSTEMİ

Tek canonical `BrowserCompatibilityProfile` kullanılmalıdır.

## Profiller

```text
DEFAULT_MOBILE
LIGHTWEIGHT
SOCIAL_MEDIA
DESKTOP_COMPATIBILITY
LEGACY_MEDIA
SAFE_RECOVERY
SAFE_BASELINE
```

## UA kuralları

- Mobilde gerçek `WebSettings.getDefaultUserAgent(context)`
- Sadece `DESKTOP_COMPATIBILITY` desktop UA
- Chrome sürümü gerçek UA’dan türetilir
- Sabit Chrome 124/Android 10 yasak
- Facebook başlangıçta `SOCIAL_MEDIA`
- Google ağır sayfalarda `LIGHTWEIGHT`
- SAFE_RECOVERY desktop değildir
- SAFE_BASELINE desktop değildir

## Profil seçme önceliği

1. Kullanıcının manuel seçimi
2. Host için son başarılı profil
3. Site registry
4. Default mobile
5. Recovery state machine fallback

Profil değişimi navigation ID’ye bağlı olmalıdır.

---

# 12. LOADING VE VISUAL READINESS

`onPageFinished`, sayfanın kullanıcıya hazır olduğu anlamına gelmez.

## Yeni state

```kotlin
sealed interface BrowserLoadState {
    data object Idle
    data class Loading(val progress: Int)
    data object WaitingForVisualCommit
    data object Interactive
    data class Failed(val error: BrowserFailure)
    data class Recovering(val step: RecoveryStep)
}
```

## Kullanılacak sinyaller

- `onPageStarted`
- `onPageCommitVisible`
- `onPageFinished`
- Progress
- `postVisualStateCallback`
- `document.readyState`
- Body/DOM varlığı
- Görünür metin
- Sayfa yüksekliği
- Paint timing
- Kullanıcı etkileşimi
- Redirect devam ediyor mu?
- Challenge/login sayfası mı?

Loading overlay sayfayı gereksiz kapatmamalıdır. İlk visual commit sonrası kullanıcı içeriği görmelidir.

---

# 13. BEYAZ EKRAN ALGILAMA

Sadece screenshot piksel oranı kullanılmayacaktır.

## Blank doğrulama

Bir sayfa ancak çoklu kanıtla blank sayılır:

```text
Ana frame hata yok
+
progress yüksek
+
visual commit gelmemiş veya içerik çizilmemiş
+
DOM/metin yüksekliği çok düşük
+
redirect durmuş
+
challenge/loading sayfası değil
+
iki ayrı zamanda görsel blank
```

## Site bazlı bekleme

- Normal sayfa: kısa
- Social media: daha uzun
- Cloudflare/challenge: çok daha uzun
- SPA: DOM stabilitesini bekle
- SAFE_BASELINE: otomatik blank recovery yok

`blankDetectionDelayMs` gerçek scheduler’a bağlanmalıdır; modelde yazılı kalmamalıdır.

---

# 14. RECOVERY DURUM MAKİNESİ

```text
LOADING
→ VISUAL_WAIT
→ VERIFYING
→ SOFT_VISUAL_REFRESH
→ SAME_PROFILE_RELOAD
→ COMPATIBILITY_PROFILE
→ SAFE_RECOVERY
→ HARD_RECREATE
→ USER_ACTION_REQUIRED
```

## Seviye sırası

1. Bekle
2. `postVisualStateCallback`
3. `invalidate/requestLayout`
4. Aynı WebView’de reload
5. Site profile değiştir
6. SAFE_RECOVERY
7. Hard recreate
8. Hata ekranı

## Limitler

Navigation başına:

```text
soft visual: 1
reload: 1
profile switch: 1
safe recovery: 1
hard recreate: 1
```

Yeni navigation bu sayaçları sıfırlar. Aynı recovery redirect’i yanlışlıkla yeni navigation sayılarak sonsuz döngü oluşturamaz.

---

# 15. HARD RECOVERY STATE RESTORE

Hard recovery öncesi:

```kotlin
data class BrowserRecoverySnapshot(
    val navigationId: Long,
    val url: String,
    val webViewState: Bundle?,
    val scrollX: Int,
    val scrollY: Int,
    val profileId: String,
    val title: String?,
    val capturedAt: Long
)
```

## Restore

1. Yeni WebView canonical factory ile oluşturulur.
2. Aynı profil uygulanır.
3. Client ve bridge bağlanır.
4. `restoreState(bundle)` denenir.
5. Başarısızsa URL yüklenir.
6. Visual commit sonrası scroll uygulanır.
7. Snapshot yalnızca bir kez consume edilir.
8. Başarılı restore sonrası recovery state tamamlanır.

Şifre/form verisi ayrıca okunmaz veya loglanmaz.

---

# 16. ANA FRAME HATA UI’I

Referansın önemli avantajı boş ekran yerine hata göstermesidir.

## BrowserFailure

```kotlin
sealed interface BrowserFailure {
    data object NoNetwork
    data object DnsFailure
    data object Timeout
    data object ConnectionReset
    data class HttpError(val code: Int)
    data class SslError(val primaryError: Int)
    data object UnsafeRedirect
    data object UnsupportedScheme
    data object RendererCrashed
    data object TooManyRedirects
    data object CleartextBlocked
    data object MixedContentBlocked
    data object SiteBlockedWebView
    data object Unknown
}
```

## Hata ekranı

Kullanıcıya:

- Sorunun anlaşılır adı
- Host
- Yeniden dene
- Safe mode’da dene
- Harici tarayıcıda aç
- Geri dön
- Teknik ayrıntıyı kopyala, ancak gizli verisiz

sunulmalıdır.

Ana frame hataları UI’a gider. Alt kaynak hataları sayfayı kapatmaz.

---

# 17. SSL HATALARI

Otomatik `proceed()` yapılmaz.

Akış:

```text
SSL hata
→ handler.cancel()
→ BrowserFailure.SslError
→ güvenli hata ekranı
```

Kullanıcıya risk açıklanır. Play Store üretim sürümünde sessiz sertifika atlama yapılmaz.

Debug test menüsünde bile trust-all yapı eklenmez.

---

# 18. HTTP VE CLEARTEXT

Referans global cleartext açıyor olabilir. VideoCep bunu doğrudan kopyalamaz.

## HTTPS-first

`http://` URL:

1. HTTPS eşdeğeri denenir.
2. Başarılıysa HTTPS kullanılır.
3. Başarısızsa policy kontrol edilir.
4. Kullanıcıya güvenli olmayan bağlantı bilgisi gösterilir.
5. İzin verilen legacy profile ile devam edilir.

## Uygulama seçenekleri

Android network security config statik olduğu için “bilinmeyen her HTTP hostunu çalışma anında izinli yapma” mümkün değildir. Bu nedenle gerçek kod ve Play Store hedefi dikkate alınarak aşağıdaki seçeneklerden biri seçilir:

- Kontrollü global cleartext + uygulama içi HTTPS-first ve uyarı
- Bilinen domain istisnaları
- Harici tarayıcı fallback

Karar teknik raporda gerekçelendirilmelidir.

Kullanıcıya beyaz ekran gösterilmemelidir; cleartext engelliyse açık hata gösterilir.

---

# 19. MIXED CONTENT

Global `ALWAYS_ALLOW` varsayılan yapılmayacaktır.

Profil sırası:

```text
DEFAULT → COMPATIBILITY_MODE
LEGACY_MEDIA → gerektiğinde ALWAYS_ALLOW
SAFE_BASELINE → güvenli varsayılan
```

Player mixed-content nedeniyle çalışmıyorsa:

- Host için uyumluluk profili öner
- Güvensiz içerik göstergesi göster
- Global ayarı değiştirme

---

# 20. NAVİGASYON VE ÖZEL ŞEMALAR

Desteklenecek:

- `http`
- `https`
- `intent`
- `mailto`
- `tel`
- `sms`
- `market`
- `tg`
- `whatsapp`

Kurallar:

- Harici intent yalnızca kullanıcı gesture ile
- `intent://` fallback URL
- Uygulama yoksa crash yok
- Bilinmeyen scheme hata UI
- `javascript:`, `data:`, `file:` gibi riskli navigation policy
- Redirect loop sayacı
- Main-frame/subresource ayrımı

---

# 21. POPUP VE YENİ PENCERE

Popup WebView canonical factory’den oluşturulur.

Aynı ayarlar:

- UA
- Cookie
- Third-party cookie
- Mixed content
- JS popup
- DOM storage
- Media gesture
- Site profile

`about:blank` hemen kapatılmaz.

## Popup sınıflandırması

```text
Kullanıcı gesture + normal URL → yeni sekme
Player popup → aynı veya yeni sekme, site politikasına göre
Kesin reklam popup → engelle
Belirsiz popup → fail-open veya kullanıcı onayı
```

`onCloseWindow` cleanup zorunlu.

---

# 22. HTTP AUTHENTICATION

`onReceivedHttpAuthRequest` gerçek kullanıcı UI’ı ile desteklenmelidir.

- Host ve realm göster
- Kullanıcı adı/şifre alanı
- Kaydetme varsayılan kapalı
- Şifre loglanmaz
- İptal seçeneği
- Aynı challenge sonsuz gösterilmez
- WebView credential storage policy açıkça belirlenir

Bu sistem Instagram veya site şifresi yakalamak için kullanılmaz; yalnızca standart HTTP Basic/Digest auth içindir.

---

# 23. FORM RESUBMISSION

`onFormResubmission`:

- Kullanıcıya “Form verilerini tekrar gönder?” sorusu
- Yeniden gönder
- İptal
- Otomatik resubmit yok
- Çift satın alma/işlem riskini önleme
- Dialog navigation değişince kapanır

---

# 24. ADBLOCK STABİLİZASYONU

## Main-frame

Belirsiz main-frame asla reklam listesiyle bloklanmaz.

## Alt kaynak

Kaynak türüne göre yanıt:

- Script → boş JavaScript
- CSS → boş CSS
- Görsel → uygun boş response
- XHR → güvenli boş response
- Media → yalnızca kesin reklam
- Manifest/token/player → fail-open

## Otomatik compatibility

Bir host:

```text
Adblock açık → blank
Safe baseline → başarılı
```

ise geçici olarak:

```text
ADBLOCK_COMPATIBILITY
```

profiline alınır.

Kullanıcı ayarlardan host istisnasını görebilir ve silebilir.

---

# 25. PASSIVE RESPONSE PROBE BÜTÇESİ

Mevcut değer 120 gibi yüksekse düşürülmelidir.

## Güçlü sinyal filtreleri

Probe yalnızca:

- URL uzantısı medya sinyali
- MIME medya sinyali
- Manifest anahtar kelimesi
- Range/Content-Length sinyali
- Player/network context
- Resolver kuralı

varsa çalışır.

## Bütçe

Örnek başlangıç:

```text
MAX_PROBES_PER_PAGE = 15
MAX_CONCURRENT_PROBES = 2
MAX_PROBE_BODY_BYTES = sınırlı
PROBE_TIMEOUT = kısa
```

Gerçek değer ölçümle ayarlanır.

Ana thread’de probe yok.

Site gezinmesi probe nedeniyle bekletilmez.

---

# 26. MEDIA CAPTURE KATMANLARI

Katmanlar feature flag ile ayrı açılıp kapanabilmelidir:

```text
NETWORK_INTERCEPT
JS_MEDIA_DOM
FETCH_XHR
PASSIVE_PROBE
SERVICE_WORKER
FACEBOOK_CONTEXT
```

## Varsayılan

- Generic siteler: hafif
- Social: site profiline göre
- Google: LIGHTWEIGHT
- Safe baseline: hepsi kapalı
- Kullanıcı indirme istediğinde ACTIVE capture

## JS performansı

- `querySelectorAll("*")` yok
- Periyodik full scan yok
- Mutation addedNodes
- WeakSet dedupe
- Observer cleanup
- Response boyut sınırı
- Recursive parse sınırı
- Release telemetri kapalı

---

# 27. SERVICE WORKER

Yönlendirme:

1. Exact browser session
2. Exact media context/request group
3. Exact referer
4. Site family + last active
5. Tek açık sekme
6. Belirsizse yayınlama

İki aynı host sekmesine broadcast yok.

Sekme release:

```kotlin
ServiceWorkerMediaCapture.unregister(sessionId)
```

zorunlu.

Safe baseline’da Service Worker capture kapalı.

---

# 28. SEKME VE COMPOSE YAŞAM DÖNGÜSÜ

## WebView sahipliği

WebView, Compose recomposition tarafından yeniden oluşturulmamalıdır.

`BrowserWebViewHost` veya eşdeğer session host sahip olmalıdır.

## Recomposition

Şunlar tekrar tekrar yapılmamalı:

- Client set
- JS bridge remove/add
- UA değişimi
- Cookie ayarı
- URL reload

## Sekme state

- URL
- Title
- History bundle
- Scroll
- Profile
- Load state
- Recovery state
- Last interaction
- Capture layer state

## Aktif olmayan sekmeler

- `onPause`
- Ağır capture pause
- Video timer pause
- Gereksiz observer azaltma

Global `pauseTimers()` dikkatli kullanılmalıdır.

## Release

- stopLoading
- bridge remove
- Service Worker unregister
- client null
- parent detach
- destroy
- registry cleanup
- context cleanup

---

# 29. RENDERER PROCESS RECOVERY

`onRenderProcessGone`:

1. `true` döndürerek app crash engelle
2. Bozuk WebView’i reuse etme
3. Snapshot al
4. Parent’tan ayır
5. Destroy
6. Yeni WebView
7. State restore
8. En fazla iki otomatik deneme
9. Tekrarda SAFE_RECOVERY
10. Kullanıcıya hata ekranı

Renderer crash sayısı host ve session bazında izlenir.

---

# 30. SITE COMPATIBILITY LEARNING

Uygulama yalnızca cihazda şu bilgiyi tutabilir:

```kotlin
data class SiteCompatibilityRecord(
    val host: String,
    val lastSuccessfulProfile: String,
    val disabledLayers: Set<String>,
    val lastFailure: String?,
    val updatedAt: Long
)
```

Saklanmayacak:

- Tam URL path/query
- Cookie
- Token
- Kullanıcı form verisi

## Otomatik karar

Örnek:

```text
Default başarısız
Safe baseline başarılı
→ Katman bisect
→ Adblock açılınca bozuk
→ Host adblock compatibility
```

Kayıt TTL ile yenilenir. Kullanıcı ayarlardan sıfırlayabilir.

---

# 31. LOADING VE HATA ARAYÜZÜ

Referansa yakın algılanan stabilite için kullanıcı boş ekran görmemelidir.

## Loading

- İnce progress bar
- Sayfa içeriğini gereksiz kapatmayan overlay
- Uzun sürerse “yükleniyor”
- Challenge ise uygun bilgi

## Hata

- İkon
- Kısa açıklama
- Host
- Retry
- Safe mode
- External browser
- Back

Teknik mesaj kullanıcı dostu olmalı.

---

# 32. DIAGNOSTICS

Debug raporu:

- WebView version
- Profile
- UA mode
- Navigation ID
- Load state
- Recovery step
- Main-frame error
- SSL status
- Capture layers
- Probe count
- Blocked resource count
- Visual readiness
- Renderer crash
- Active tab
- Memory estimate

Maskelenecek:

- Cookie
- Authorization
- CSRF
- Query token
- Signed URL
- Form/şifre

Kullanıcı tarafından dışa aktarılabilen teşhis raporu kişisel/gizli veri içermemelidir.

---

# 33. TEST SİTE MATRİSİ

Gerçek ve yasal olarak test edilebilen URL’ler seç. DRM aşma testi yapma.

Kategoriler:

1. Google normal arama
2. Google Görseller
3. Google Kısa videolar
4. Facebook ana feed
5. Facebook Reels
6. Instagram public sayfa
7. X/Twitter
8. Vimeo
9. Dailymotion
10. Reddit
11. Popup player sitesi
12. HLS sitesi
13. DASH sitesi
14. Cloudflare challenge kullanan site
15. HTTP site
16. Mixed-content site
17. HTTP Basic Auth test server
18. Form POST resubmission test sayfası
19. SSL hata test sayfası
20. DNS/timeout test sayfası

Canlı üçüncü taraf site değişiklikleri CI’yı kırmamalıdır. CI için yerel fixture/test server kullan.

---

# 34. ZORUNLU OTOMATİK TESTLER

## Unit

- Profil seçimi
- Yalnız desktop profil UA
- Safe baseline katmanları
- Recovery limit
- Navigation reset
- HTTP error mapping
- SSL error mapping
- External scheme
- Redirect loop
- Adblock main-frame fail-open
- Probe budget
- Compatibility learning
- Snapshot consume
- Service Worker tab routing

## Instrumentation

- First visual
- Popup/new tab
- Form resubmission
- HTTP auth
- Main-frame 404 UI
- SSL error UI
- Safe mode retry
- Renderer process recovery
- Scroll restore
- Tab pause/resume
- Process recreation restore

## JS

- Mutation observer
- No full DOM scan
- Fetch filter
- Response size limit
- Cleanup
- Active/passive capture

---

# 35. PERFORMANS TESTLERİ

## Macrobenchmark

Akışlar:

- Cold app start
- Browser first open
- Warm browser open
- URL navigation
- Tab switch
- Back/forward
- Popup
- Error recovery

Ölç:

- Startup
- Frame timing
- Jank
- Time to first frame
- Time to interactive

## Soak

30 dakika:

- Facebook/Reels veya fixture feed
- 100+ video node
- 10 sekme aç/kapat
- Arka plan/geri dönüş
- Ağ değişimi

Kontrol:

- Bellek sınırsız artmıyor
- Observer/context leak yok
- FAB gecikmesi artmıyor
- Renderer crash yok veya kurtarılıyor
- Dokunma gecikmesi büyümüyor

---

# 36. REFERANS KARŞILAŞTIRMA TABLOSU

Her test için:

```text
TEST:
REFERANS BAŞARI:
VİDEOCEP ÖNCE:
VİDEOCEP SONRA:
REFERANS SÜRE:
VİDEOCEP SÜRE:
BEYAZ EKRAN:
RECOVERY:
KULLANICI ADIMI:
NOT:
PUAN:
```

%95 raporu bu tablodan hesaplanacaktır.

---

# 37. COMMIT PLANI

```text
01-browser-reference-behavior-audit
02-browser-safe-baseline-mode
03-browser-canonical-webview-factory
04-browser-supported-webview-prewarm
05-browser-unified-profile-settings
06-browser-loading-visual-readiness
07-browser-navigation-scoped-blank-recovery
08-browser-hard-recovery-state-restore
09-browser-mainframe-error-ui
10-browser-ssl-cleartext-mixedcontent-ui
11-browser-popup-external-navigation
12-browser-http-auth-form-resubmission
13-browser-adblock-compatibility-mode
14-browser-passive-probe-budget
15-browser-capture-layer-feature-flags
16-browser-serviceworker-session-routing
17-browser-tab-compose-lifecycle
18-browser-site-compatibility-learning
19-browser-diagnostics-and-leak-counters
20-browser-reference-comparison-tests
21-browser-macrobenchmark-baseline-profile
22-browser-final-regression-and-release
```

Her commit sonrası:

```bash
./gradlew test
./gradlew lint
./gradlew assembleDebug
```

Son aşamalarda:

```bash
./gradlew assembleRelease
./gradlew bundleRelease
```

Gerçek modül görevlerini doğrula.

Derlenmeyen commit push edilmez.

---

# 38. GITHUB ACTIONS

Push:

```bash
git push -u origin browser-reference-95-stabilization
```

Sonraki pushlar:

```bash
git push origin browser-reference-95-stabilization
```

Actions başarısızsa:

- Logu aç
- Kök nedeni düzelt
- Testi kapatma
- Dependency’yi rastgele yükseltme
- CI yeşil olmadan tamamlandı deme

---

# 39. AJAN DOSYA SAHİPLİĞİ TABLOSU

Ana ajan çalışmaya başlamadan tablo oluşturmalıdır:

```text
DOSYA:
ASIL SAHİP AJAN:
OKUYABİLEN AJANLAR:
DEĞİŞTİREBİLEN TEK AJAN:
BAĞIMLI INTERFACE:
COMMIT:
```

Bir dosyada ikinci ajanın değişiklik ihtiyacı varsa:

1. Ana ajana bildirir.
2. Interface kararı verilir.
3. Dosya sahibi uygular.
4. İkinci ajan doğrudan dosyayı değiştirmez.

---

# 40. RAPOR ŞABLONU

Her aşama:

```text
AŞAMA:
AJAN:
KÖK NEDEN:
REFERANS DAVRANIŞ:
ESKİ VİDEOCEP DAVRANIŞ:
YENİ DAVRANIŞ:
DEĞİŞEN DOSYALAR:
ÇAĞRI ZİNCİRİ:
EKLENEN TESTLER:
PERFORMANS ÖNCESİ:
PERFORMANS SONRASI:
UNIT:
INSTRUMENTATION:
LINT:
DEBUG BUILD:
RELEASE BUILD:
COMMIT:
PUSH:
ACTIONS:
KALAN RİSK:
```

Final:

```text
REFERANS PUANI:
VİDEOCEP ÖNCE PUANI:
VİDEOCEP SONRA PUANI:
DAVRANIŞSAL YAKINLIK YÜZDESİ:
BAŞARILI TESTLER:
BAŞARISIZ TESTLER:
GÜVENLİK NEDENİYLE BİLİNÇLİ FARKLAR:
AÇIK KALAN SİTE SINIRLAMALARI:
```

---

# 41. KESİN TAMAMLAMA KRİTERLERİ

Görev ancak aşağıdakilerin tamamı sağlandığında tamamlanmıştır:

1. Tek canonical WebView factory var.
2. Tek canonical profile sistemi var.
3. Tüm WebView settings aynı uygulayıcıdan geçiyor.
4. Gerçek varsayılan UA kullanılıyor.
5. Yalnız desktop profili desktop UA kullanıyor.
6. Safe baseline modu çalışıyor.
7. Katman bisect ile siteyi bozan katman bulunabiliyor.
8. WebView prewarm ölçümle doğrulanmış veya faydasızsa gerekçeyle kapatılmış.
9. Loading/visual readiness `onPageFinished`e tek başına bağlı değil.
10. Blank detection çoklu kanıt kullanıyor.
11. Recovery navigation bazlı ve döngü korumalı.
12. Hard recovery history/scroll/state restore ediyor.
13. Ana frame HTTP/DNS/timeout hataları beyaz ekran bırakmıyor.
14. SSL hatası açık hata UI gösteriyor.
15. HTTP/cleartext bloklandığında açık hata/fallback var.
16. Popup ve yeni sekme referansa yakın çalışıyor.
17. Intent/mail/tel/sms/market/tg/whatsapp güvenli çalışıyor.
18. HTTP auth destekleniyor.
19. Form resubmission kullanıcı onaylı.
20. Main-frame adblock fail-open.
21. Adblock site bazlı compatibility destekliyor.
22. Probe bütçesi sınırlı.
23. Capture katmanları ayrı açılıp kapanabiliyor.
24. Service Worker doğru sekmeye gidiyor.
25. Sekme lifecycle Compose recomposition’dan bağımsız.
26. Renderer crash uygulamayı kapatmıyor.
27. Site compatibility record yalnızca cihazda ve gizli verisiz.
28. 30 dakika soak testinde leak/jank ciddi artmıyor.
29. Medya tespiti ve downloader gerilememiş.
30. Facebook ve Instagram çalışmaları bozulmamış.
31. Unit testler başarılı.
32. Instrumentation testler başarılı.
33. Lint başarılı.
34. Debug build başarılı.
35. Release/AAB mümkün olan ortamda başarılı.
36. GitHub Actions başarılı.
37. Eski repoya push yapılmamış.
38. Karşılaştırmalı puan raporu oluşturulmuş.
39. Tanımlı test matrisinde yaklaşık %95 yakınlık ölçümle desteklenmiş.
40. Desteklenmeyen veya güvenlik nedeniyle farklı kalan davranışlar dürüstçe raporlanmış.

---

# 42. SON TALİMAT

Referans uygulamaya yaklaşmak için VideoCep’e daha fazla rastgele katman ekleme.

Ana strateji:

```text
Önce saf ve güvenilir WebView
→ sonra açık loading/error davranışı
→ sonra güvenli recovery
→ sonra siteye göre yalnız gerekli capture katmanları
```

Aşağıdaki zincir gerçek üretim akışında çalışmalıdır:

```text
Canonical profile
→ Canonical WebView factory/settings
→ Navigation
→ Visual readiness
→ Main-frame error handling
→ Recovery
→ Tab lifecycle
→ Optional capture layers
```

Referansın avantajlarını temiz Kotlin ile yeniden oluştur:

- Uzun ömürlü ve sade WebView yaşam döngüsü
- Eksiksiz WebViewClient/WebChromeClient callback’leri
- Popup ve navigasyon toleransı
- Açık loading/error ekranı
- Siteye özel ama ölçülü davranış

Referansın riskli davranışlarını kopyalama:

- Global SSL bypass
- Kontrolsüz cleartext
- Geniş gereksiz izinler
- Eski depolama yaklaşımı
- Reklam/analitik bağımlılıkları
- Obfuscate kod kopyası

Alt ajanların çıktılarını ana ajan review etmeden merge etme. Her aşamayı test et, yeni GitHub reposuna push et ve GitHub Actions başarılı olmadan görevi tamamlandı olarak raporlama.
