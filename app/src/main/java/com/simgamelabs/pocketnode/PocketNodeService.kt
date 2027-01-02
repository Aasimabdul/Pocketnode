package com.simgamelabs.pocketnode

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.PowerManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class PocketNodeService : Service() {
    private var server: PocketNodeHttpServer? = null
    private var tunnel: TunnelClient? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "PocketNode hosting", NotificationManager.IMPORTANCE_LOW)
            )
        }
        startForeground(NOTIFICATION_ID, buildNotification(TunnelStatus()))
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
            val pairing = SecretStore(this).load()
            NodeStats.reset()
            server = PocketNodeHttpServer(this, NodeCredentials(this), tree, PORT) { pairing }.also {
                it.start(READ_TIMEOUT_MS, false)
            }
            prefs.edit().putBoolean("running", true).apply()
            if (pairing != null) startTunnel(pairing)
            START_STICKY
        } catch (_: Exception) {
            prefs.edit().putBoolean("running", false).apply()
            stopHosting()
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun startTunnel(pairing: PairingCode) {
        // Keep the CPU and Wi-Fi awake so the VPS link survives the screen turning off.
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pocketnode:tunnel").apply { setReferenceCounted(false); acquire() }
        @Suppress("DEPRECATION")
        wifiLock = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "pocketnode:tunnel").apply { setReferenceCounted(false); acquire() }
        val client = TunnelClient(pairing, PORT) { status ->
            val changed = status.state != NodeStats.tunnel.state
            NodeStats.tunnel = status
            if (changed && status.state != TunnelState.OFF) {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(status))
            }
        }
        tunnel = client
        client.start()
        // Wi-Fi to mobile data leaves a dead socket behind; reconnect straight away.
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null
            override fun onAvailable(network: Network) {
                if (current != null && current != network) client.reconnectNow()
                else if (client.status.state == TunnelState.RETRYING) client.reconnectNow()
                current = network
            }
        }
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback)
        networkCallback = callback
    }

    private fun buildNotification(status: TunnelStatus): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, PocketNodeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = when (status.state) {
            TunnelState.ONLINE -> "Online through your VPS and on local Wi-Fi"
            TunnelState.CONNECTING -> "Connecting to your VPS…"
            TunnelState.RETRYING -> "VPS connection lost. Retrying…"
            TunnelState.OFF -> "Your selected folder is live on local Wi-Fi (port $PORT)"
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
        networkCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        networkCallback = null
        tunnel?.stop()
        tunnel = null
        NodeStats.tunnel = TunnelStatus()
        wakeLock?.let { if (it.isHeld) it.release() }
        wifiLock?.let { if (it.isHeld) it.release() }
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
        private const val READ_TIMEOUT_MS = 30_000
    }
}
