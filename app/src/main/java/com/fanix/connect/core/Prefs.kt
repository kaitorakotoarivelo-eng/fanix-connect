package com.fanix.connect.core

import android.content.Context
import android.os.Build
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Réglages locaux du téléphone (rien ne quitte l'appareil). */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("fanix_connect", Context.MODE_PRIVATE)

    /** Identifiant unique et permanent de ce téléphone (32 caractères hexadécimaux). */
    val deviceId: String = sp.getString("deviceId", null)
        ?: UUID.randomUUID().toString().replace("-", "").also { sp.edit().putString("deviceId", it).apply() }

    private val _name = MutableStateFlow(sp.getString("name", null) ?: defaultName())
    val name: StateFlow<String> = _name.asStateFlow()

    private val _pin = MutableStateFlow(sp.getString("pin", "") ?: "")
    val pin: StateFlow<String> = _pin.asStateFlow()

    private val _auto = MutableStateFlow(sp.getBoolean("auto", true))
    val autoDiscovery: StateFlow<Boolean> = _auto.asStateFlow()

    private val _notif = MutableStateFlow(sp.getBoolean("notif", true))
    val notifications: StateFlow<Boolean> = _notif.asStateFlow()

    private val _dark = MutableStateFlow(sp.getBoolean("dark", true))
    val darkMode: StateFlow<Boolean> = _dark.asStateFlow()

    fun setName(v: String) {
        val s = v.replace("|", " ").trim().take(24)
        if (s.isNotEmpty()) {
            _name.value = s
            sp.edit().putString("name", s).apply()
        }
    }

    fun setPin(v: String) {
        val s = v.filter { it.isDigit() }.take(8)
        if (s.length >= 4) {
            _pin.value = s
            sp.edit().putString("pin", s).apply()
        }
    }

    fun setAuto(b: Boolean) { _auto.value = b; sp.edit().putBoolean("auto", b).apply() }
    fun setNotifications(b: Boolean) { _notif.value = b; sp.edit().putBoolean("notif", b).apply() }
    fun setDark(b: Boolean) { _dark.value = b; sp.edit().putBoolean("dark", b).apply() }

    private fun defaultName(): String {
        val maker = Build.MANUFACTURER ?: ""
        val model = Build.MODEL ?: "Android"
        val s = if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
        return s.trim().replaceFirstChar { it.uppercase() }.take(24)
    }
}
