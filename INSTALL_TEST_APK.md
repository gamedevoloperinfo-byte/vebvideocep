# Son3 Test APK Kurulum ve Doğrulama

## Önemli

Debug APK ile release APK farklı paketlerdir:

```text
Release: com.sirketadi.videocep          → VideoCep
Debug:   com.sirketadi.videocep.debug    → VideoCep Test
```

Önceki debug ve release kurulumları aynı launcher adıyla göründüğü için yanlış uygulamanın açılması mümkündü. Yeni kaynakta debug etiketi ayrıldı.

## Temiz kurulum

ADB kullanılabiliyorsa:

```bash
adb uninstall com.sirketadi.videocep
adb uninstall com.sirketadi.videocep.debug
adb install app-arm64-v8a-debug.apk
```

ADB kullanılmıyorsa telefondaki iki eski VideoCep kurulumunu Uygulama Bilgisi ekranından kaldırıp yeni APK'yı kurun.

## Doğrulama

1. Launcher'dan **VideoCep Test** uygulamasını açın.
2. Ayarlar → **Kurulu sürüm doğrulaması** bölümünü açın.
3. Şunları doğrulayın:

```text
Paket: com.sirketadi.videocep.debug
Target SDK: 36
WebView sağlayıcısı ve sürümü dolu
```

4. Ana ekrandan sırasıyla Google ve Facebook'a dokunun.
5. Uygulama kapanmamalıdır.
6. WebView başlatılamazsa uygulama kapanmak yerine provider/hata türünü gösteren hata ekranı açmalıdır.

## Hâlâ native crash olursa

Constructor sınırı Java/Kotlin exceptionlarını yakalar. Provider süreci native olarak SIGSEGV/SIGABRT ile kapanırsa Logcat gerekir:

```bash
adb logcat -c
adb logcat AndroidRuntime:E chromium:E cr_WebView:E libc:F *:S
```

Crash yeniden üretildikten sonra çıktıyı kaydedin.
