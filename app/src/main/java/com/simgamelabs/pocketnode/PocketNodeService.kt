package com.simgamelabs.pocketnode

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class PocketNodeService : Service() {
    private var server: PocketNodeHttpServer? = null

    override fun onCreate() {
        super.onCreate()
        val channelId = "pocketnode_host"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "PocketNode hosting", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("PocketNode is hosting")
            .setContentText("Your selected folder is available on this Wi-Fi network")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        startForeground(41, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopHosting()
            stopSelf()
            return START_NOT_STICKY
        }
        if (server != null) return START_STICKY
        val prefs = getSharedPreferences("pocketnode_host", MODE_PRIVATE)
        val tree = prefs.getString("tree_uri", null)?.let(Uri::parse)
        if (tree == null || !NodeCredentials(this).isConfigured()) {
            stopSelf()
            return START_NOT_STICKY
        }
        return try {
            server = PocketNodeHttpServer(this, NodeCredentials(this), tree, 8080).also { it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false) }
            prefs.edit().putBoolean("running", true).apply()
            START_STICKY
        } catch (_: Exception) {
            prefs.edit().putBoolean("running", false).apply()
            stopHosting()
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun stopHosting() {
        server?.stop()
        server = null
        getSharedPreferences("pocketnode_host", MODE_PRIVATE).edit().putBoolean("running", false).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
    }

    override fun onDestroy() {
        stopHosting()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object { const val ACTION_STOP = "com.simgamelabs.pocketnode.STOP" }
}
