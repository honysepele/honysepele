package com.honysepele.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Klien hony-ai: satu antarmuka untuk berbagai penyedia AI.
 * Riwayat selalu disimpan dalam format blok (text, tool_use, tool_result).
 * Untuk server berformat OpenAI-compatible, riwayat dikonversi saat dikirim
 * dan jawabannya dikonversi kembali ke format blok.
 */
class KlienAi(
    private val kunci: String,
    alamat: String,
    private val model: String,
    private val http: OkHttpClient
) {
    private val base = alamat.trim().trimEnd('/')
    private val formatBlok = base.contains("anthropic.com")
    private val json = "application/json".toMediaType()

    fun kirim(sistem: String, pesan: JSONArray, alat: JSONArray): JSONObject =
        if (formatBlok) kirimBlok(sistem, pesan, alat) else kirimUmum(sistem, pesan, alat)

    private fun jalankan(req: Request): JSONObject {
        http.newCall(req).execute().use { r ->
            val teks = r.body?.string().orEmpty()
            if (r.code == 401 || r.code == 403) {
                throw IOException("Kunci hony-ai ditolak (${r.code}). Periksa kunci dan alamat server di Pengaturan.")
            }
            if (!r.isSuccessful) throw IOException("hony-ai ${r.code}: ${teks.take(400)}")
            return JSONObject(teks)
        }
    }

    // ---------- Format blok ----------
    private fun kirimBlok(sistem: String, pesan: JSONArray, alat: JSONArray): JSONObject {
        val badan = JSONObject()
            .put("model", model)
            .put("max_tokens", 8192)
            .put("system", sistem)
            .put("messages", pesan)
            .put("tools", alat)
        val req = Request.Builder()
            .url(base.removeSuffix("/v1") + "/v1/messages")
            .header("x-api-key", kunci)
            .header("anthropic-version", "2023-06-01")
            .post(badan.toString().toRequestBody(json))
            .build()
        return jalankan(req)
    }

    // ---------- Format OpenAI-compatible ----------
    private fun kirimUmum(sistem: String, pesan: JSONArray, alat: JSONArray): JSONObject {
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", sistem))
        for (i in 0 until pesan.length()) {
            val m = pesan.getJSONObject(i)
            val peran = m.getString("role")
            val isi = m.get("content")
            if (isi is String) {
                msgs.put(JSONObject().put("role", peran).put("content", isi))
                continue
            }
            val blok = isi as JSONArray
            if (peran == "assistant") {
                val teks = StringBuilder()
                val panggilan = JSONArray()
                for (j in 0 until blok.length()) {
                    val b = blok.getJSONObject(j)
                    when (b.optString("type")) {
                        "text" -> teks.append(b.optString("text"))
                        "tool_use" -> panggilan.put(
                            JSONObject()
                                .put("id", b.getString("id"))
                                .put("type", "function")
                                .put(
                                    "function",
                                    JSONObject()
                                        .put("name", b.getString("name"))
                                        .put("arguments", b.getJSONObject("input").toString())
                                )
                        )
                    }
                }
                val o = JSONObject().put("role", "assistant")
                if (teks.isNotEmpty()) o.put("content", teks.toString())
                else if (panggilan.length() == 0) o.put("content", "")
                if (panggilan.length() > 0) o.put("tool_calls", panggilan)
                msgs.put(o)
            } else {
                for (j in 0 until blok.length()) {
                    val b = blok.getJSONObject(j)
                    when (b.optString("type")) {
                        "tool_result" -> msgs.put(
                            JSONObject()
                                .put("role", "tool")
                                .put("tool_call_id", b.getString("tool_use_id"))
                                .put("content", b.optString("content"))
                        )
                        "text" -> msgs.put(
                            JSONObject().put("role", "user").put("content", b.optString("text"))
                        )
                    }
                }
            }
        }

        val tools = JSONArray()
        for (i in 0 until alat.length()) {
            val a = alat.getJSONObject(i)
            val fungsi = JSONObject().put("name", a.getString("name")).put("description", a.getString("description"))
            val skema = JSONObject(a.getJSONObject("input_schema").toString())
            val adaProps = (skema.optJSONObject("properties")?.length() ?: 0) > 0
            if (skema.optJSONArray("required")?.length() == 0) skema.remove("required")
            if (adaProps) fungsi.put("parameters", skema)
            tools.put(JSONObject().put("type", "function").put("function", fungsi))
        }

        val badan = JSONObject().put("model", model).put("messages", msgs).put("tools", tools)
        val req = Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer $kunci")
            .post(badan.toString().toRequestBody(json))
            .build()

        val j = jalankan(req)
        val pilihan = j.getJSONArray("choices").getJSONObject(0)
        val m = pilihan.getJSONObject("message")
        val konten = JSONArray()
        val teks = m.opt("content")
        if (teks is String && teks.isNotBlank()) {
            konten.put(JSONObject().put("type", "text").put("text", teks))
        }
        var adaPanggilan = false
        val tc = m.optJSONArray("tool_calls")
        if (tc != null) {
            for (k in 0 until tc.length()) {
                val c = tc.getJSONObject(k)
                val f = c.getJSONObject("function")
                val id = c.optString("id").ifEmpty { "call_${System.nanoTime()}_$k" }
                val input = try {
                    JSONObject(f.optString("arguments").ifBlank { "{}" })
                } catch (e: Exception) {
                    JSONObject()
                }
                konten.put(
                    JSONObject()
                        .put("type", "tool_use")
                        .put("id", id)
                        .put("name", f.getString("name"))
                        .put("input", input)
                )
                adaPanggilan = true
            }
        }
        if (konten.length() == 0) {
            konten.put(JSONObject().put("type", "text").put("text", "(hony-ai tidak memberi jawaban)"))
        }
        val henti = when {
            pilihan.optString("finish_reason") == "length" -> "max_tokens"
            adaPanggilan -> "tool_use"
            else -> "end_turn"
        }
        return JSONObject().put("content", konten).put("stop_reason", henti)
    }
}
