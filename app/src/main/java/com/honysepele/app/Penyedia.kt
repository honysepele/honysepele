package com.honysepele.app

import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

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

    fun daftarModel(jar: Jaringan, kunci: String): List<String>? {
        val b = Request.Builder()
        if (formatBlok) {
            b.url("$alamat/v1/models?limit=1000")
                .header("x-api-key", kunci)
                .header("anthropic-version", "2023-06-01")
        } else {
            b.url("$alamat/models").header("Authorization", "Bearer $kunci")
        }
        return try {
            jar.eksekusi(b.build()).use { r ->
                val isi = r.body?.string().orEmpty()
                if (!r.isSuccessful) return null
                val arr = JSONObject(isi).optJSONArray("data") ?: JSONArray()
                val hasil = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val id = arr.getJSONObject(i).optString("id").removePrefix("models/")
                    if (id.isNotEmpty() && !TOLAK.containsMatchIn(id.lowercase())) hasil.add(id)
                }
                hasil.distinct()
            }
        } catch (e: org.json.JSONException) {
            null
        }
    }

    fun pilihUtama(model: List<String>): String? {
        for (p in utama) {
            val cocok = model.filter { it.contains(p, ignoreCase = true) }
            if (cocok.isNotEmpty()) return if (formatBlok) cocok.first() else cocok.minByOrNull { it.length }
        }
        return model.firstOrNull()
    }

    companion object {
        private val TOLAK = Regex(
            "embed|whisper|tts|dall-e|moderation|image|audio|realtime|transcribe|speech|rerank|guard|imagen|veo|aqa|bge|stable|flux|sdxl"
        )

        val SEMUA = listOf(
            Penyedia("anthropic", "https://api.anthropic.com", true, listOf("sk-ant-"), listOf("sonnet", "opus", "haiku")),
            Penyedia("openrouter", "https://openrouter.ai/api/v1", false, listOf("sk-or-"), listOf("claude-sonnet", "gpt-4o", "gemini")),
            Penyedia("groq", "https://api.groq.com/openai/v1", false, listOf("gsk_"), listOf("llama-3.3", "llama", "qwen")),
            Penyedia("gemini", "https://generativelanguage.googleapis.com/v1beta/openai", false, listOf("AIza"), listOf("gemini-2.5-flash", "gemini-2.0-flash", "gemini")),
            Penyedia("xai", "https://api.x.ai/v1", false, listOf("xai-"), listOf("grok")),
            Penyedia("cerebras", "https://api.cerebras.ai/v1", false, listOf("csk-"), listOf("llama", "qwen")),
            Penyedia("fireworks", "https://api.fireworks.ai/inference/v1", false, listOf("fw_"), listOf("llama", "qwen")),
            Penyedia("openai", "https://api.openai.com/v1", false, listOf("sk-proj-", "sk-svcacct-", "sk-"), listOf("gpt-4.1", "gpt-4o", "gpt-5", "gpt")),
            Penyedia("deepseek", "https://api.deepseek.com", false, listOf("sk-"), listOf("deepseek-chat", "deepseek")),
            Penyedia("mistral", "https://api.mistral.ai/v1", false, emptyList(), listOf("mistral-large", "mistral")),
            Penyedia("together", "https://api.together.xyz/v1", false, emptyList(), listOf("Llama-3.3", "Qwen"))
        )

        fun kode(k: String): Penyedia? = SEMUA.firstOrNull { it.kode == k }

        /** Urutan percobaan: yang awalannya cocok dulu, sisanya sesudahnya. */
        fun kandidat(kunci: String): List<Penyedia> {
            val cocok = SEMUA.filter { it.cocok(kunci) }
            return cocok + SEMUA.filter { it !in cocok }
        }

        /** Mencoba tiap kandidat sampai ada yang menerima kunci. */
        fun deteksi(jar: Jaringan, kunci: String): Pair<Penyedia, List<String>>? {
            var gagalJaringan = 0
            for (p in kandidat(kunci)) {
                try {
                    val m = p.daftarModel(jar, kunci)
                    if (m != null && m.isNotEmpty()) return p to m
                } catch (e: java.io.IOException) {
                    // Offline atau host tidak terjangkau: berhenti setelah dua kali gagal berturut-turut.
                    if (++gagalJaringan >= 2) return null
                }
            }
            return null
        }
    }
}
