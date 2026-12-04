package com.honysepele.app

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/**
 * Galat dari penyedia AI. [kode] adalah kode HTTP (0 bila koneksi gagal).
 * [sementara] berarti layak dicoba ulang (kuota sesaat, server sibuk, jaringan).
 */
class GalatAi(
    val kode: Int,
    pesan: String,
    val sementara: Boolean = false,
    val tungguMs: Long = 0L,
    val mentah: String = "",
    val terlaluBesar: Boolean = false
) : IOException(pesan)

/** Mengubah balasan galat penyedia menjadi kalimat Indonesia yang bisa ditindaklanjuti. */
object PesanGalat {

    private val POLA_KUOTA = Regex("Limit\\s+(\\d+),\\s*Used\\s+(\\d+),\\s*Requested\\s+(\\d+)")
    private val POLA_GEMINI = Regex("""retryDelay\W+(\d+(?:\.\d+)?)s|retry in\s+(\d+(?:\.\d+)?)s""")
    private val POLA_MS = Regex("try again in\\s+(\\d+(?:\\.\\d+)?)ms")
    private val POLA_DETIK = Regex("try again in\\s+(?:(\\d+)m)?(\\d+(?:\\.\\d+)?)s")

    /** Batas, terpakai, dan diminta (token per menit) bila penyedia menyebutkannya. */
    fun kuota(badan: String): Triple<Int, Int, Int>? {
        val m = POLA_KUOTA.find(badan) ?: return null
        val a = m.groupValues[1].toIntOrNull() ?: return null
        val b = m.groupValues[2].toIntOrNull() ?: return null
        val c = m.groupValues[3].toIntOrNull() ?: return null
        return Triple(a, b, c)
    }

    /** Lama tunggu yang disarankan penyedia di dalam pesan galat, dalam milidetik (0 bila tidak ada). */
    fun tunggu(badan: String): Long {
        POLA_GEMINI.find(badan)?.let {
            val d = it.groupValues[1].ifEmpty { it.groupValues[2] }
            return ((d.toDoubleOrNull() ?: 0.0) * 1000).toLong()
        }
        POLA_MS.find(badan)?.let { return (it.groupValues[1].toDoubleOrNull() ?: 0.0).toLong() }
        POLA_DETIK.find(badan)?.let {
            val menit = it.groupValues[1].toDoubleOrNull() ?: 0.0
            val detik = it.groupValues[2].toDoubleOrNull() ?: 0.0
            return ((menit * 60 + detik) * 1000).toLong()
        }
        return 0L
    }

    fun toolGagal(badan: String): Boolean =
        badan.contains("tool_use_failed") || badan.contains("failed_generation") ||
            badan.contains("Failed to call a function")

    /** Mengambil kalimat galat dari berbagai bentuk JSON penyedia. */
    fun ambil(badan: String): String {
        val t = badan.trim()
        if (t.isEmpty()) return ""
        try {
            val o: JSONObject = if (t.startsWith("[")) {
                JSONArray(t).optJSONObject(0) ?: return t.take(200)
            } else {
                JSONObject(t)
            }
            val e = o.opt("error")
            if (e is JSONObject) {
                val m = e.optString("message")
                return if (m.isNotEmpty()) m else e.toString().take(200)
            }
            if (e is String && e.isNotEmpty()) return e
            val m = o.optString("message")
            return if (m.isNotEmpty()) m else t.take(200)
        } catch (x: Exception) {
            return t.take(200)
        }
    }

    fun jelaskan(kode: Int, badan: String): String {
        val rinci = ambil(badan)
        val q = kuota(badan)
        if (kode == 429 && q != null && q.third > q.first) {
            return "Satu permintaan (${q.third} token) lebih besar dari batas model ini (${q.first} token per menit). " +
                "Riwayat dipangkas otomatis; bila masih gagal, ganti model atau penyedia di Pengaturan."
        }
        if (kode == 429 && q != null) {
            return "Batas token per menit penyedia penuh (terpakai ${q.second} dari ${q.first}). Menunggu giliran."
        }
        if (kode == 400 && toolGagal(badan)) {
            return "Model salah menyusun pemanggilan tool."
        }
        val kunciSalah = kode == 400 && rinci.contains("api key", ignoreCase = true)
        val dasar = when {
            kode == 401 || kode == 403 || kunciSalah -> "Kunci ditolak oleh penyedia. Periksa kunci dan izinnya."
            kode == 402 -> "Saldo atau kredit penyedia habis."
            kode == 404 -> "Model tidak ditemukan atau tidak tersedia untuk kunci ini."
            kode == 408 -> "Penyedia terlalu lama menjawab."
            kode == 413 -> "Permintaan terlalu besar untuk model ini."
            kode == 429 -> "Kuota atau batas pemakaian habis. Tunggu sebentar atau periksa kuota di penyedia."
            kode >= 500 -> "Server penyedia sedang bermasalah."
            else -> "Permintaan ditolak penyedia (kode $kode)."
        }
        return if (rinci.isEmpty()) dasar else "$dasar Rincian: ${rinci.take(240)}"
    }
}

/**
 * Klien hony-ai: satu antarmuka untuk berbagai penyedia AI.
 * Riwayat selalu disimpan dalam format blok (text, tool_use, tool_result).
 * Untuk server berformat OpenAI-compatible, riwayat dikonversi saat dikirim
 * dan jawabannya dikonversi kembali ke format blok.
 *
 * Galat sementara (429, 5xx, jaringan) dicoba ulang otomatis. Galat lain dilempar
 * sebagai [GalatAi] dengan kalimat yang jelas.
 */
class KlienAi(
    private val kunci: String,
    penyedia: Penyedia,
    val model: String,
    private val jar: Jaringan,
    private var batasToken: Int = 8192
) {
    private val base = penyedia.alamat.trim().trimEnd('/')
    private val formatBlok = penyedia.formatBlok
    private val gemini = penyedia.kode == "gemini"
    private val json = "application/json".toMediaType()

    /** Dipanggil saat klien menunggu atau mencoba ulang, supaya layar bisa menampilkannya. */
    var lapor: ((String) -> Unit)? = null

    /** True bila ada model cadangan: kuota penuh cukup dicoba dua kali, lalu agen pindah model. */
    var cepatGantiModel = false

    fun kirim(sistem: String, pesan: JSONArray, alat: JSONArray): JSONObject {
        val r = if (formatBlok) kirimBlok(sistem, pesan, alat) else kirimUmum(sistem, pesan, alat)
        r.put("kosong", kosong(r))
        return r
    }

    /** True bila model tidak mengirim teks maupun panggilan tool sama sekali. */
    private fun kosong(r: JSONObject): Boolean {
        val k = r.optJSONArray("content") ?: return true
        for (i in 0 until k.length()) {
            val b = k.optJSONObject(i) ?: continue
            when (b.optString("type")) {
                "tool_use" -> return false
                "text" -> if (b.optString("text").isNotBlank()) return false
            }
        }
        return true
    }

    // ---------- Pengiriman dengan coba ulang ----------
    private fun kirimSekali(req: Request): JSONObject {
        return jar.eksekusi(req).use { r ->
            val teks = r.body?.string().orEmpty()
            if (r.isSuccessful) {
                try {
                    JSONObject(teks)
                } catch (e: JSONException) {
                    throw GalatAi(r.code, "Balasan penyedia tidak bisa dibaca: ${teks.take(160)}", true)
                }
            } else {
                val q = PesanGalat.kuota(teks)
                val terlaluBesar = r.code == 413 || (r.code == 429 && q != null && q.third > q.first)
                val sementara = !terlaluBesar &&
                    (r.code == 429 || r.code == 408 || r.code >= 500 || (r.code == 400 && PesanGalat.toolGagal(teks)))
                val header = ((r.header("retry-after")?.toDoubleOrNull() ?: 0.0) * 1000).toLong()
                val tunggu = maxOf(header, PesanGalat.tunggu(teks))
                throw GalatAi(r.code, PesanGalat.jelaskan(r.code, teks), sementara, tunggu, teks, terlaluBesar)
            }
        }
    }

    private fun tidur(ms: Long) {
        var sisa = ms
        while (sisa > 0) {
            jar.cek()
            val d = if (sisa < 250L) sisa else 250L
            Thread.sleep(d)
            sisa -= d
        }
    }

    /**
     * Kirim dengan coba ulang otomatis untuk galat sementara (429, 408, 5xx, jaringan).
     * Jeda mengikuti saran penyedia (header retry-after atau isi pesan); bila tidak ada,
     * dipakai jeda bertahap 2, 4, 8, 16, 30 detik. Galat permanen langsung dilempar.
     */
    private fun jalankan(req: Request): JSONObject {
        var percobaan = 0
        while (true) {
            jar.cek()
            try {
                return kirimSekali(req)
            } catch (e: GalatAi) {
                percobaan++
                val batas = if (cepatGantiModel) 2 else MAKS_COBA
                if (!e.sementara || percobaan >= batas) throw e
                val jeda = hitungJeda(e.tungguMs, percobaan)
                lapor?.invoke("Batas pemakaian penuh, menunggu ${(jeda + 999) / 1000} detik (percobaan $percobaan dari ${batas - 1})")
                tidur(jeda)
            } catch (e: IOException) {
                if (jar.batal) throw e
                percobaan++
                val batas = if (cepatGantiModel) 2 else MAKS_COBA
                if (percobaan >= batas) {
                    throw GalatAi(0, "Koneksi ke penyedia gagal: ${e.message ?: "tidak ada jaringan"}", false)
                }
                val jeda = hitungJeda(0L, percobaan)
                lapor?.invoke("Koneksi terputus, mencoba lagi dalam ${(jeda + 999) / 1000} detik")
                tidur(jeda)
            }
        }
    }

    private fun hitungJeda(saran: Long, percobaan: Int): Long {
        val bertahap = minOf(2000L shl (percobaan - 1).coerceAtMost(4), 30_000L)
        val dasar = if (saran > 0) saran + 500L else bertahap
        return dasar.coerceIn(1000L, 65_000L)
    }

    // ---------- Format blok ----------
    private fun kirimBlok(sistem: String, pesan: JSONArray, alat: JSONArray): JSONObject {
        var sudahTurun = false
        while (true) {
            val badan = JSONObject()
                .put("model", model)
                .put("max_tokens", batasToken)
                .put("system", sistem)
                .put("messages", pesan)
            if (alat.length() > 0) badan.put("tools", alat)
            val req = Request.Builder()
                .url("$base/v1/messages")
                .header("x-api-key", kunci)
                .header("anthropic-version", "2023-06-01")
                .post(badan.toString().toRequestBody(json))
                .build()
            try {
                return jalankan(req)
            } catch (e: GalatAi) {
                // Sebagian model membatasi keluaran (misalnya 4096): turunkan batas lalu ulangi sekali.
                val batas: Int? = if (e.kode == 400 && e.mentah.contains("max_tokens")) {
                    Regex(">\\s*(\\d{3,6})").find(e.mentah)?.groupValues?.get(1)?.toIntOrNull()
                } else null
                if (batas == null || sudahTurun || batas >= batasToken) throw e
                batasToken = batas
                sudahTurun = true
            }
        }
    }

    // ---------- Format OpenAI-compatible ----------
    private fun kirimUmum(sistem: String, pesan: JSONArray, alat: JSONArray): JSONObject {
        val namaTool = HashMap<String, String>()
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
                for (j in 0 until blok.length()) {
                    val b = blok.getJSONObject(j)
                    if (b.optString("type") == "tool_use") namaTool[b.getString("id")] = b.getString("name")
                }
                val teks = StringBuilder()
                val panggilan = JSONArray()
                for (j in 0 until blok.length()) {
                    val b = blok.getJSONObject(j)
                    when (b.optString("type")) {
                        "text" -> teks.append(b.optString("text"))
                        "tool_use" -> {
                            val c = JSONObject()
                                .put("id", b.getString("id"))
                                .put("type", "function")
                                .put(
                                    "function",
                                    JSONObject()
                                        .put("name", b.getString("name"))
                                        .put("arguments", b.getJSONObject("input").toString())
                                )
                            // Gemini 3 mewajibkan tanda pikir (thought signature) dikirim balik.
                            b.optJSONObject("extra")?.let { c.put("extra_content", it) }
                            panggilan.put(c)
                        }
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
                        "tool_result" -> {
                            val t = JSONObject()
                                .put("role", "tool")
                                .put("tool_call_id", b.getString("tool_use_id"))
                                .put("content", b.optString("content"))
                            // Gemini mencocokkan hasil tool lewat nama fungsi.
                            if (gemini) namaTool[b.getString("tool_use_id")]?.let { t.put("name", it) }
                            msgs.put(t)
                        }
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

        val badan = JSONObject().put("model", model).put("messages", msgs)
        if (tools.length() > 0) badan.put("tools", tools)
        val req = Request.Builder()
            .url("$base/chat/completions")
            .header("Authorization", "Bearer $kunci")
            .post(badan.toString().toRequestBody(json))
            .build()

        val j = jalankan(req)
        val pil = j.optJSONArray("choices")
        if (pil == null || pil.length() == 0) {
            // Sebagian penyedia membalas HTTP 200 tetapi isinya galat.
            throw GalatAi(200, "Penyedia tidak mengirim jawaban. ${PesanGalat.ambil(j.toString())}".trim())
        }
        val pilihan = pil.getJSONObject(0)
        val m = pilihan.optJSONObject("message") ?: throw GalatAi(200, "Balasan penyedia tidak berisi pesan.")
        val konten = JSONArray()

        val mentahTeks = m.opt("content")
        val teks: String = when (mentahTeks) {
            is String -> mentahTeks
            is JSONArray -> {
                val sb = StringBuilder()
                for (x in 0 until mentahTeks.length()) {
                    val o = mentahTeks.optJSONObject(x)
                    if (o != null) sb.append(o.optString("text"))
                }
                sb.toString()
            }
            else -> ""
        }
        if (teks.isNotBlank()) {
            konten.put(JSONObject().put("type", "text").put("text", teks))
        }

        var adaPanggilan = false
        val tc = m.optJSONArray("tool_calls")
        if (tc != null) {
            for (k in 0 until tc.length()) {
                val c = tc.getJSONObject(k)
                val f = c.getJSONObject("function")
                val id = c.optString("id").ifEmpty { "call_${System.nanoTime()}_$k" }
                val arg = f.opt("arguments")
                val input: JSONObject = when (arg) {
                    is JSONObject -> arg
                    is String -> try {
                        JSONObject(arg.ifBlank { "{}" })
                    } catch (e: JSONException) {
                        JSONObject().put("__galat_argumen", arg.take(300))
                    }
                    else -> JSONObject()
                }
                val blokTool = JSONObject()
                    .put("type", "tool_use")
                    .put("id", id)
                    .put("name", f.getString("name"))
                    .put("input", input)
                c.optJSONObject("extra_content")?.let { blokTool.put("extra", it) }
                konten.put(blokTool)
                adaPanggilan = true
            }
        }
        val henti = when {
            pilihan.optString("finish_reason") == "length" -> "max_tokens"
            adaPanggilan -> "tool_use"
            else -> "end_turn"
        }
        return JSONObject().put("content", konten).put("stop_reason", henti)
    }

    companion object {
        private const val MAKS_COBA = 7
    }
}
