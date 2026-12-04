package com.honysepele.app

import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** Hasil membaca daftar model. [model] null bila penyedia menolak; [kode] adalah kode HTTP-nya. */
class Katalog(val model: List<String>?, val kode: Int, val badan: String = "")

/** Hasil mengenali penyedia dari kunci. [penyedia] null bila gagal, dengan [alasan] yang jelas. */
class HasilDeteksi(val penyedia: Penyedia?, val model: List<String>, val alasan: String)

/**
 * Penyedia AI dikenali otomatis dari bentuk kunci API.
 * Pengguna tidak perlu mengisi alamat server. Di app, semuanya tampil sebagai "hony-ai".
 */
class Penyedia(
    val kode: String,
    val alamat: String,
    val formatBlok: Boolean,
    private val awalan: List<String>,
    private val utama: List<String>
) {
    fun cocok(kunci: String) = awalan.any { kunci.startsWith(it) }

    /** Membaca daftar model dari penyedia. IOException dilempar bila jaringan gagal. */
    fun katalog(jar: Jaringan, kunci: String): Katalog {
        val b = Request.Builder()
        if (formatBlok) {
            b.url("$alamat/v1/models?limit=1000")
                .header("x-api-key", kunci)
                .header("anthropic-version", "2023-06-01")
        } else {
            b.url("$alamat/models").header("Authorization", "Bearer $kunci")
        }
        return jar.eksekusi(b.build()).use { r ->
            val isi = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                Katalog(null, r.code, isi)
            } else {
                try {
                    // Sebagian penyedia (misalnya Together) membalas berupa array langsung, bukan {"data": [...]}.
                    val arr = if (isi.trimStart().startsWith("[")) JSONArray(isi)
                    else (JSONObject(isi).optJSONArray("data") ?: JSONArray())
                    val hasil = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val tipe = o.optString("type")
                        if (tipe.isNotEmpty() && tipe !in TIPE_CHAT) continue
                        val id = o.optString("id").removePrefix("models/")
                        if (id.isNotEmpty() && !TOLAK.containsMatchIn(id.lowercase())) hasil.add(id)
                    }
                    Katalog(hasil.distinct(), r.code)
                } catch (e: JSONException) {
                    Katalog(null, r.code)
                }
            }
        }
    }

    /**
     * Urutan yang layak diuji lebih dulu. Untuk format blok, urutan dari penyedia
     * (model terbaru di atas) dipertahankan; untuk lainnya, nama terpendek lebih dulu.
     */
    fun urutkan(model: List<String>): List<String> {
        fun skor(m: String): Int {
            val i = utama.indexOfFirst { m.contains(it, ignoreCase = true) }
            return if (i < 0) utama.size else i
        }
        val pembanding = if (formatBlok) compareBy<String> { skor(it) }
        else compareBy<String>({ skor(it) }, { it.length })
        return model.sortedWith(pembanding)
    }

    companion object {
        private val TIPE_CHAT = setOf("chat", "language", "code", "text", "model")

        private val TOLAK = Regex(
            "embed|whisper|tts|dall-e|moderation|image|audio|realtime|transcribe|speech|rerank|guard|imagen|veo|aqa|bge|stable|flux|sdxl" +
                "|davinci|babbage|curie|codex|gpt-3\\.5-turbo-instruct|computer-use|deep-research|learnlm|robotics|lyria|-live|sora|omni"
        )

        val SEMUA = listOf(
            Penyedia("openrouter", "https://openrouter.ai/api/v1", false, listOf("sk-or-"), listOf("gemini-2.5-flash", "gpt-4o-mini", "llama-3.3", "gpt-4o", "claude-sonnet")),
            Penyedia("groq", "https://api.groq.com/openai/v1", false, listOf("gsk_"), listOf("llama-3.3", "llama", "qwen")),
            Penyedia("gemini", "https://generativelanguage.googleapis.com/v1beta/openai", false, listOf("AIza", "AQ."), listOf("gemini-2.5-flash", "gemini-flash-latest", "gemini-2.0-flash", "gemini")),
            Penyedia("xai", "https://api.x.ai/v1", false, listOf("xai-"), listOf("grok")),
            Penyedia("cerebras", "https://api.cerebras.ai/v1", false, listOf("csk-"), listOf("llama", "qwen")),
            Penyedia("fireworks", "https://api.fireworks.ai/inference/v1", false, listOf("fw_"), listOf("llama", "qwen")),
            Penyedia("openai", "https://api.openai.com/v1", false, listOf("sk-proj-", "sk-svcacct-", "sk-"), listOf("gpt-4.1", "gpt-4o", "gpt-5", "gpt")),
            Penyedia("deepseek", "https://api.deepseek.com", false, listOf("sk-"), listOf("deepseek-chat", "deepseek")),
            Penyedia("mistral", "https://api.mistral.ai/v1", false, emptyList(), listOf("mistral-large", "mistral")),
            Penyedia("together", "https://api.together.xyz/v1", false, emptyList(), listOf("Llama-3.3", "Qwen")),
            Penyedia("anthropic", "https://api.anthropic.com", true, listOf("sk-ant-"), listOf("sonnet", "opus", "haiku"))
        )

        fun kode(k: String): Penyedia? = SEMUA.firstOrNull { it.kode == k }

        /** Urutan percobaan: yang awalannya cocok dulu, sisanya sesudahnya. */
        fun kandidat(kunci: String): List<Penyedia> {
            val cocok = SEMUA.filter { it.cocok(kunci) }
            return cocok + SEMUA.filter { it !in cocok }
        }

        /**
         * Mengenali penyedia dari kunci. Bila awalan kunci cocok dengan suatu penyedia (misalnya AIza untuk Gemini),
         * hanya penyedia itu yang dicoba dan galat aslinya ditampilkan, tidak pernah dialihkan ke penyedia lain.
         * Hanya kunci yang awalannya tidak dikenal yang ditebak ke semua penyedia.
         */
        fun deteksi(jar: Jaringan, kunci: String): HasilDeteksi {
            val cocok = SEMUA.filter { it.cocok(kunci) }
            val daftar = if (cocok.isNotEmpty()) cocok else SEMUA
            var gagalJaringan = 0
            var kodeTolak = 0
            var badanTolak = ""
            for (p in daftar) {
                try {
                    val k = p.katalog(jar, kunci)
                    gagalJaringan = 0
                    val m = k.model
                    if (m != null && m.isNotEmpty()) return HasilDeteksi(p, m, "")
                    if (cocok.isNotEmpty() && kodeTolak == 0) {
                        kodeTolak = k.kode
                        badanTolak = k.badan
                    }
                } catch (e: IOException) {
                    if (jar.batal) throw e
                    if (++gagalJaringan >= 2 || cocok.isNotEmpty()) {
                        return HasilDeteksi(null, emptyList(), "Tidak ada koneksi ke penyedia AI. Periksa internet lalu coba lagi.")
                    }
                }
            }
            val alasan = when {
                kodeTolak != 0 -> "Penyedia ${cocok.first().kode} menolak kunci ini. " + PesanGalat.jelaskan(kodeTolak, badanTolak)
                else -> "Kunci tidak dikenali oleh penyedia mana pun yang didukung."
            }
            return HasilDeteksi(null, emptyList(), alasan)
        }
    }
}
