# 26.md Öncesi Çapraz Bağlam ve Üretim Denetimi

Bu denetim `VideoCep_28_referans_stabilizasyonlu.zip` kaynakları açıldıktan sonra, Instagram üretim resolver’ı uygulanmadan ve uygulanırken yapıldı.

## Önceki değişikliklerde bulunan ve düzeltilen bağlantı sorunları

1. **Facebook ve Instagram request header bağlamı aynı `meta` ailesini kullanabiliyordu.**
   - `SiteRequestContextStore` Facebook ve Instagram için ayrı ailelere bölündü.
   - Geçmişte görülen son Facebook video kimliğinin global header bağlamında tutulması kaldırıldı.

2. **Paylaşılan intent iki ayrı akıştan işlenebiliyordu.**
   - `MainActivity.onNewIntent()` artık tüm Compose ağacını yeniden kurmuyor.
   - `MainScreen` içindeki ikinci intent listener kaldırıldı.
   - Monoton `requestToken` ile her intent yalnız bir kez tüketiliyor.

3. **Uygulama açılır açılmaz indirme dışı kalıcı foreground servis başlatılıyordu.**
   - Özel sticky servis kaldırıldı.
   - Yalnız kullanıcı tarafından başlatılan WorkManager `dataSync` foreground akışı bırakıldı.

4. **Instagram sonucu aktif BrowserSession/CandidateStore ile karışabiliyordu.**
   - Instagram için ayrı `instagramVariants` ve ayrı kalite-sheet kaynağı oluşturuldu.
   - Browser resolver listesi Instagram sonucu geldiğinde temizlenmiyor veya kullanılmıyor.

5. **Sheet kapatıldıktan sonra geciken resolver cevabı UI’ı yeniden açabiliyordu.**
   - Coordinator operation generation ve Compose request generation birlikte kullanıldı.

6. **Instagram login/challenge sayfasında genel capture ve adblock katmanları çalışabiliyordu.**
   - Accounts, challenge ve OAuth sayfaları injection, Service Worker capture, probe ve adblock açısından fail-open hâle getirildi.

7. **Instagram sayfa cookie’sinin inline DASH segmentleriyle `fbcdn`/CDN hostlarına aktarılma riski vardı.**
   - Inline DASH genel segment headerlarından `Cookie` kaldırıldı.
   - Direct medya cookie’si yalnız hedef host için `CookieManager.getCookie(targetUrl)` ile ekleniyor.

8. **Private/challenge hatasında “Instagram’da Aç” eylemi görünmüyordu.**
   - `LoginRequired` state’i gerçek hata nedenini taşıyor.
   - Private/Challenge/Login/SessionExpired durumları gerçek Instagram WebView sayfasına yönlendiren görünür eylem üretiyor.

9. **Kısa `/share/` bağlantısı 200 HTML döndürdüğünde canonical URL bulunamıyordu.**
   - Redirect body boyutu sınırlandı.
   - `link rel=canonical` ve `og:url`, attribute sırasından bağımsız parse ediliyor.
   - Harici/lookalike canonical hedefler reddediliyor.

10. **Normalizer ağ hatasını geçersiz URL gibi gösterebiliyordu.**
    - `IOException` kullanıcıya `NetworkUnavailable` olarak aktarılıyor.

11. **CDN üzerindeki görsel `contentUrl`, video adayı sayılabiliyordu.**
    - Görsel uzantıları medya URL doğrulamasından çıkarıldı.
    - Thumbnail host doğrulaması ayrı tutuldu.

12. **Doğrudan `video_url` ile aynı objede bulunan `audio_url` kayboluyordu.**
    - Direct varyantlarda kardeş audio URL ve header eşleşmesi korunuyor.

13. **Instagram oturumunu temizle eylemi yalnız CookieManager’a dokunuyordu.**
    - Açık BrowserSession’lardaki Instagram request header context’leri de temizleniyor.
    - Açık Instagram sekmesinin yenilenmesi gerektiği UI’da açıkça belirtiliyor.

14. **Gizlilik metnindeki geçici indirme oturumu saklama açıklaması kodla tam uyuşmuyordu.**
    - Tamamlanma/silme, retry ve expire davranışı gerçek uygulama akışına göre düzeltildi.

15. **Instagram kimlik doğrulama headerları medya CDN’lerine yeniden enjekte edilebiliyordu.**
    - `SiteRequestContextStore`, CSRF/App-ID/Authorization türü headerları yalnız birinci taraf sayfa/API hostlarına tekrar uygular.
    - `cdninstagram`, `fbcdn` ve benzeri CDN isteklerinde yalnız o gerçek istekte yakalanmış headerlar korunur.

16. **Instagram login hedefi açılırken aktif sekme `null` ise yeni sekme oluşturulmuyordu.**
    - Boş aktif sekme varsa o kullanılır; aksi durumda veya aktif sekme yoksa yeni BrowserSession oluşturulur.

## Import ve kaynak bağlantı denetimi

- Proje içi import taramasında yalnız Gradle tarafından üretilen `R` ve `BuildConfig` referansları dışarıda kaldı; yanlış proje paketi importu bulunmadı.
- Instagram çekirdek dosyaları gerçek Kotlin derleyicisiyle stublar üzerinden birlikte derlendi.
- Compose/Android’e bağlı değişen ana dosyalarda hedefli Kotlin parser taramasında syntax marker bulunmadı.
- XML, JSON ve GitHub Actions YAML dosyaları parse edildi.
- R8 altında `@JavascriptInterface` metotlarını koruyan kural doğrulandı.

## Korunan önceki bağlamlar

- Facebook per-video context ve iki sekme izolasyonu
- Tarayıcı Safe Baseline/layer bisect
- Beyaz ekran ve renderer recovery
- Generic HLS/DASH resolver
- WorkManager pause/resume/cancel/retry
- Downloads deep link ve bildirim işlemleri
