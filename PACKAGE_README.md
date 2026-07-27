# VideoCep — Tam Proje Titiz Düzeltilmiş Paket

Bu paket, önceki Facebook, tarayıcı ve Instagram düzeltmelerini koruyarak tam proje çapraz denetiminden geçirilmiş temiz kaynak ağacıdır.

Başlıca belgeler:

- `FULL_PROJECT_AUDIT_SUMMARY.md`
- `verification/FULL_PROJECT_LOCAL_VERIFICATION.md`
- `verification/gradle_full_audit_attempt.log`

Son Android kapısı, internet erişimi bulunan ortamda şu komutla çalıştırılmalıdır:

```bash
./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug assembleRelease bundleRelease :macrobenchmark:assembleBenchmark
```
