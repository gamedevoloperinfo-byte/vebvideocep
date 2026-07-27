# 26 — Instagram Test Matrisi

## Otomatik fixture/unit kapsamı

| Test | Beklenen |
|---|---|
| Reel canonical URL | `/reels/` → `/reel/`, query temizlenir |
| Post/TV/Story | Desteklenen canonical URL oluşur |
| Lookalike domain | Reddedilir |
| Unsafe scheme/port | Reddedilir |
| Public structured JSON | Kalite ve audio eşleşir |
| Carousel | Ayrı `mediaIndex` öğeleri oluşur |
| Inline DASH | Native DASH variant oluşur |
| Harici DASH BaseURL | Manifest reddedilir, cookie sızmaz |
| Login/challenge/private/rate/region/removed | Ayrı hata türü |
| Recipe identity | URL + index + kalite ile eşleşir |
| Instagram/Facebook context | Headerlar çapraz geçmez |
| Context TTL | Süresi geçmiş header kullanılmaz |

## Gerçek cihaz manuel matrisi

| # | Senaryo | Sonuç |
|---:|---|---|
| 1 | Public Reel | Bekliyor |
| 2 | Public video post | Bekliyor |
| 3 | Tek videolu carousel | Bekliyor |
| 4 | Çok videolu carousel | Bekliyor |
| 5 | Takip parametreli URL | Bekliyor |
| 6 | Paylaşım metni içindeki URL | Bekliyor |
| 7 | Instagram redirect URL | Bekliyor |
| 8 | Eski `/tv/` URL | Bekliyor |
| 9 | Geçersiz/Instagram olmayan URL | Bekliyor |
| 10 | Silinmiş gönderi | Bekliyor |
| 11 | Private gönderi | Bekliyor; bypass olmamalı |
| 12 | Login redirect | Bekliyor; gerçek Instagram sayfası açılmalı |
| 13 | Rate limit | Bekliyor; tekrar saldırısı olmamalı |
| 14 | Challenge | Bekliyor; bypass olmamalı |
| 15 | Bölgesel kısıt | Bekliyor |
| 16 | Fotoğraf-only | Bekliyor; video yok mesajı |
| 17 | Birden fazla kalite | Bekliyor |
| 18 | DASH ayrı audio/video | Bekliyor |
| 19 | Süresi dolan URL 401/403/410 | Bekliyor; tek refresh |
| 20 | Pause/resume/cancel/retry | Bekliyor |
| 21 | Ağ değişimi/arka plan | Bekliyor |
| 22 | Bildirim deep link | Bekliyor; doğru kayıt |
| 23 | Oturum temizleme | Bekliyor |
| 24 | Uygulama yeniden başlatma | Bekliyor |
| 25 | Facebook FAB regresyon | Bekliyor |
| 26 | Safe Baseline/beyaz ekran regresyon | Bekliyor |

“Bekliyor” satırları gerçek cihaz ve canlı servis gerektirir; kaynak/statik test sonucu olarak PASS yazılmayacaktır.
