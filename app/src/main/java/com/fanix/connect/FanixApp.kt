package com.fanix.connect

import android.app.Application
import com.fanix.connect.core.Prefs
import com.fanix.connect.services.ConnectionManager

class FanixApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var manager: ConnectionManager
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        manager = ConnectionManager(this, prefs)
    }
}
