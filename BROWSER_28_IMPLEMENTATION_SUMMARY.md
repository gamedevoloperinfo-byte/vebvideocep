# VideoCep 28.md — Referans Tarayıcı Stabilizasyon Uygulama Özeti

Bu paket, önceki Facebook per-video onarımını koruyarak `28.md` tarayıcı stabilizasyon planını gerçek proje kaynaklarına uygular.

## Uygulanan ana mimari

### Tek WebView oluşturma ve ayar kaynağı

- Ana sekme, popup, recovery, login ve yardımcı/prewarm WebView'leri `BrowserWebViewFactory` üzerinden oluşturulur.
- JavaScript, DOM storage, cookie, User-Agent, mixed content, popup, media gesture, Safe Browsing ve renderer ayarları `BrowserWebViewSettingsApplier` içinde merkezi olarak uygulanır.
- Üretim kaynaklarında factory dışındaki doğrudan `WebView(...)` oluşturma sözleşme testiyle yasaklanmıştır.

### Tek profil sistemi

Canonical profiller:

```text
DEFAULT_MOBILE
LIGHTWEIGHT
SOCIAL_MEDIA
DESKTOP_COMPATIBILITY
LEGACY_MEDIA
SAFE_RECOVERY
SAFE_BASELINE
```

- Yalnız `DESKTOP_COMPATIBILITY` masaüstü User-Agent kullanır.
- Facebook/Instagram mobil `SOCIAL_MEDIA` profiliyle başlar.
- Google `LIGHTWEIGHT`, Vimeo `LEGACY_MEDIA` profiliyle başlar; ikisi de mobil UA kullanır.
- Eski `desktopCompatibilityMode` ikinci karar kaynağı olmaktan çıkarılıp profile tek seferlik migrate edilir.

### Safe Baseline ve katman izolasyonu

`SAFE_BASELINE` modunda:

- Gerçek mobil UA
- JavaScript ve DOM storage açık
- Üçüncü taraf cookie açık
- Adblock kapalı
- DOM media capture kapalı
- fetch/XHR hook kapalı
- passive probe kapalı
- Service Worker capture kapalı
- otomatik blank recovery kapalı

Katman bisect sırası:

```text
0 SAFE_BASELINE
1 ADBLOCK
2 DOM_MEDIA
3 NETWORK_INTERCEPT
4 PASSIVE_PROBE
5 SERVICE_WORKER
6 FULL_CAPTURE_AND_RECOVERY
```

Son başarılı katman bileşimi host seviyesinde ve gizli veri içermeden kaydedilir. “Bitir” son başarılı kaydı korur; “Normal tarayıcı moduna dön” yalnız ilgili host kaydını temizler.

### Loading ve görsel hazır olma

- `onPageStarted`, progress, `onPageCommitVisible`, `onPageFinished` ve `postVisualStateCallback` birlikte kullanılır.
- İlk visual commit kullanıcıya sayfayı gösterir.
- Host uyumluluk başarısı ancak `onPageFinished`, capture injection ve post-visual callback tamamlandıktan sonra kaydedilir.
- Aynı URL için visual-ready olayı iki kez yayınlanmaz.

### Ana-frame hata ekranı

Aşağıdaki durumlar beyaz ekran yerine görünür hata durumuna dönüşür:

- DNS
- Timeout
- Connection reset
- HTTP 4xx/5xx
- SSL sertifika hatası
- Cleartext/HTTP engeli
- Unsafe redirect
- Unsupported scheme
- Renderer crash

Kullanıcı seçenekleri:

- Yeniden dene
- Güvenli tarayıcı modunda dene
- Normal moda dön
- Harici tarayıcıda aç
- Geri dön
- Query, fragment ve credentials temizlenmiş teknik raporu kopyala

Alt kaynak SSL hatası ana-frame hatası gibi gösterilmez; yalnız hatalı alt kaynak iptal edilir.

### Beyaz ekran ve recovery

- Profilin gerçek `blankDelay` değeri scheduler'a bağlıdır.
- İki ayrı görsel örnek + DOM readiness sinyalleri kullanılır.
- Recovery sırası: visual refresh → reload → cache bypass → SAFE_RECOVERY profile → hard recreation.
- Sayaçlar navigasyon bazında sıfırlanır.
- Profil değişimi gerçek reload yapar.
- Hard recovery URL, WebView state/history, profil ve scroll konumunu geri yükler.
- Restore başarısızsa URL yeniden yüklenir.
- Renderer crash sonrası bozuk WebView yeniden kullanılmaz.

### Navigasyon, popup, form ve auth

- HTTP/HTTPS ana navigasyon fail-open davranır.
- HTTP bağlantı önce HTTPS'e yükseltilir; başarısızlık açık hata UI'a gider.
- `intent`, `mailto`, `tel`, `sms`, `market`, `tg`, `whatsapp` kullanıcı hareketine bağlı yönetilir.
- `javascript`, `file`, `data`, `content` navigasyonları reddedilir.
- Popup yalnız kullanıcı gesture ile canonical factory üzerinden açılır ve yeni sekmeye handoff edilir.
- HTTP Basic/Digest auth için kullanıcı dialogu vardır.
- Form resubmission yalnız kullanıcı onayıyla yapılır.

### Adblock, probe ve capture performansı

- Main-frame adblock tarafından engellenmez.
- Manifest, player, token, auth, GraphQL ve medya kaynakları bilinen reklam hostu değilse fail-open kalır.
- Resource tipine uygun boş cevap üretilir.
- Passive probe limiti sayfa başına 15, eşzamanlı probe limiti 2'dir.
- Capture katmanları ayrı feature flag'lerle açılıp kapanır.
- Aktif olmayan sekmelerde JS capture pause edilir.
- Service Worker yalnız doğru session'a yönlenir.

### Lifecycle ve prewarm

- WebView Compose recomposition sırasında yeniden oluşturulmaz.
- Aktif olmayan sekme `onPause`, aktif sekme `onResume` alır.
- Sekme kapanışında bridge, Service Worker, registry, WebView parent ve kaynaklar temizlenir.
- Public API kullanan, temalı application context'li `about:blank` prewarm eklendi; gizli/reflection API yoktur.

### Ölçüm altyapısı

- Macrobenchmark modülü eklendi.
- Cold startup ve frame timing ölçümü eklendi.
- Baseline Profile generator eklendi.
- Uygulama içine başlangıç/browser sınıfları için baseline profile yerleştirildi.
- Host/query/token içermeyen browser diagnostics eklendi.

## Korunan sistemler

- Facebook per-video FAB izolasyonu
- Instagram resolver akışı
- Universal resolver
- HLS/DASH parserları
- DownloadEnqueuer ve VideoDownloadWorker
- FFmpeg/Media3 merge
- Pause/resume/retry/cancel
- DRM reddetme

## Bilinçli güvenlik kararları

- SSL bypass yoktur.
- Trust-all certificate/hostname verifier yoktur.
- Global cleartext açılmamıştır.
- Kullanıcı cookie, token ve authorization değerleri diagnostics içine yazılmaz.
- Referansın güvenlik açısından riskli davranışları kopyalanmamıştır.
