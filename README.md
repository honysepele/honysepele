# honysepele

Aplikasi Android asli (Kotlin) berisi AI yang mengelola akun GitHub Anda secara mandiri.
Anda cukup memberi perintah lewat chat.

## Yang bisa dikerjakan AI
- Melihat, membuat, mengubah, dan menghapus repo
- Membaca, menulis, dan menghapus file (commit langsung)
- Membuat project lengkap, termasuk workflow build
- Menjalankan dan memantau build GitHub Actions
- Mengambil tautan unduhan rilis (misalnya APK)

Penghapusan repo dan file meminta konfirmasi lebih dulu.
Konfirmasi bisa dimatikan di Pengaturan.

## Persiapan
1. Kunci hony-ai: kunci API dari penyedia AI apa saja yang Anda pakai.
   Di app, penyedia hanya tampil sebagai "hony-ai". Isi tiga kolom ini di Pengaturan:

   | Penyedia | Alamat server | Contoh model |
   |---|---|---|
   | Anthropic | https://api.anthropic.com | claude-sonnet-5-5 |
   | OpenAI | https://api.openai.com/v1 | gpt-4o |
   | Gemini | https://generativelanguage.googleapis.com/v1beta/openai | gemini-2.0-flash |
   | OpenRouter | https://openrouter.ai/api/v1 | (nama model di OpenRouter) |
   | Groq | https://api.groq.com/openai/v1 | (nama model di Groq) |
   | Server lokal (Ollama) | http://IP-HP-ATAU-PC:11434/v1 | (nama model lokal) |

   Semua alamat selain Anthropic memakai format OpenAI-compatible, yang dikenali otomatis.
   Model harus mendukung pemanggilan tool agar AI bisa bekerja di GitHub.
2. Token GitHub: GitHub, Settings, Developer settings, Personal access tokens,
   Tokens (classic). Centang: repo, workflow, delete_repo.
3. Buka app, menu ⋮, Pengaturan, lalu isi keduanya. Kunci disimpan terenkripsi di HP.

## Build lewat GitHub dari Termux
```bash
pkg update && pkg install -y git gh
gh auth login
git config --global user.name "nama kamu"
git config --global user.email "email@kamu.com"

cd honysepele
git init -b main
git add .
git commit -m "honysepele: versi awal"
gh repo create honysepele --public --source=. --push
```
Setelah push, GitHub Actions membangun APK otomatis.
Unduh `honysepele.apk` dari tab Releases di repo, lalu pasang di HP.

## Catatan
Biarkan app tetap terbuka saat AI bekerja. Jika app ditutup, pekerjaan berhenti.
