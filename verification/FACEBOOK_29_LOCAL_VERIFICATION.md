# Yerel Doğrulama Raporu

## Başarılı kontroller

- `git diff --check`: PASS
- `node --check app/src/main/assets/media_capture.js`: PASS
- `node scripts/verify_media_capture_contract.mjs`: PASS
- Saf JVM Facebook core çalışma testi: `LOCAL_CORE_TESTS_PASS count=14`
- Core production + test kaynak derleme kontrolü: PASS
- MediaJavascriptBridge + bridge test kaynak derleme kontrolü (Android/JSON stublarıyla): PASS
- BrowserWebViewHost + canonical profile kaynak derleme kontrolü (Android stublarıyla): PASS
- BrowserViewModel + recovery state machine kaynak derleme kontrolü (Android stublarıyla): PASS
- MediaWebViewClient kaynak derleme kontrolü (Android stublarıyla): PASS
- ServiceWorkerMediaCapture kaynak derleme kontrolü (AndroidX/Android stublarıyla): PASS
- Kotlin parser taraması: syntax/`expecting` hatası yok.

## Saf JVM testlerinin doğruladığı sözleşmeler

- Context A snapshot'ı Context B adayını içermez.
- Context atanmış aday, context'siz aynı URL ile birleşmez.
- Coordinator resolver'a yalnız exact context adaylarını verir.
- Request-group A/B ve exact media URL eşlemeleri karışmaz.
- Targeted capture GraphQL isteğini yanlış sahiplenmez.
- Inline DASH native parser üzerinden çözülür ve `blob:` üretmez.
- Aynı Facebook context'inde farklı request-group kullanan audio/video track'leri birleşir.
- Farklı Facebook context'leri birleşmez.
- Service Worker exact referer path'i seçer ve belirsiz same-host sekmelere broadcast yapmaz.

## Tam Gradle doğrulamasının durumu

Çalıştırılan komut:

```bash
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug
```

Bu çalışma ortamında Gradle 8.13 dağıtımı önbellekte bulunmadığı ve DNS erişimi olmadığı için wrapper aşağıdaki noktada durdu:

```text
java.net.UnknownHostException: services.gradle.org
```

Bu hata proje kaynak koduna ulaşmadan, Gradle dağıtımı indirme aşamasında oluştu. Bu nedenle bu paket için burada Android Gradle build, lint ve APK sonucu **başarılıymış gibi raporlanmamıştır**.

Ayrıntı:

- `verification/gradle_attempt.log`
- `verification/gradle_attempt.exitcode`

GitHub Actions veya Android SDK/Gradle cache'i bulunan bir ortamda aşağıdakiler yeniden çalıştırılmalıdır:

```bash
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug assembleRelease
```
