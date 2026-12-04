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

## Pembaruan 2.3
- Gemini: kunci berawalan AIza atau AQ. kini hanya dicoba ke Gemini dan galat aslinya ditampilkan (tidak lagi dialihkan ke penyedia lain).
  Bila uji gagal, status menyebut model yang masih aktif. Bila uji hanya terhenti karena kuota atau server sibuk, kunci tetap diterapkan.
- Gemini: hasil tool dikirim dengan nama fungsi, tanda pikir (thought signature) Gemini 3 dikirim balik, dan jeda retryDelay dibaca.
- OpenRouter tidak lagi mengutamakan model Claude saat memilih model otomatis. Anthropic dicoba paling akhir untuk kunci tak dikenal.
- Android 5 sampai 7: ikon tidak lagi bergantung pada android:tint, latar memakai versi sederhana di bawah API 23.

## Pembaruan 2.4
- Gambar bulat (avatar) dan banner bersudut kini dipotong langsung pada bitmap, tidak lagi lewat clipToOutline atau RoundedBitmapDrawable,
  sehingga tidak menjadi kotak atau hilang di Android 5 sampai 7.

## Pembaruan 2.5
- Chat paralel: tiap percakapan punya agen sendiri. Saat hony-ai bekerja, Anda bisa membuka chat baru atau pindah ke chat lain lewat Riwayat;
  chat yang ditinggalkan terus bekerja (paling banyak 3 sekaligus). Layanan latar depan menjaga proses tetap hidup dan menampilkan satu notifikasi.
  Konfirmasi tindakan berisiko dari chat latar muncul saat Anda kembali ke chat itu.
- Tampilan chat bersih: jawaban AI tanpa gelembung, langkah yang sudah selesai menjadi satu baris redup.
- Sapaan dan petunjuk input dari hony-ai berganti setiap hari.
- Chip saran (chat referensi) dihapus.
- Tema: Pengaturan, Tema. Pilihan Malam, Salju turun (efek salju), Samudra, Senja, dan Hutan.

## Tampilan chat dan Pengaturan (v2.6)
- Di layar chat ada kartu animasi (GIF) dengan teks hari ini di atasnya.
  Teks ditulis oleh hony-ai sekali per hari, lalu disimpan. Jika belum ada kunci AI
  atau penyedia sedang bermasalah, dipakai teks bawaan yang juga berganti tiap hari.
- Kartu otomatis disembunyikan saat papan ketik terbuka atau layar mendatar.
- Di Pengaturan, gambar bertuliskan penjelasan singkat dan kredit "by honysepele x devnsepele".
- Ganti animasinya dengan menimpa `app/src/main/res/raw/latar_hony.gif`.

## Versi 2.7: lebih ringan dan fitur berfungsi
Lebih ringan
- APK dibangun mode release dengan R8 dan penghapusan resource tak terpakai.
- GIF dikecilkan dari 2,8 MB menjadi sekitar 0,6 MB. Library Glide dibuang, diganti GifView buatan sendiri.
- Ikon PNG diubah ke WebP. Hanya bahasa Indonesia dan Inggris yang disertakan.
- Animasi hanya bergerak saat terlihat, dan bisa dimatikan di Pengaturan (sakelar "Animasi latar dan salju").
- Kunci penanda tangan disimpan di cache GitHub Actions, jadi APK baru bisa dipasang menimpa yang lama.
  Jika cache terhapus (tidak dipakai 7 hari), uninstall dulu app lama sebelum memasang yang baru.

Fitur
- Perintah cepat: tombol pintas di atas kolom ketik. Ketuk untuk mengirim, tekan lama untuk menghapus,
  "+ Tambah" untuk membuat sendiri. Perintah yang berakhir spasi hanya diisikan ke kolom ketik.
- Input suara: tombol mikrofon memakai pengenal suara bawaan HP (bahasa Indonesia).
- Menu pesan (tekan lama): Salin, Kirim ulang, Bagikan chat, Hapus.
- Cari chat di Riwayat.
- Kartu di chat menampilkan ringkasan akun GitHub (repo dan pengikut) dari data profil tersimpan.

## Pembaruan: proses bersih, perbaikan build, menu chat
- Langkah kerja tidak lagi menumpuk di chat. Selama bekerja, satu panel di atas menampilkan langkah
  yang sedang berjalan; setelah selesai, chat hanya menambah satu baris ringkasan yang bisa diketuk.
- Menu (tiga titik): bersihkan chat, salin seluruh chat, bagikan, perbaiki build terakhir, lanjutkan.
- Build gagal: hony-ai wajib membaca log (`get_build_log`), memperbaiki dengan `edit_file` atau
  `write_files`, baru memantau lagi. Panggilan identik berulang dan pemantauan tanpa perbaikan ditolak.
  Build baru dikenali dari id run, jadi hasil lama tidak lagi tertukar dengan hasil terbaru.
- Kuota penyedia: bila ada model cadangan yang sudah lulus uji, agen pindah otomatis tanpa pesan galat;
  bila tidak, agen menunggu giliran sampai 6 menit. Balasan rusak diulang otomatis.
