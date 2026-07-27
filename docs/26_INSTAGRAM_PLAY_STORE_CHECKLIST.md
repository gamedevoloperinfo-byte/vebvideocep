# 26 — Instagram / Google Play Yayın Kontrol Listesi

Bu belge kodun otomatik olarak Play onayı alacağını garanti etmez. Yayınlanan AAB, mağaza metni ve Play Console beyanları aynı sürüm davranışıyla tek tek doğrulanmalıdır.

## Uygulama davranışı

- [x] Public bağlantı çözümü giriş gerektirmeden deneniyor.
- [x] Instagram girişi uygulamanın tamamı için zorunlu değil.
- [x] Giriş yalnız gerçek `instagram.com` WebView sayfasında kullanıcı tarafından yapılabiliyor.
- [x] Kullanıcı adı, şifre, 2FA, CAPTCHA veya challenge içeriği okunmuyor.
- [x] Özel hesap/DRM/erişim kontrolü aşılmıyor.
- [x] Kullanıcı başlatmadan otomatik indirme yok.
- [x] İlk indirmede kullanım hakkı onayı var.
- [x] Oturum temizleme seçeneği var.

## İzinler ve depolama

- [x] `MANAGE_EXTERNAL_STORAGE` yok.
- [x] Android 9 ve altı için sınırlı `WRITE_EXTERNAL_STORAGE` tanımı var.
- [x] Android 10+ MediaStore/scoped storage akışı korunuyor.
- [x] Bildirim izni yalnız indirme başlatılırken açıklamayla isteniyor.
- [x] Tam ekran intent yok.
- [x] Gereksiz rehber/SMS/telefon/konum izni yok.

## Foreground service

- [x] Özel sticky foreground servis kaldırıldı.
- [x] WorkManager SystemForegroundService `dataSync` türüyle bildirildi.
- [x] `FOREGROUND_SERVICE_DATA_SYNC` izni var.
- [x] Foreground bildirim doğru indirme kaydına deep link veriyor.
- [ ] Play Console FGS beyanına kullanıcı tarafından başlatılan indirme videosu/açıklaması ekle.
- [ ] Gerçek cihazda uzun indirme ve platform timeout davranışını test et.

## Release

- [x] `compileSdk = 36`
- [x] `targetSdk = 36`
- [x] Release R8/minify açık.
- [x] Resource shrinking açık.
- [x] Instagram kritik sınıfları baseline profile listesine eklendi.
- [x] Macrobenchmark Instagram sheet’ini açıyor.
- [ ] Release signing secretlarını Play/GitHub secret store’da tanımla.
- [ ] Signed release AAB üretip Play App Signing’e yükle.
- [ ] R8 açık gerçek cihaz Instagram smoke testi yap.
- [ ] Mapping dosyasını güvenli CI artifact’i olarak sakla.

## Data Safety ve gizlilik

- [x] Kodda reklam/analytics SDK bağımlılığı görünmüyor.
- [x] Resolver sunucusu veya kullanıcı hesabı backend’i yok.
- [x] Cookie/header cihaz dışına gönderilmiyor; hedef servis requestlerinde cihazda kullanılıyor.
- [x] Görev headerları Android Keystore ile şifreleniyor.
- [x] Refresh reçetesinde cookie/token/imzalı URL yok.
- [x] Privacy taslağı gerçek davranışı açıklıyor.
- [ ] Gizlilik politikasını kalıcı public URL’de yayımla.
- [ ] Data Safety formunu yayımlanan dependency setine göre tekrar denetle.
- [ ] “Data deletion” açıklamasında uygulama verisini/oturumu temizleme adımlarını belirt.

## App Access inceleme talimatı örneği

```text
Uygulamanın public Instagram bağlantı desteği giriş yapılmadan test edilebilir.
Tarayıcı ana ekranında Instagram simgesine dokunun, herkese açık bir Reel/video
bağlantısı yapıştırın ve “Videoyu bul” düğmesine basın. Bazı bağlantılar Instagram
oturumu isteyebilir; bu oturum opsiyoneldir ve yalnız Instagram’ın kendi WebView
sayfasında kullanıcı tarafından açılır. Uygulama özel hesap erişimi vaat etmez.
```

## Mağaza metni

Kullanılabilecek ifade:

```text
Kullanıcının sahibi olduğu veya indirme iznine sahip olduğu, herkese açık ve
DRM’siz medya bağlantıları için tarayıcı ve indirme yöneticisi. Instagram bağlantı
desteği public içeriklerde çalışır; bazı bağlantılar kullanıcının kendi Instagram
oturumunu gerektirebilir.
```

Kullanılmayacak ifadeler:

- “Her videoyu indir”
- “Tüm sitelerden yüzde 100”
- “Özel hesap indir”
- “Instagram’ın resmî indiricisi”
- “Instagram ile ortak”
