package com.teama.laserguide

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.security.MessageDigest

/**
 * Android counterpart of serial_system.py.
 * Replace SECRET_SALT and verifySerial() logic with your exact algorithm from serial_system.py.
 */
object LicenseManager {
    private const val PREFS_NAME = "laser_guide_license"
    private const val KEY_SERIAL = "saved_serial"
    private const val SECRET_SALT = "TEAMA_LASER_SECRET_CHANGE_ME"

    @SuppressLint("HardwareIds")
    fun getHwid(context: Context): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "UNKNOWN_DEVICE"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(androidId.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02X".format(it) }
    }

    fun verifySerial(context: Context, serial: String): Boolean {
        val clean = serial.trim().uppercase()
        if (clean.isEmpty()) return false

        // TODO: Plug in the exact verification logic from your serial_system.py
        val expected = computeExpectedSerial(getHwid(context))
        return clean == expected
    }

    private fun computeExpectedSerial(hwid: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$hwid:$SECRET_SALT".toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02X".format(it) }
            .chunked(4)
            .joinToString("-")
    }

    fun saveSerial(context: Context, serial: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SERIAL, serial.trim().uppercase())
            .apply()
    }

    fun checkStartup(context: Context): Boolean {
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SERIAL, null) ?: return false
        return verifySerial(context, saved)
    }
}
