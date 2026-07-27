# VideoCep GitHub Actions Hızlandırma Özeti

Bu değişiklik uygulamanın Kotlin, Compose, WebView, resolver veya indirme çalışma mantığını değiştirmez. Yalnızca GitHub Actions görevlerinin ne zaman çalışacağını düzenler.

## Normal push ve pull request

`.github/workflows/android.yml` artık yalnızca şu hızlı kapıları çalıştırır:

```text
Kaynak sözleşme kontrolleri
Unit test
Debug lint
Universal debug APK build
APK targetSdk 36 doğrulaması
```

Tek Gradle çağrısı:

```bash
./gradlew --no-daemon --stacktrace \
  testDebugUnitTest \
  lintDebug \
  assembleDebug \
  -Psplits.abi.enable=false
```

Aynı dala art arda push yapılırsa eski çalışma `concurrency.cancel-in-progress` ile iptal edilir. Yalnız belge değişikliklerinde workflow çalışmaz.

## Play Store veya sürüm öncesi

`.github/workflows/android-release-validation.yml` yalnızca:

- GitHub Actions ekranından elle başlatıldığında,
- `v*` biçiminde bir Git etiketi gönderildiğinde

çalışır.

Bu workflow şunları içerir:

```text
Unit test
Debug ve release lint
Debug ve release APK
Release AAB
AndroidTest APK derleme
Macrobenchmark APK derleme
Debug/release targetSdk 36 doğrulaması
```

Tam sürüm doğrulaması normal pushları yavaşlatmaz.

## Bilinçli olarak hızlı CI dışında bırakılanlar

- Release R8 ve resource shrink
- Release APK/AAB
- AndroidTest APK
- Macrobenchmark
- Uzun cihaz testleri
- Play Store öncesi manuel test matrisi

Bu görevler silinmemiş, ayrı release workflow’una taşınmıştır.
