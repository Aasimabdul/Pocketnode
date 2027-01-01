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
import fi.iki.elonen.NanoHTTPD

class PocketNodeService : Service() {
    private var server: PocketNodeHttpServer? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "PocketNode hosting", NotificationManager.IMPORTANCE_LOW)
            )
        }
        startForeground(NOTIFICATION_ID, buildNotification(publicOrigin = null))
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
            stopHosting()
            stopSelf()
            return START_NOT_STICKY
        }
        return try {
            val publicOrigin = prefs.getString("public_origin", null)?.takeIf { it.isNotBlank() }
            server = PocketNodeHttpServer(this, NodeCredentials(this), tree, PORT, publicOrigin).also {
                it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            }
            prefs.edit().putBoolean("running", true).apply()
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification(publicOrigin))
            START_STICKY
        } catch (_: Exception) {
            prefs.edit().putBoolean("running", false).apply()
            stopHosting()
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun buildNotification(publicOrigin: String?): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, PocketNodeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (!publicOrigin.isNullOrBlank()) {
            "Serving folder for $publicOrigin and local Wi-Fi"
        } else {
            "Your selected folder is live on local Wi-Fi (port $PORT)"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("PocketNode is hosting")
            .setContentText(text)
            .setContentIntent(openApp)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop hosting", stopIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun stopHosting() {
        server?.stop()
        server = null
        getSharedPreferences("pocketnode_host", MODE_PRIVATE).edit().putBoolean("running", false).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    override fun onDestroy() {
        stopHosting()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.simgamelabs.pocketnode.STOP"
        const val CHANNEL_ID = "pocketnode_host"
        const val NOTIFICATION_ID = 41
        const val PORT = 8080
    }
}
