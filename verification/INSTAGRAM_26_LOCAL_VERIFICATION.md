# Instagram 26 — Yerel Doğrulama Raporu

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
