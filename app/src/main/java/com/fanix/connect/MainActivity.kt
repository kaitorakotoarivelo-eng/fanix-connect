package com.fanix.connect

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.fanix.connect.services.FanixService
import com.fanix.connect.ui.FanixRoot
import com.fanix.connect.ui.FanixTheme
import com.fanix.connect.ui.PinSetup

class MainActivity : ComponentActivity() {

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as FanixApp

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            val dark by app.prefs.darkMode.collectAsState()
            val pin by app.prefs.pin.collectAsState()
            FanixTheme(dark) {
                if (pin.isBlank()) {
                    PinSetup(onDone = { app.prefs.setPin(it) })
                } else {
                    LaunchedEffect(pin) { startFanix() }
                    FanixRoot(app)
                }
            }
        }
    }

    private fun startFanix() {
        try {
            ContextCompat.startForegroundService(this, Intent(this, FanixService::class.java))
        } catch (e: Exception) {
            (application as FanixApp).manager.start()
        }
    }
}
