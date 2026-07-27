# VideoCep 28.md — Yerel Doğrulama Raporu

## Başarılı kontroller

- `node --check app/src/main/assets/media_capture.js`: PASS
- `node scripts/verify_media_capture_contract.mjs`: PASS
- `node scripts/verify_browser_28_contract.mjs`: PASS
- Saf Kotlin browser core sözleşmeleri: `BROWSER_28_CORE_TESTS_PASS count=16`
- Kotlin parser taraması: `expecting`, `unexpected tokens` veya syntax marker bulunmadı.
- GitHub Actions YAML parse kontrolü: PASS
- Bash local-check script syntax: PASS
- Teslim ağacında canonical factory dışında doğrudan `WebView(...)` oluşturma: YOK
- İkinci/çakışan BrowserCompatibilityProfile sınıfı: YOK
- SSL `handler.proceed()` veya trust-all network kodu: YOK
- Macrobenchmark manifestinde gereksiz storage izni: YOK

## Saf Kotlin testlerinin doğruladığı 28.md sözleşmeleri

1. Yalnız `DESKTOP_COMPATIBILITY` desktop UA kullanır.
2. `SAFE_BASELINE` bütün capture katmanlarını kapatır.
3. `SAFE_BASELINE` adblock'u kapatır.
4. `SAFE_BASELINE` otomatik recovery'yi kapatır.
5. Facebook `SOCIAL_MEDIA` profiliyle açılır.
6. Google `LIGHTWEIGHT` profiliyle açılır.
7. Vimeo/legacy profil mobil UA kullanır.
8. Katman bisect saf baseline ile başlar.
9. Son bisect adımı bütün capture katmanlarını açar.
10. Bisect adımları deterministik ilerler.
11. DNS hata kodu doğru BrowserFailure'a çevrilir.
12. Timeout doğru BrowserFailure'a çevrilir.
13. HTTP/HTTPS WebView içinde kalır.
14. Harici uygulama bağlantısı gesture olmadan açılmaz.
15. Gesture bulunan `mailto` harici uygulama kararı üretir.
16. `javascript:` navigasyonu unsafe olarak reddedilir.

## Kaynak sözleşme kontrolünün doğruladıkları

- Tek canonical WebView factory/settings uygulayıcısı
- Safe Baseline profili
- Tek desktop-UA profili
- Gerçek cihaz WebView User-Agent'ı
- History/scroll restore
- Public API WebView prewarm
- Loading/visual commit state
- Main-frame hata callback'i
- HTTP auth ve form resubmission
- Passive probe limiti 15
- Safe-mode layer bisection
- Site compatibility kaydı
- Privacy-safe diagnostics
- Macrobenchmark ve Baseline Profile sınıfları
- JS runtime capture bayrakları
- `onPageStarted` sırasında erken desktop fallback bulunmaması
- Host kaydını ayrı temizleme ve başarılı bisect sonucunu koruma
- Alt kaynak SSL hatasının ana-frame UI'a taşınmaması
- Release APK/AAB ve macrobenchmark CI kapıları

## Tam Android Gradle doğrulaması

Çalıştırılan güncel komut:

```bash
./gradlew --no-daemon \
  testDebugUnitTest \
  lintDebug \
  assembleDebug \
  assembleRelease \
  bundleDebug \
  bundleRelease \
  :macrobenchmark:assembleBenchmark
```

Bu çalışma ortamında Gradle 8.13 dağıtımı önbellekte bulunmadığı ve container DNS erişimi `services.gradle.org` adresini çözemediği için wrapper proje değerlendirmesine ulaşmadan durdu:

```text
java.net.UnknownHostException: services.gradle.org
```

Bu nedenle Android unit test, lint, APK, release/AAB ve macrobenchmark derlemeleri burada başarılıymış gibi raporlanmamıştır.

Kanıt dosyaları:

- `verification/gradle_28_final_attempt.log`
- `verification/gradle_28_final_attempt.exitcode`

## Cihaz/referans karşılaştırması

Gerçek “%95 referans yakınlığı” oranı bu ortamda referans APK ve güncel uygulama aynı cihaz/WebView sürümünde 10 soğuk + 10 sıcak açılış ve 30 dakikalık soak matrisiyle çalıştırılmadan iddia edilmemiştir. Proje bu karşılaştırmayı yapmak için diagnostics, Macrobenchmark, Baseline Profile ve manuel matris dosyasını içerir.
