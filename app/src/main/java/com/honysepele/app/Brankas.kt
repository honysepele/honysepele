package com.honysepele.app

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.security.KeyPairGeneratorSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Calendar
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.security.auth.x500.X500Principal

/**
 * Penyimpanan rahasia yang jalan di Android 5.0 ke atas.
 * API 23+: kunci AES di Android Keystore.
 * API 21-22: kunci AES acak dibungkus RSA di Keystore.
 * Bila Keystore bermasalah, jatuh ke teks biasa (awalan "p:") agar app tetap jalan.
 */
object Brankas {
    private const val KS = "AndroidKeyStore"
    private const val ALIAS = "honysepele_aes"
    private const val ALIAS_RSA = "honysepele_rsa"
    private const val BERKAS = "honysepele_brankas"

    fun tutup(c: Context, teks: String): String {
        if (teks.isEmpty()) return ""
        return try {
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val sandi = Cipher.getInstance("AES/GCM/NoPadding")
            sandi.init(Cipher.ENCRYPT_MODE, kunci(c), GCMParameterSpec(128, iv))
            val ct = sandi.doFinal(teks.toByteArray(Charsets.UTF_8))
            "e:" + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
        } catch (e: Exception) {
            "p:" + Base64.encodeToString(teks.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    fun buka(c: Context, s: String): String {
        if (s.length < 2) return ""
        return try {
            val data = Base64.decode(s.substring(2), Base64.NO_WRAP)
            if (s.startsWith("p:")) return String(data, Charsets.UTF_8)
            val sandi = Cipher.getInstance("AES/GCM/NoPadding")
            sandi.init(Cipher.DECRYPT_MODE, kunci(c), GCMParameterSpec(128, data.copyOfRange(0, 12)))
            String(sandi.doFinal(data, 12, data.size - 12), Charsets.UTF_8)
        } catch (e: Exception) {
            ""
        }
    }

    private fun kunci(c: Context): SecretKey =
        if (Build.VERSION.SDK_INT >= 23) kunciModern() else kunciLama(c)

    private fun kunciModern(): SecretKey {
        val ks = KeyStore.getInstance(KS).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KS)
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(false)
                .build()
        )
        return gen.generateKey()
    }

    @Suppress("DEPRECATION")
    @SuppressLint("NewApi")
    private fun kunciLama(c: Context): SecretKey {
        val ks = KeyStore.getInstance(KS).apply { load(null) }
        if (!ks.containsAlias(ALIAS_RSA)) {
            val akhir = Calendar.getInstance().apply { add(Calendar.YEAR, 30) }
            val gen = KeyPairGenerator.getInstance("RSA", KS)
            gen.initialize(
                KeyPairGeneratorSpec.Builder(c)
                    .setAlias(ALIAS_RSA)
                    .setSubject(X500Principal("CN=honysepele"))
                    .setSerialNumber(BigInteger.ONE)
                    .setStartDate(java.util.Date())
                    .setEndDate(akhir.time)
                    .build()
            )
            gen.generateKeyPair()
        }
        val entri = ks.getEntry(ALIAS_RSA, null) as KeyStore.PrivateKeyEntry
        val sp = c.getSharedPreferences(BERKAS, Context.MODE_PRIVATE)
        val rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        val tersimpan = sp.getString("aes", null)
        if (tersimpan != null) {
            rsa.init(Cipher.DECRYPT_MODE, entri.privateKey)
            return SecretKeySpec(rsa.doFinal(Base64.decode(tersimpan, Base64.NO_WRAP)), "AES")
        }
        val mentah = ByteArray(32).also { SecureRandom().nextBytes(it) }
        rsa.init(Cipher.ENCRYPT_MODE, entri.certificate.publicKey)
        sp.edit().putString("aes", Base64.encodeToString(rsa.doFinal(mentah), Base64.NO_WRAP)).apply()
        return SecretKeySpec(mentah, "AES")
    }
}
