package com.teama.laserguide

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.teama.laserguide.databinding.ActivityActivationBinding

class ActivationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityActivationBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (LicenseManager.checkStartup(this)) {
            openMain()
            return
        }

        binding = ActivityActivationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val hwid = LicenseManager.getHwid(this)
        binding.tvHwid.text = hwid

        binding.btnCopyHwid.setOnClickListener {
            val cb = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("HWID", hwid))
            Toast.makeText(this, "HWID Copied", Toast.LENGTH_SHORT).show()
        }

        binding.btnActivate.setOnClickListener {
            val serial = binding.etSerial.text.toString().trim()
            if (serial.isEmpty()) {
                binding.tvStatus.setTextColor(Color.parseColor("#FF6060"))
                binding.tvStatus.text = "⚠ Enter serial first / أدخل السيريال أولاً"
                return@setOnClickListener
            }
            if (LicenseManager.verifySerial(this, serial)) {
                LicenseManager.saveSerial(this, serial)
                binding.tvStatus.setTextColor(Color.parseColor("#00CC66"))
                binding.tvStatus.text = "✓ Activated Successfully / تم التفعيل بنجاح"
                openMain()
            } else {
                binding.tvStatus.setTextColor(Color.parseColor("#FF6060"))
                binding.tvStatus.text = "✗ Invalid Serial / السيريال غير صحيح"
            }
        }
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
