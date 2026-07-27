# VideoCep Gizlilik Bildirimi (Yayın Öncesi Taslak)

VideoCep, tarayıcı ve kullanıcı tarafından başlatılan indirme özelliklerini sunmak için tarama geçmişi, WebView çerezleri, medya bağlantıları ve gerekli istek başlıklarını yalnızca kullanıcının cihazında işler. Uygulamanın hesap sistemi, uzaktaki medya çözümleme sunucusu veya analiz/telemetri servisi yoktur.

## Instagram bağlantı desteği

- Herkese açık Instagram bağlantıları önce çerez kullanılmadan çözümlenir.
- Bir bağlantı Instagram oturumu gerektirirse kullanıcı yalnızca Instagram’ın gerçek WebView sayfasını kendi isteğiyle açabilir.
- VideoCep kullanıcı adı, şifre, iki aşamalı doğrulama kodu veya giriş formu içeriğini okumaz ve saklamaz.
- Instagram çerezleri ve CSRF/oturum başlıkları cihaz dışına gönderilmez; yalnızca Instagram ve gerekli Instagram CDN alan adlarına uygulanır.
- Instagram ve Facebook istek bağlamları birbirinden ayrı tutulur.
- Ayarlar ekranındaki “Instagram oturumunu temizle” işlemi Instagram WebView çerezlerini temizler.
- Özel hesap, CAPTCHA, challenge, DRM, erişim kontrolü veya bölgesel kısıtlama aşılmaz.

## Web sitesi izinleri

VideoCep, bir web sitesi kullanıcı etkileşimi sonucunda kamera, mikrofon veya konum istediğinde önce uygulama içi bir onay gösterir, ardından Android sistem iznini ister. Bu izinler otomatik verilmez, arka planda kullanılmaz ve reddedilebilir. Bekleyen site izinleri sekme kapatıldığında veya ekran değiştiğinde iptal edilir.

## İndirme verileri

Kullanıcının seçtiği indirme için gerekli URL ve başlıklar Android Keystore anahtarıyla şifrelenerek cihazda tutulur. Görev başarıyla tamamlandığında veya kullanıcı indirmeyi sildiğinde geçici oturum kaydı kaldırılır. Ağ hatası gibi yeniden denenebilir durumlarda kayıt, kullanıcının devam ettirebilmesi için korunabilir. Oturum süresi dolduğunda hassas URL ve başlıklar temizlenir; yalnızca yeniden çözümleme için gereken güvenli Instagram reçetesi tutulabilir. Bu reçete yalnızca canonical gönderi bağlantısı, medya sırası ve kalite anahtarı içerir; çerez, CSRF tokenı veya imzalı CDN URL’si içermez.

Debug dışı sürümler tarayıcı veya indirme loglarını dosyaya yazmaz. Debug tanılama kayıtlarında URL sorguları, çerezler ve authorization/CSRF başlıkları maskelenir.

Uygulama reklam veya analiz SDK’sı içermemektedir. Gelecekte bu tür bir SDK eklenirse kod, Data Safety beyanı ve bu politika birlikte güncellenmelidir.

Google Play yayını öncesinde bu politikanın değişmeyen, herkese açık bir URL’de yayımlanması ve mağaza Data Safety/App Access/FGS beyanlarının gerçek sürüm davranışıyla eşleştirilmesi gerekir.
