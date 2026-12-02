package com.example.util

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("tv_ftp_preferences", Context.MODE_PRIVATE)

    var port: Int
        get() = prefs.getInt(KEY_PORT, DEFAULT_PORT)
        set(value) = prefs.edit().putInt(KEY_PORT, value).apply()

    var username: String
        get() = prefs.getString(KEY_USERNAME, DEFAULT_USERNAME) ?: DEFAULT_USERNAME
        set(value) = prefs.edit().putString(KEY_USERNAME, value.trim()).apply()

    var password: String
        get() {
            var pwd = prefs.getString(KEY_PASSWORD, null)
            if (pwd.isNullOrEmpty()) {
                pwd = generateRandomPassword()
                password = pwd
            }
            return pwd
        }
        set(value) = prefs.edit().putString(KEY_PASSWORD, value.trim()).apply()

    var startOnBoot: Boolean
        get() = prefs.getBoolean(KEY_START_ON_BOOT, false)
        set(value) = prefs.edit().putBoolean(KEY_START_ON_BOOT, value).apply()

    var passivePortRange: String
        get() = prefs.getString(KEY_PASSIVE_PORTS, DEFAULT_PASSIVE_PORTS) ?: DEFAULT_PASSIVE_PORTS
        set(value) = prefs.edit().putString(KEY_PASSIVE_PORTS, value.trim()).apply()

    fun resetToDefaults() {
        port = DEFAULT_PORT
        username = DEFAULT_USERNAME
        password = generateRandomPassword()
        startOnBoot = false
        passivePortRange = DEFAULT_PASSIVE_PORTS
    }

    companion object {
        const val DEFAULT_PORT = 2121
        const val DEFAULT_USERNAME = "tv"
        const val DEFAULT_PASSIVE_PORTS = "50000-50010"

        private const val KEY_PORT = "ftp_port"
        private const val KEY_USERNAME = "ftp_username"
        private const val KEY_PASSWORD = "ftp_password"
        private const val KEY_START_ON_BOOT = "ftp_start_on_boot"
        private const val KEY_PASSIVE_PORTS = "ftp_passive_ports"

        fun generateRandomPassword(length: Int = 6): String {
            val chars = "abcdefghjkmnpqrstuvwxyz23456789" // readable chars, no ambiguous 0/O/1/l
            val random = SecureRandom()
            return (1..length)
                .map { chars[random.nextInt(chars.length)] }
                .joinToString("")
        }
    }
}
