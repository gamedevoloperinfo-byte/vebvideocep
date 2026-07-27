# VideoCep son2 — Titiz Onarım Özeti

Bu paket, `son2.zip` kaynak ağacı üzerinde doğrudan uygulanmış onarımları içerir.

## Ana düzeltme

Önceki akışta Facebook FAB için doğru context adayları bulunsa bile generic playback-session callback'i çağrılıyor, variant listesi temizleniyor ve resolver yeniden global/session snapshot ile çalışıyordu.

Yeni üretim zinciri:

```text
Facebook FAB
→ FacebookFabRequest
→ FacebookVideoDownloadCoordinator
→ CandidateStore.snapshotForFacebookRequest
→ aynı context adayları + inline DASH
→ UniversalMediaResolver
→ context bilgisini koruyan MediaVariant listesi
→ kalite penceresi
```

Facebook FAB akışı artık generic `onDownloadSessionRequestedCb` metoduna geri dönmez.

## Uygulanan onarımlar

- Eksiksiz `FacebookFabRequest` modeli ve zorunlu native callback.
- Context'e duyarlı CandidateStore sorgulama ve dedupe.
- Context bilgisinin resolver sonrasında `MediaVariant` içinde korunması.
- Ayrı audio/video track'lerinin aynı Facebook context'inde birleştirilmesi; farklı context'lerin birleşmemesi.
- BrowserSession başına `FacebookRequestContextRegistry`.
- Meta ailesinde global “son video kimliği” kullanımının kaldırılması.
- Network, Service Worker ve passive probe adaylarının context ile zenginleştirilmesi.
- Service Worker isteğinin birden fazla aynı-host sekmeye yayınlanmaması.
- Inline Facebook DASH XML'inin `blob:` URL yerine native `DashManifestParser` yoluna aktarılması.
- Facebook fetch/XHR gözetiminin GraphQL URL, MIME, içerik uzunluğu, response boyutu, derinlik ve node bütçesi ile sınırlandırılması.
- MutationObserver'ın her mutasyonda bütün document'i taramasının kaldırılması.
- FAB, IntersectionObserver, ResizeObserver, listener ve context temizliği.
- Beş saniyelik, tek seferlik targeted-capture fallback ve kontrollü polling.
- Yalnız `DESKTOP_COMPATIBILITY` profilinin desktop UA kullanması.
- Recovery profil değişikliğinin gerçek reload yapması.
- Hard recovery ve renderer recovery için URL/history/scroll snapshot restore.
- Renderer recovery tamamlandıktan sonra state'in tekrar `HEALTHY` olması.
- HTTP main-frame isteğinin sessizce tüketilmesi yerine HTTPS'e yükseltilmesi.
- `intent`, `mailto`, `tel`, `sms`, `market`, `tg`, `whatsapp` yollarının kullanıcı hareketine bağlı güvenli yönetimi.
- Dinamik WebView User-Agent erişimi; ilk oluşturma anındaki boş UA'nın sabitlenmemesi.
- CI'ın `fix/**` dallarında çalışması ve JS contract kontrolü.

## Eklenen otomatik testler

- Facebook A/B context izolasyonu.
- Context atanmış ve atanmamış aynı URL'nin birleşmemesi.
- Coordinator'ın resolver'a yalnız exact context adaylarını vermesi.
- Request-group ve medya URL registry izolasyonu.
- Inline DASH store/context izolasyonu.
- Inline DASH'in native parse edilmesi ve context'i koruması.
- Aynı context'te farklı request-group kullanan audio/video track merge.
- Farklı context track'lerinin birleşmemesi.
- Service Worker referer/path ve same-host tab izolasyonu.
- JavaScript media-capture sözleşme kontrolü.

## Bilinçli olarak değiştirilmedi

- `DownloadEnqueuer`, `VideoDownloadWorker`, FFmpeg ve mevcut indirme yaşam döngüsü yeniden yazılmadı.
- DRM atlatma eklenmedi.
- SSL doğrulaması devre dışı bırakılmadı.
- Kullanıcı cookie/token değerleri loglanmadı.

## Sonraki gerçek cihaz doğrulaması

Android Studio veya GitHub Actions build'i sonrasında şu testler mutlaka yapılmalıdır:

1. Facebook feed'de art arda en az beş video.
2. FAB A/B/C'nin yalnız kendi URL ve kalite seçeneklerini göstermesi.
3. Reels hızlı kaydırma ve yukarı geri dönüş.
4. İki Facebook sekmesinde A/B izolasyonu.
5. DASH video + audio merge.
6. 30 dakikalık Reels soak testi ve observer/context sayısı.
7. Renderer recovery sonrası aynı sekme/scroll davranışı.

---

# 28.md Tarayıcı Stabilizasyon Eki

Önceki Facebook onarımına ek olarak tarayıcı katmanı tek factory/settings/profile mimarisine taşındı. Safe Baseline, katman bisect, görünür main-frame hata UI'ı, navigation-scoped recovery, history/scroll restore, popup/external scheme, HTTP auth, form resubmission, host-level compatibility learning, probe/adblock bütçesi, lifecycle cleanup, WebView prewarm, diagnostics, Macrobenchmark ve Baseline Profile altyapısı eklendi.

Ayrıntı: `BROWSER_28_IMPLEMENTATION_SUMMARY.md`.
