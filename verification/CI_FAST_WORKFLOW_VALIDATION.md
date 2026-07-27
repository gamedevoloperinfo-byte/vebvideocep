# VideoCep Fast CI Yerel Doğrulama

## Kapsam

Bu paket, `VideoCep_son3_webview_ilk_acilis_duzeltilmis.zip` kaynaklarının üzerine yalnız GitHub Actions iş akışı düzenlemesi uygular.

Uygulamanın aşağıdaki bölümleri byte düzeyinde değiştirilmemiştir:

```text
app/
macrobenchmark/
build.gradle.kts
settings.gradle.kts
gradle.properties
gradlew
gradle/wrapper/gradle-wrapper.properties
```

## Değişen dosyalar

```text
.github/workflows/android.yml
.github/workflows/android-release-validation.yml
scripts/verify_browser_28_contract.mjs
scripts/verify_webview_first_open_contract.mjs
CI_HIZLANDIRMA_OZETI.md
```

## Fast CI

Normal push ve pull requestlerde tek Gradle çağrısı çalışır:

```bash
./gradlew --no-daemon --stacktrace \
  testDebugUnitTest \
  lintDebug \
  assembleDebug \
  -Psplits.abi.enable=false
```

Ağır görevler normal pushlardan kaldırılmıştır:

```text
assembleRelease
bundleRelease
lintRelease
assembleDebugAndroidTest
:macrobenchmark:assembleBenchmark
```

Bunlar silinmemiş; elle veya `v*` etiketiyle çalışan ayrı release workflow’una taşınmıştır.

## Yerel kontroller

```text
YAML_OK .github/workflows/android.yml
YAML_OK .github/workflows/android-release-validation.yml
MEDIA_CAPTURE_CONTRACT_PASS
BROWSER_28_CONTRACT_PASS
INSTAGRAM_26_CONTRACT_PASS
FULL_AUDIT_CONTRACT_PASS count=26
WEBVIEW_FIRST_OPEN_CONTRACT_PASS
FAST_CI_SOURCE_CONTRACTS_PASS
RUNTIME_SOURCE_BYTE_IDENTICAL
```

## Gradle build notu

Bu düzenleme uygulama veya Gradle kaynaklarını değiştirmediği için önceki build durumu aynıdır. Bu çalışma ortamında Gradle dağıtımının ağ üzerinden indirilememesi nedeniyle Android build yeniden doğrulanamamıştır. GitHub Actions, gerekli ağ erişimine sahip runner üzerinde gerçek `testDebugUnitTest`, `lintDebug` ve `assembleDebug` kapılarını çalıştıracaktır.
