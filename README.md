# honysepele

**honysepele** adalah aplikasi Android asli yang menyediakan *hony‑ai*, sebuah asisten AI yang dapat mengelola akun GitHub Anda melalui percakapan chat. Dengan antarmuka bersih menyerupai kaca iOS, aplikasi ini bekerja pada Android 5.0 (API 21) hingga versi terbaru.

## Fitur utama
- **Manajemen akun GitHub**: ubah profil, kelola pengikut, beri bintang, buat dan kelola repository, gist, issue, pull request, serta rilis.
- **Integrasi AI**: hony‑ai dapat mengeksekusi perintah secara otomatis, termasuk membuat proyek, menulis kode, dan memantau build GitHub Actions.
- **Keamanan terjaga**: kunci API dan token GitHub dienkripsi dengan Android Keystore menggunakan AES‑GCM (Android 6+) atau kombinasi RSA‑AES (Android 5).
- **Build otomatis**: setiap commit pada repository utama memicu GitHub Actions untuk membangun APK dan menerbitkan rilis.

## Cara menggunakan
1. **Instal aplikasi** dari Play Store atau unduh APK pada tab *Releases*.
2. Buka aplikasi, masuk ke *Pengaturan* → **Tempel token GitHub** dengan izin `repo, workflow, delete_repo, gist, user`.
3. Tempel **kunci API** untuk penyedia model AI (OpenAI, Anthropic, Gemini, dll.). Aplikasi secara otomatis mendeteksi penyedia dan menguji kunci.
4. Mulai percakapan pada layar utama, beri perintah seperti:
   - `Buat repo baru bernama "contoh" dengan README`.
   - `Buat issue "Bug pada login" di repo honysepele/honysepele`.
   - `Jalankan workflow build`.
5. Pantau progres secara real‑time; hony‑ai menampilkan timer dan tombol *Stop* bila diperlukan.

## Membangun dari sumber
```bash
# Persiapan lingkungan
pkg update && pkg install -y git gh openjdk-17-jdk

# Clone repository
git clone https://github.com/honysepele/honysepele.git
cd honysepele

# Build menggunakan Gradle wrapper
./gradlew assembleRelease
```
Setelah selesai, APK dapat ditemukan di `app/build/outputs/apk/release/`.

## Kontribusi
- Fork repository ini.
- Buat branch baru untuk setiap fitur atau perbaikan.
- Kirim Pull Request dengan deskripsi jelas.
- Semua kontribusi harus mematuhi pedoman kode dan menulis unit test bila diperlukan.

## Lisensi
Aplikasi ini dilisensikan di bawah **MIT License**. Lihat file `LICENSE` untuk detail lengkap.

---
*Dibuat dengan ❤️ oleh tim honysepele.*