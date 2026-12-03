package com.honysepele.app

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.honysepele.app.databinding.ActivityPengaturanBinding

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityPengaturanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val p = Pengaturan(this)
        binding.etAi.setText(p.kunciAi)
        binding.etAlamat.setText(p.alamatServer)
        binding.etModel.setText(p.model)
        binding.etGithub.setText(p.tokenGithub)
        binding.swKonfirmasi.isChecked = p.konfirmasiHapus

        binding.btnSimpan.setOnClickListener {
            p.kunciAi = binding.etAi.text?.toString().orEmpty()
            p.alamatServer = binding.etAlamat.text?.toString().orEmpty().ifBlank { Pengaturan.ALAMAT_DEFAULT }
            p.model = binding.etModel.text?.toString().orEmpty().ifBlank { Pengaturan.MODEL_DEFAULT }
            p.tokenGithub = binding.etGithub.text?.toString().orEmpty()
            p.konfirmasiHapus = binding.swKonfirmasi.isChecked
            Toast.makeText(this, R.string.tersimpan, Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
