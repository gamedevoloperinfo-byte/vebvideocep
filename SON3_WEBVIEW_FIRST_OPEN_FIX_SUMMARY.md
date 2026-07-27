# Son3 — İlk WebView Açılışı Crash Onarım Özeti

## Sonuç

Antigravity tarafından eklenen `key(session.webViewGeneration)` değişikliği tek başına kök nedeni çözmüyordu. Kullanıcı Facebook, Google veya başka bir hızlı erişim simgesine dokunduğunda ilk görünür `WebView` henüz oluşturulurken provider/resource/configuration hatası AndroidView factory dışına kaçabiliyordu. `key` yalnız yeni bir Compose alt ağacı oluşturur; constructor hatasını yakalamaz.

Ayrıca kaynak proje `targetSdk = 36` kullanmasına rağmen debug sürümü `com.sirketadi.videocep.debug` paket kimliğiyle, release sürümüyle aynı **VideoCep** launcher adı altında kuruluyordu. Böylece telefonda eski release ve yeni debug uygulamalarını ayırt etmek mümkün değildi. Kaynakta APK/AAB bulunmadığından ekrandaki uyumluluk uyarısının hangi artifact tarafından üretildiği doğrudan doğrulanamadı.

## Uygulanan düzeltmeler

1. `BrowserWebViewFactory.createSafely()` eklendi.
   - Provider paketi/sürümü kaydediliyor.
   - İlk WebView constructor hatası uygulamayı kapatmak yerine typed failure döndürüyor.
   - VM düzeyi ölümcül hatalar maskelenmiyor.

2. Görünür WebView hostu güvenli hâle getirildi.
   - `AndroidView` doğrudan WebView yerine kararlı bir `FrameLayout` holder döndürüyor.
   - Constructor ve configuration hataları `BrowserLoadState.Failed` durumuna çevriliyor.
   - Kullanıcı provider paketi, sürümü ve hata türünü ekranda görebiliyor.

3. Hatalı generation kontrolü düzeltildi.
   - Her zaman false olan `activeSession.webViewGeneration != activeSession.webViewGeneration` kaldırıldı.
   - Asenkron Facebook callback’i yakalanan session ID ve generation ile doğrulanıyor.

4. Redundant inner Compose key kaldırıldı.
   - Yalnız üst seviyedeki `key(activeSessionId, webViewGeneration)` recreation sınırı kaldı.

5. İlk oluşturma başarısızsa Retry gerçek recreation yapıyor.
   - `webViewInstance == null` olduğunda reload no-op olmak yerine generation artırılıyor.
   - Safe Baseline, bisect ve default-profile yolları da null WebView’i yeniden oluşturuyor.

6. Popup WebView güvenli hâle getirildi.
   - Popup constructor sınırı eklendi.
   - Popup `onRenderProcessGone()` ile parent’tan ayrılıp destroy ediliyor ve `true` döndürülüyor.

7. Gizli startup WebView prewarm kaldırıldı.
   - Uygulama açılışında görünmez WebView oluşturulmuyor.
   - Yalnız provider teşhisi ve public Safe Browsing initialization kullanılıyor.

8. Artifact karışıklığı giderildi.
   - Debug launcher etiketi **VideoCep Test** oldu.
   - Release etiketi **VideoCep** olarak kaldı.
   - Benchmark etiketi ayrıldı.
   - Ayarlar ekranında version, package, target SDK, device API ve WebView provider gösteriliyor.

9. CI artifact doğrulaması eklendi.
   - Oluşturulan APK'nın target SDK değeri `apkanalyzer` ile doğrulanıyor.
   - Target 36 değilse CI başarısız oluyor.
   - Commit/run/target ve `aapt2 dump badging` çıktısı artifact ile birlikte veriliyor.

10. Cihaz/emulator smoke testi eklendi.
    - Facebook ilk açılışı sonrası MainActivity'nin kapanmadığı doğrulanıyor.
    - Kurulu artifact target SDK 36 kontrol ediliyor.
    - CI test APK'sını derliyor.

## Yeni zorunlu kullanıcı testi

Yeni debug artifact launcher'da **VideoCep Test** adıyla görünmelidir. Ayarlar → **Kurulu sürüm doğrulaması** bölümünde şunlar görünmelidir:

```text
Paket: com.sirketadi.videocep.debug
Target SDK: 36
WebView: <paket> • <sürüm>
```

Eski **VideoCep** ikonuna değil, **VideoCep Test** ikonuna dokunulmalıdır.
