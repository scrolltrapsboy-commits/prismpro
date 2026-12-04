package com.prism.glass.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.prism.glass.PrismApp
import com.prism.glass.R

/** Keeps the process (and the BLE link) alive in the background. */
class WatchService : Service() {
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("link", "Watch link", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(this, "link")
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("PRISM Glass").setContentText("Keeping your watch connected")
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(1, n)
        val e = PrismApp.engine
        if (e != null && e.state.value.name == "IDLE") e.reconnectLast()
        return START_STICKY
    }
}
