# WebView İlk Açılış Yerel Doğrulama

## Başarılı kapılar

```text
MEDIA_CAPTURE_CONTRACT_PASS
BROWSER_28_CONTRACT_PASS
INSTAGRAM_26_CONTRACT_PASS
FULL_AUDIT_CONTRACT_PASS count=26
WEBVIEW_FIRST_OPEN_CONTRACT_PASS
BROWSER_28_CORE_TESTS_PASS count=18
INSTAGRAM_26_CORE_TESTS_PASS count=17
WEBVIEW_FACTORY_PREWARM_STUB_COMPILE_PASS
XML_PARSE_PASS
JSON_PARSE_PASS
YAML_PARSE_PASS
```

## Denetlenen regresyonlar

- İlk WebView constructor'ı canonical guarded factory dışında oluşturulmuyor.
- Startup prewarm gizli WebView oluşturmuyor.
- İlk görünür WebView hatası Compose/Activity dışına kaçmıyor.
- Generic/FB asenkron callback generation self-comparison hatası bulunmuyor.
- Redundant `key(session.webViewGeneration)` bulunmuyor.
- Null WebView retry generation recreation tetikliyor.
- Popup constructor ve renderer kaybı işleniyor.
- Debug ve release launcher adları ayrılmış durumda.
- Kaynak target SDK 36.
- CI gerçek APK target SDK değerini kontrol ediyor.
- Android instrumentation smoke test kaynakta mevcut ve test APK compile kapısına dahil.

## Gradle durumu

Çalıştırılan komut:

```bash
./gradlew --no-daemon \
  testDebugUnitTest \
  lintDebug \
  assembleDebug \
  assembleRelease \
  assembleDebugAndroidTest \
  :macrobenchmark:assembleBenchmark
```

Ortam `services.gradle.org` DNS çözümlemesini yapamadığı için Gradle 8.13 dağıtımı indirilemeden durdu. Proje yapılandırması/Android derlemesi başlamadı. Log:

```text
verification/gradle_son3_first_open_attempt.log
```

Bu nedenle Android lint/APK/instrumentation sonuçları geçmiş olarak beyan edilmemektedir.
