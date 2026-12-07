# Devam notu (yeni oturuma yapıştır)
Hedef: Oppo Reno 5 / Android 13 / arm64 tek tuş dosya+video sunucusu (Kotlin, bağımlılıksız).
- [x] 1 Testler: app/src/test/kotlin/app/fs/FileServerTest.kt (20 test)
- [x] 2 Çekirdek: FileServer.kt (liste, indirme, Range/206, 416, ../ koruması -> 403)
- [x] 3 Android: ServerService (ön plan servisi + wake/wifi lock), Tile (Hızlı Ayarlar), MainActivity
- [x] 4 CI: .github/workflows/build.yml (gradle testDebugUnitTest assembleRelease -> apk artifact)
- [x] 2b WebDAV (OPTIONS/PROPFIND/PUT/MKCOL/HEAD), paylaşım kökü sadece /sdcard/server (okuma+yazma), koyu tema, dosya+klasör yükleme formu
- [ ] 5 DOĞRULANMADI: derleme + testler henüz hiç koşmadı (üretim ortamında Kotlin derleyici yoktu).
      Actions hata verirse log'u yapıştır; sadece o satırı düzelt.
- [ ] 6 Cihazda dene: tile'dan servis başlatma, ekran kapalıyken transfer.
Paylaşılan kök: /sdcard/server (ServerService.kt, tek satır; yoksa oluşturulur). Ekranda rclone komutu gösterilir. Port: 8080.
Yazma: kök içinde her yer (FileServer.inside()). Chunked PUT yok (411). DELETE/MOVE/COPY/LOCK yok.
