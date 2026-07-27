# VideoCep — 26.md Instagram Üretim Uygulama Özeti

## Başlangıç denetiminde bulunan bağlantı hataları

1. Eski Instagram akışı aktif `BrowserSession`, global `CandidateStore` ve genel resolver listesine bağlıydı.
2. Instagram ve Facebook dinamik headerları aynı `meta` ailesinde tutulabiliyordu.
3. Paylaşılan intent hem Activity hem Compose listener tarafından işlenebilecek yapıdaydı.
4. Instagram sonucu için ayrı UI listesi bulunmadığından tarayıcı adaylarıyla karışma riski vardı.
5. Uygulama açılışında indirmeye bağlı olmayan kalıcı foreground servis başlatılıyordu.
6. Süresi dolan Instagram CDN URL’sini aynı medya/kaliteye göre yeniden çözme reçetesi yoktu.
7. Login/challenge sayfalarında genel medya enjeksiyonu ve probe katmanları çalışabiliyordu.
8. Carousel sonucu bir öğe indirildikten sonra sheet kapanarak diğer öğelerin seçimini zorlaştırıyordu.
9. Başarılı çözümlenen başlık/medya sayısı kalite listesi açıkken görsel olarak gösterilmiyordu.
10. Gecikmiş resolver cevabı sheet kapatıldıktan sonra state’i yeniden değiştirebiliyordu.

## Uygulanan mimari

`browser/instagram` altında bağımsız üretim katmanı oluşturuldu:

- `InstagramDownloadCoordinator`
- `InstagramUrlNormalizer`
- `InstagramSessionProvider`
- `InstagramPublicResolver`
- `InstagramAuthenticatedResolver`
- `InstagramResponseParser`
- `InstagramResolutionRecipe`
- `InstagramDownloadState`
- `InstagramMediaResult`
- `InstagramMediaVariant`
- `InstagramMediaAdapter`
- `InstagramDownloadRefreshResolver`
- `InstagramError`

Akış:

```text
Instagram bağlantısı
→ allowlist/canonical URL
→ çerezsiz public resolver
→ gerekirse kullanıcının kendi WebView oturumu
→ yapılandırılmış HTML/JSON/JSON-LD/DASH parser
→ InstagramMediaResult
→ MediaVariant adaptörü
→ mevcut DownloadEnqueuer
→ mevcut VideoDownloadWorker
```

## Güvenlik kararları

- Yalnız Instagram/instagr.am URL’leri normalizer tarafından kabul edilir.
- Redirectler sınırlıdır ve Instagram dışı hedefte durur.
- Profile URL, lookalike domain, özel port, local/file/javascript/data/content scheme kabul edilmez.
- Public resolver cookie kullanmaz.
- Oturumlu resolver yalnız CookieManager’da gerçek `sessionid` varsa çalışır.
- Şifre alanları veya login formu okunmaz.
- Login/challenge/oauth sayfalarında medya bridge, adblock, probe ve capture devre dışıdır.
- Instagram ve Facebook request context depoları ayrıdır.
- Cookie/header yalnız Instagram sayfaları ile Instagram CDN/fbcdn medya hostlarına uygulanır.
- Inline DASH içindeki mutlak segment URL’leri Instagram/CDN allowlist ile doğrulanır; harici host varsa manifest reddedilir.
- Refresh reçetesi cookie, CSRF veya imzalı CDN URL’si saklamaz.
- Debug dışı sürüm tarayıcı/indirme logu yazmaz; debug logları sorgu ve tokenları maskeler.
- SSL bypass, trust-all TLS ve `MANAGE_EXTERNAL_STORAGE` yoktur.

## UI bağlantıları

- Instagram ikonuna dokunulduğunda state-driven bağlantı sheet’i açılır.
- Paylaşılan Instagram metni aynı sheet’e tek intent akışıyla gelir.
- `ValidatingUrl`, `ResolvingPublic`, `ResolvingWithSession`, `LoginRequired`, `MediaFound`, `Enqueuing`, `Success` ve `Error` durumları kullanıcıya gösterilir.
- Public çözüm başarısız ve oturum gerekli ise gerçek Instagram login sayfasını açma seçeneği görünür.
- Instagram kalite listesi tarayıcı candidate listesine bağlı değildir.
- Carousel öğeleri “Medya N” başlığıyla ayrılır; bir öğe kuyruğa alındığında sheet açık kalır ve diğer öğeler seçilebilir.
- Tek medya indirildiğinde sheet temiz biçimde kapanır.
- İlk indirmede yasal kullanım onayı gösterilir; Ayarlar’dan yeniden gösterilebilir.
- Ayarlar’dan Instagram oturumu temizlenebilir.

## İndirme entegrasyonu

- Ayrı Instagram downloader yazılmadı.
- Direct MP4, DASH ve ayrı audio/video mevcut motor üzerinden çalışır.
- Instagram reçetesi Android Keystore ile şifrelenen görev oturumuna eklenir.
- 401/403/410 olduğunda aynı canonical gönderi, medya indexi ve kalite anahtarı yeniden çözülür.
- Yenileme en fazla bir kez yapılır; sonsuz retry yoktur.
- Aynı carousel öğesi/kalite duplicate kabul edilir; farklı medya indexi veya kalite ayrı indirme sayılır.
- Bildirim PendingIntent’i doğru indirme ID’sini açar.
- Kullanıcı başlatmadan foreground indirme servisi çalıştırılmaz; WorkManager’ın görünür `dataSync` foreground akışı korunur.

## Korunan önceki çalışmalar

- Facebook per-video FAB context izolasyonu
- İki Facebook sekmesi Service Worker yönlendirmesi
- Tarayıcı Safe Baseline ve layer bisect
- Beyaz ekran/renderer recovery
- HLS/DASH genel resolver
- Pause/resume/cancel/retry
- Library, Downloads ve Settings

## Son çapraz denetimde eklenen düzeltmeler

- Instagram page cookie’sinin inline DASH CDN segment headerlarına taşınması engellendi; direct CDN cookie’si hedef hosta bağlı kaldı.
- Login, private ve challenge durumlarında gerçek Instagram sayfasını açan eylem state’e bağlandı.
- `/share/` HTML canonical çözümü attribute sırasından bağımsız ve body limitli hâle getirildi.
- Ağ hatası geçersiz URL yerine doğru kullanıcı hatasına dönüştürüldü.
- CDN görsel URL’lerinin video sayılması engellendi.
- Direct video ile kardeş audio URL eşleşmesi tamamlandı.
- Ayarlar’daki oturum temizliği açık BrowserSession request context’lerini de temizliyor.
- Gizlilik metni gerçek retry/expire/session cleanup davranışına göre düzeltildi.
- Ön denetim ayrıntıları `docs/26_PRE_IMPLEMENTATION_AUDIT.md` içinde kayıtlıdır.
- Instagram/Meta kimlik doğrulama headerlarının `cdninstagram`, `fbcdn` veya diğer medya CDN’lerine sonradan enjekte edilmesi engellendi; yalnız isteğin kendi yakalanmış headerları korunuyor.
- Instagram login sekmesi açılırken aktif BrowserSession bulunmasa bile yeni sekme oluşturulması garanti edildi.
