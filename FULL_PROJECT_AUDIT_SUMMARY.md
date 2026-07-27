# VideoCep Tam Proje Denetimi ve Düzeltme Özeti

Tarih: 27 Temmuz 2026

Bu çalışma, `VideoCep_26_instagram_uretim_duzeltilmis` kaynak ağacı üzerinde mevcut mimariyi yeniden kurmadan gerçekleştirildi. Tarayıcı, Facebook per-video context, Instagram resolver, WorkManager indirme sistemi, dosya yayınlama, Compose state, WebView yaşam döngüsü, izinler, cookie/header aktarımı, uzaktan kurallar, manifest, Gradle ve CI bağlantıları uçtan uca kontrol edildi.

## Korunan ana mimari

Aşağıdaki çalışan düzen korunmuştur:

- `UniversalMediaResolver`, HLS/DASH parserları ve medya birleştirme zinciri
- Facebook per-video coordinator/context yapısı
- Instagram public/authenticated resolver mimarisi
- `DownloadEnqueuer`, `VideoDownloadWorker`, Room ve WorkManager tabanlı indirme sistemi
- Compose Browser/Downloads/Library/Settings ekranları
- Canonical WebView factory, profil ve recovery sistemi

## Düzeltilen doğrulanmış hatalar

### 1. Tarayıcı sekmesi ve WebView yaşam döngüsü

- Sekme kapatılırken WebView'in iki farklı katmandan yok edilmesi kaldırıldı. `BrowserSession.release()` tek cleanup sahibi yapıldı.
- Kapatılan sekmenin `BlankScreenRecoveryStateMachine` kaydı temizlenerek bellek sızıntısı önlendi.
- Sekme değişimi ve hard recreation sırasında bekleyen file chooser, kamera/mikrofon ve konum callback'leri güvenli biçimde iptal ediliyor.
- Arka plan veya eski sekmeden gecikmeli gelen JavaScript/Facebook callback'lerinin aktif sekmenin indirme panelini değiştirmesi engellendi.
- Generic resolver sonucu kullanıcı başka sekmeye geçtikten sonra yeni sekmenin kalite listesini değiştiremiyor.
- Sayfa resetinde CandidateStore temizliği `CoroutineStart.UNDISPATCHED` ile başlatılarak eski adayın yeni sayfaya sızabileceği zaman aralığı daraltıldı.
- Uygulama çalışırken gelen yeni generic paylaşım/deep-link URL'leri artık aktif sekmeye uygulanıyor; yalnız ilk intent'in işlendiği eski davranış kaldırıldı.

### 2. WebView izin ve görsel bağlantıları

- Kodda desteklenen kamera, mikrofon ve konum isteklerinin manifest izinleri eklendi.
- Kamera ve mikrofon donanım özellikleri opsiyonel tanımlandı; desteklemeyen cihazlar mağazada gereksiz dışlanmıyor.
- Geolocation yalnız gerçek tarayıcı/popup WebView'lerinde etkin; prewarm WebView'inde kapalı.
- İzin callback'inin yeni sekmeye veya yeni WebView generation'a taşınması engellendi.
- Gizlilik belgesine site kamera/mikrofon/konum erişimi açıkça eklendi.

### 3. Compose ve asenkron bağlam güvenliği

- Keystore, Room ve WorkManager enqueue işlemi ana thread'den `Dispatchers.IO` üzerine taşındı.
- Aynı kaliteye hızlı çift dokunmada iki ayrı WorkRequest oluşması engellendi.
- Enqueue tamamlanmadan kullanıcı sekme veya bottom-sheet kaynağını değiştirirse eski işlem yeni ekranı kapatmıyor.
- İndirilenler ekranı revision + senkron `getAll()` yerine doğrudan `StateFlow.collectAsState()` kullanıyor.
- Bozuk veya eski `workId` değerleri İndirilenler ekranında `UUID.fromString()` hatasıyla uygulamayı kapatmıyor.

### 4. WorkManager ve indirme durum tutarlılığı

- Var olmayan bir WorkRequest için rastgele UUID döndüren fallback kaldırıldı.
- Yeni WorkRequest kimliği önceden üretilip DB kaydıyla aynı kimlikte tutuluyor.
- İlk enqueue başarısız olursa Room kaydı ve geçici session geri alınıyor; DB artık var olmayan WorkRequest'e işaret etmiyor.
- Kaynak yenileme sırasında yeni şifreli oturum, eski worker tamamen durmadan yazılmıyor.
- Pause, resume, delete ve refresh işlemleri worker'ın gerçekten durduğunu doğruluyor.
- Worker durmazsa silme işlemi dosya/DB kaydını kaldırıp çalışan worker ile yarışmıyor.
- Pause ve cancel işlemlerinde generation artırılarak eski worker'ın sonradan başarı/ilerleme yazması engellendi.
- Worker tamamlanırken generation sahipliği kaybolmuşsa yayınlanan çıktı geri temizleniyor.
- `DownloadExecutionCoordinator` bekleme sinyali conflated yapıldı ve eşzamanlı slot sayısı güvenli alt sınıra alındı.
- SessionHeaderStore içindeki bozuk veya Keystore ile çözülemeyen kayıtlar tekrar tekrar hata üretmemesi için temizleniyor.
- Eşzamanlı indirme ayarı uygulama sınırı olan 1–3 aralığına zorlanıyor.

### 5. Dosya yayınlama ve silme bütünlüğü

- Android 8–9 legacy yayınlama yolunda aynı isimli dosyanın üzerine yazılması kaldırıldı; çakışmasız dosya adı üretiliyor.
- `file://` ve `content://` çıktıları URI türüne göre doğru yöntemle siliniyor.
- Sahiplik değişmiş worker'ın yayınladığı video ve altyazı yetim bırakılmıyor.
- Crash sonrası yayınlanmış fakat kaydı tamamlanmamış çıktı reconcile akışında korunup tamamlanabiliyor.

### 6. CandidateStore ve Facebook context güvenliği

- Küçük çözünürlüklü yanlış adayın aynı URL'yi başka Facebook context'lerinde de zehirlemesi engellendi.
- Tiny-candidate kimliği context/platform/post/playback + URL bazlı hâle getirildi.
- Context'li ve context'siz adayların yanlış dedupe edilmesini önleyen önceki izolasyon kuralları korundu.
- Facebook context snapshot'ının doğrudan resolver'a verilmesi, request-group, inline DASH ve iki sekme izolasyonu yeniden doğrulandı.

### 7. Cookie, header ve origin güvenliği

- Cross-origin oluşturulan `Referer` artık tam path/query yerine yalnız origin kullanıyor.
- `co.uk` benzeri public suffix alanlarında son iki etikete bakarak cookie paylaşan güvensiz aynı-site yaklaşımı kaldırıldı.
- Cookie fallback yalnız exact host veya gerçek parent/subdomain ilişkisiyle sınırlı.
- WebView cookie jar'da aynı adlı fakat farklı domain/path cookie'leri artık birbirinin üzerine yazmıyor.
- Süresi dolmuş response cookie'leri cache'den kaldırılıyor ve request'e eklenmiyor.
- Facebook inline DASH parse yolunda sayfa cookie'sinin farklı CDN segmentlerine tohumlanması engellendi; User-Agent/Referer korunuyor.
- Instagram ve Facebook header/context ayrımı önceki 26.md uygulamasındaki hâliyle korundu.

### 8. Uzaktan kural güvenliği

- Uzaktaki JSON artık yeni URL engelleme desenleri ekleyemiyor; yalnız medya probe kapsamını genişletebiliyor.
- Üretim engelleme desenleri yalnız paket içindeki kontrollü kurallardan geliyor.
- Uzaktan regex için uzunluk, kontrol karakteri, backreference, lookbehind ve riskli nested quantifier kontrolleri eklendi.
- Böylece hatalı veya kötü niyetli remote kuralın normal siteleri beyaz ekranda bırakma riski azaltıldı.

### 9. Yapı ve bağımlılık

- Android Gradle Plugin patch sürümü `8.13.2` olarak düzeltildi.
- Proje içi import taramasında eksik sınıf/paket bağlantısı bulunmadı.
- Canonical factory dışında doğrudan WebView oluşturma bulunmadı.
- `MANAGE_EXTERNAL_STORAGE`, SSL bypass ve trust-all TLS eklenmedi.

## Eklenen veya genişletilen regresyon testleri

- Çalışma sırasında gelen ikinci generic intent'in aktif sekmeye uygulanması
- Facebook context A'daki tiny adayın context B'yi etkilememesi
- Cross-origin Referer'ın origin-only olması
- Public suffix üzerindeki ilgisiz hostlar arasında cookie fallback olmaması
- Gerçek parent/subdomain uyumluluk fallback'i
- Aynı adlı farklı path cookie'lerinin korunması
- Süresi dolmuş response cookie identity'sinin kaldırılması
- Tam proje kaynak sözleşmesi: yaşam döngüsü, WorkManager kimliği, output cleanup, remote rules ve stale-tab korumaları

## Bilinçli olarak korunmuş mimari sınır

`DownloadDatabase` mevcut senkron store API'siyle geriye uyumluluk için `allowMainThreadQueries()` kullanmaya devam etmektedir. Bu denetimde sıcak ekran okumaları Flow'a, enqueue/Room/WorkManager yazma yolu IO dispatcher'a taşındı. Room API'sini tamamen suspend/DAO-flow mimarisine dönüştürmek geniş bir yeniden yazım olacağı ve mevcut düzeni bozma riski taşıdığı için bu pakette yapılmadı.

## Sonuç

Kaynakta doğrulanabilen mantık, context, yaşam döngüsü, WorkManager sahipliği, dosya bütünlüğü, cookie/header ve remote-rule hataları minimum kapsamlı değişikliklerle giderildi. Önceki Facebook, tarayıcı ve Instagram mimarileri korunarak birbirleriyle yeniden çapraz kontrol edildi.
