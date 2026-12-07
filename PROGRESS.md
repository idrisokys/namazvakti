# Devam notu (yeni oturuma yapıştır)
Hedef: Oppo Reno 5 / Android 13 / arm64 tek tuş dosya+video sunucusu (Kotlin, bağımlılıksız).
- [x] 1 Testler: app/src/test/kotlin/app/fs/FileServerTest.kt (10 test)
- [x] 2 Çekirdek: FileServer.kt (liste, indirme, Range/206, 416, ../ koruması -> 403)
- [x] 3 Android: ServerService (ön plan servisi + wake/wifi lock), Tile (Hızlı Ayarlar), MainActivity
- [x] 4 CI: .github/workflows/build.yml (gradle testDebugUnitTest assembleRelease -> apk artifact)
- [ ] 5 DOĞRULANMADI: derleme + testler henüz hiç koşmadı (üretim ortamında Kotlin derleyici yoktu).
      Actions hata verirse log'u yapıştır; sadece o satırı düzelt.
- [ ] 6 Cihazda dene: tile'dan servis başlatma, ekran kapalıyken transfer.
Paylaşılan kök: Environment.getExternalStorageDirectory() (ServerService.kt, tek satır). Port: 8080.
