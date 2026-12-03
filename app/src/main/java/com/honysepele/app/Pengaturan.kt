package com.honysepele.app

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

class Pengaturan(context: Context) {

    private val sp: SharedPreferences = buat(context.applicationContext)

    var kunciAi: String
        get() = sp.getString("kunci_ai", "").orEmpty()
        set(v) { sp.edit().putString("kunci_ai", v.trim()).apply() }

    var alamatServer: String
        get() = sp.getString("alamat_server", ALAMAT_DEFAULT).orEmpty()
        set(v) { sp.edit().putString("alamat_server", v.trim()).apply() }

    var model: String
        get() = sp.getString("model", MODEL_DEFAULT).orEmpty()
        set(v) { sp.edit().putString("model", v.trim()).apply() }

    var tokenGithub: String
        get() = sp.getString("token_github", "").orEmpty()
        set(v) { sp.edit().putString("token_github", v.trim()).apply() }

    var konfirmasiHapus: Boolean
        get() = sp.getBoolean("konfirmasi_hapus", true)
        set(v) { sp.edit().putBoolean("konfirmasi_hapus", v).apply() }

    companion object {
        const val ALAMAT_DEFAULT = "https://api.anthropic.com"
        const val MODEL_DEFAULT = "claude-sonnet-5-5"
        private const val FILE = "honysepele_pengaturan"

        private fun buat(c: Context): SharedPreferences = try {
            val kunci = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(
                c,
                FILE,
                kunci,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            c.getSharedPreferences(FILE + "_biasa", Context.MODE_PRIVATE)
        }
    }
}
