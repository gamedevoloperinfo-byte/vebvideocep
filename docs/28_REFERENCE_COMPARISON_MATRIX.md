# 28.md Referans–VideoCep Karşılaştırma Matrisi

Aynı cihaz, aynı ağ ve aynı Android System WebView sürümü kullanılmalıdır.

## Ortam

```text
Cihaz:
Android sürümü:
WebView paket/sürüm:
Ağ:
Referans uygulama sürümü:
VideoCep commit/build:
Tarih/saat:
```

## Her site için ölçüm

```text
TEST/SİTE:
KATEGORİ:
REFERANS SOĞUK AÇILIŞ BAŞARI: __ / 10
VİDEOCEP SOĞUK AÇILIŞ BAŞARI: __ / 10
REFERANS SICAK AÇILIŞ BAŞARI: __ / 10
VİDEOCEP SICAK AÇILIŞ BAŞARI: __ / 10
REFERANS FIRST VISUAL MEDYAN:
VİDEOCEP FIRST VISUAL MEDYAN:
REFERANS INTERACTIVE MEDYAN:
VİDEOCEP INTERACTIVE MEDYAN:
BEYAZ EKRAN SAYISI:
RECOVERY SAYISI:
POPUP/FORM/AUTH SONUCU:
HATA UI SONUCU:
NOT:
PUAN:
```

## Zorunlu kategoriler

1. Google normal arama
2. Google Görseller
3. Google Kısa videolar
4. Facebook feed
5. Facebook Reels
6. Instagram public sayfa
7. X/Twitter
8. Vimeo
9. Dailymotion
10. Reddit
11. Popup player fixture
12. HLS fixture
13. DASH fixture
14. Cloudflare/challenge davranışı
15. HTTP/cleartext fixture
16. Mixed-content fixture
17. HTTP Basic Auth fixture
18. Form POST resubmission fixture
19. SSL hata fixture
20. DNS/timeout fixture

## Ağırlıklı puan

```text
Site açılış başarısı: 25
Beyaz ekran ve recovery: 15
Dokunma/navigasyon tepkisi: 15
Popup/yeni pencere/form/auth: 10
Sekme ve lifecycle: 10
Uzun kullanım performansı: 10
Renderer/süreç kurtarma: 5
Medya yakalama regresyonsuzluğu: 5
Güvenlik ve hata açıklığı: 5
TOPLAM: 100
```

VideoCep davranışsal yakınlık yüzdesi ancak bu matris tamamlandıktan sonra hesaplanır.
