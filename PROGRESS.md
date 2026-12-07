# Devam notu (yeni oturuma yapıştır)
Hedef: Oppo Reno 5 / Android 13 / arm64 tek tuş SALT-OKUNUR dosya+video sunucusu (Kotlin, bağımlılıksız).
- [x] 1 Testler: app/src/test/kotlin/app/fs/FileServerTest.kt (liste, indirme, Range/206/416, ../ -> 403, yazma metotları -> 405, paralel indirme, stop)
- [x] 2 Çekirdek: FileServer.kt (GET/HEAD/PROPFIND/OPTIONS). PUT/MKCOL/DELETE/MOVE/COPY/LOCK hepsi 405, diske hiçbir şey yazılmaz.
- [x] 3 Android: ServerService (ön plan servisi + wake/wifi lock), Tile (Hızlı Ayarlar), MainActivity (tek düğme: BAŞLAT/DURDUR, ekranda başka bir şey yok)
- [x] 4 CI: .github/workflows/build.yml (gradle testDebugUnitTest assembleRelease -> apk artifact)
- [x] 5 Elden geçirme: en fazla 16 bağlantı (boşta thread yok), 8 KB satır / 100 başlık sınırı, stop() açık bağlantıları da kapatır,
      çift dokunuşta ikinci sunucu açılmaz, izin yoksa başlatmaz (ayar ekranını açar), dosya açılamazsa 403.
- [ ] 6 DOĞRULANMADI: derleme + testler henüz hiç koşmadı (üretim ortamında Kotlin derleyici yoktu).
      Actions hata verirse log'u yapıştır; sadece o satırı düzelt.
- [ ] 7 Cihazda dene: tile'dan servis başlatma, ekran kapalıyken transfer.
Paylaşılan kök: /sdcard/server (ServerService.kt, tek satır; yoksa oluşturulur). Port: 8080. Adres bildirimde görünür.
İzin: MANAGE_EXTERNAL_STORAGE (Android 13'te her tür dosyayı okumak için tek yol; salt-okunurluk sunucu kodunun garantisi).
