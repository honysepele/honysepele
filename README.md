# honysepele

Aplikasi Android asli (Kotlin) berisi hony-ai, AI yang mengelola akun GitHub Anda lewat chat.
Tampilan kaca ala iOS, jalan di Android 5.0 sampai versi terbaru (minSdk 21).

## Cara pakai
1. Buka app, ketuk ikon pengaturan.
2. Tempel kunci API dari penyedia AI apa saja. Penyedia dan daftar model dikenali otomatis,
   tanpa alamat server. Model terbaik dipilih sendiri; ketuk kolom Model untuk mengganti.
3. Tempel token GitHub. Profil Anda (avatar, nama, repo, pengikut) langsung tampil di app.
4. Beri perintah di chat. Setiap langkah tampil live, lengkap dengan timer dan tombol Stop.

Penyedia yang dikenali: Anthropic, OpenAI, Gemini, OpenRouter, Groq, xAI, DeepSeek, Mistral,
Cerebras, Together, Fireworks. Model harus mendukung pemanggilan tool.

## Token GitHub
Tombol "Buat token di GitHub" di Pengaturan membuka halaman token dengan izin yang sudah terisi:
repo, workflow, delete_repo, gist, user.

## Yang bisa dikerjakan hony-ai
- Akun: profil, ubah profil, pengikut, ikuti, bintang, cari repo, gist
- Repo: buat, ubah, hapus, fork, topik, info, cabang, commit
- File: lihat, baca, tulis banyak file sekaligus, hapus
- Issue dan pull request: lihat, buat, komentar, tutup, gabung
- Build: lihat, jalankan, ulangi, batalkan, periksa langkah, pantau live sampai selesai
- Rilis: lihat, buat, ambil tautan unduhan APK

Hapus repo, file, cabang, dan gabung PR meminta konfirmasi (bisa dimatikan di Pengaturan).

## Keamanan
Kunci dan token dienkripsi dengan Android Keystore (AES-GCM di Android 6+, AES yang dibungkus RSA
di Android 5). Tidak memakai library tambahan.

## Build lewat GitHub dari Termux
```bash
pkg update && pkg install -y git gh
gh auth login
git config --global user.name "nama kamu"
git config --global user.email "email@kamu.com"

cd honysepele-ai
git init -b main
git add .
git commit -m "honysepele: tampilan kaca"
gh repo create honysepele --public --source=. --push
```
GitHub Actions membangun APK otomatis. Unduh `honysepele.apk` dari tab Releases.

## Catatan
- Biarkan app terbuka saat AI bekerja. Jika ditutup, pekerjaan berhenti.
- Android 7.0 ke bawah tidak punya sertifikat Let's Encrypt baru. Penyedia yang hanya memakai
  sertifikat itu bisa gagal tersambung; Android 7.1.1 ke atas aman.
- Android 4.x tidak didukung: GitHub mewajibkan TLS 1.2 yang tidak aktif di sana.
