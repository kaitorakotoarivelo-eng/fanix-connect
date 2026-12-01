package com.fanix.connect.services

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.fanix.connect.FanixApp
import com.fanix.connect.core.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Service de premier plan : garde FANIX CONNECT actif quand l'écran est éteint ou l'appli en arrière-plan. */
class FanixService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as FanixApp
        try {
            ServiceCompat.startForeground(
                this,
                Notifier.ID_FG,
                Notifier.foreground(this, "Recherche des téléphones…"),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } catch (_: Exception) {
            // l'appli continue de fonctionner tant qu'elle est ouverte
        }
        app.manager.start()

        job?.cancel()
        job = CoroutineScope(Dispatchers.Main).launch {
            app.manager.devices
                .map { list -> list.count { it.state == LinkState.CONNECTED } }
                .distinctUntilChanged()
                .collect { n ->
                    val text = when (n) {
                        0 -> "Aucun téléphone connecté"
                        1 -> "1 téléphone connecté"
                        else -> "$n téléphones connectés"
                    }
                    try {
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(Notifier.ID_FG, Notifier.foreground(this@FanixService, text))
                    } catch (_: Exception) {}
                }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }
}
