# honysepele

Aplikasi Android asli (Kotlin) berisi hony-ai, AI yang mengelola akun GitHub Anda lewat chat.
Tampilan kaca ala iOS, jalan di Android 5.0 sampai versi terbaru (minSdk 21).

## Cara pakai
1. Buka app, ketuk ikon pengaturan.
2. Tempel kunci API dari penyedia AI apa saja. Penyedia dikenali otomatis, tanpa alamat server.
   Kunci DIUJI DULU sebelum diterapkan (lihat bagian Uji AI). Ketuk kolom Model untuk mengganti model.
3. Tempel token GitHub. Profil Anda (avatar, nama, repo, pengikut) langsung tampil di app.
4. Beri perintah di chat. Setiap langkah tampil live, lengkap dengan timer dan tombol Stop.

Penyedia yang dikenali: Anthropic, OpenAI, Gemini, OpenRouter, Groq, xAI, DeepSeek, Mistral,
Cerebras, Together, Fireworks. Model harus mendukung pemanggilan tool.

## Uji AI (kunci tidak diterapkan sebelum lulus)
1. Penyedia dikenali dari kunci dan daftar model dibaca langsung dari penyedia.
2. Model diurutkan menurut kecocokan, lalu diuji dengan panggilan sungguhan lewat klien yang sama
   dengan agen: putaran 1 meminta model memanggil tool, putaran 2 mengirim hasil tool kembali.
3. Hanya bila ada model yang lulus, kunci disimpan dan model itu dipilih. Bila gagal, kunci lama
   tidak tertimpa dan alasan gagalnya ditampilkan (kunci ditolak, kuota habis, model tanpa tool, dan seterusnya).
4. Ikon segarkan atau tombol Uji AI sekarang mengulang langkah di atas. Di daftar model, tombol
   Uji semua model menguji sampai 24 model teratas dan menandai Lulus uji, Gagal uji, atau Belum pasti.
5. Daftar model dibaca ulang tiap Pengaturan dibuka.

Saat chat berjalan: galat sementara (429, server sibuk, jaringan) dicoba ulang otomatis; bila sebuah model
ditolak atau kuotanya habis, agen pindah ke model lain yang sudah lulus uji dan memberi tahu di chat.

## Tampilan
Tanpa emoji di mana pun; teks AI juga disaring. Gambar 1 menjadi ikon app, avatar bawaan, dan banner Profil.
Gambar 2 menjadi latar chat. Gambar 3 menjadi banner Pengaturan. Berkas ada di res/drawable-nodpi.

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

## Pembaruan 2.2
- Hapus pesan: tahan sebuah pesan lalu pilih Salin atau Hapus.
- Riwayat percakapan: ikon jam di header membuka daftar percakapan. Ketuk untuk membuka, ikon silang untuk
  menghapus satu percakapan, Hapus semua untuk mengosongkan. Ikon plus memulai percakapan baru tanpa menghapus yang lama.
  Riwayat lama otomatis menjadi percakapan pertama.
- Galat 429 (batas token per menit): jeda tunggu dibaca dari pesan penyedia, ada hitung mundur di banner, sampai 6 kali coba.
  Konteks lama dipangkas otomatis agar permintaan muat di batas model.
- AI yang sesekali tidak mengerti: balasan kosong diulang, pemanggilan tool yang salah susun (tool_use_failed) diulang,
  argumen tool yang bukan JSON valid dikembalikan ke model untuk diperbaiki, jawaban terpotong dilanjutkan dengan memecah file.
- Prompt hony-ai diperkuat agar mengerjakan proyek besar secara utuh: rencana singkat, banyak file lengkap, build dipantau sampai berhasil.
