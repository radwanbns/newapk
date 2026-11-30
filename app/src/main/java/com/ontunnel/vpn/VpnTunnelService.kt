package com.ontunnel.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Base64
import androidx.core.app.NotificationCompat
import go.Seq
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import java.security.SecureRandom
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

class VpnTunnelService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private var core: CoreController? = null
    @Volatile private var serverName: String = ""

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopTunnel()
            ACTION_START -> {
                val config = intent.getStringExtra(EXTRA_CONFIG)
                serverName = intent.getStringExtra(EXTRA_NAME).orEmpty()
                if (config.isNullOrBlank()) {
                    TunnelState.status.value = VpnStatus.Disconnected
                    stopSelf()
                    return START_NOT_STICKY
                }
                TunnelState.error.value = null
                TunnelState.status.value = VpnStatus.Connecting
                startForeground(NOTIFICATION_ID, notification("Connecting…"))
                Thread { startTunnel(config) }.start()
            }
        }
        return START_NOT_STICKY
    }

    private fun startTunnel(config: String) {
        try {
            stopCore()
            // New Xray removed allowInsecure: converted to certificate pinning before the VPN is up.
            val finalConfig = TlsInsecureCompat.prepare(config)
            Seq.setContext(applicationContext)
            Libv2ray.initCoreEnv(filesDir.absolutePath, xudpBaseKey())

            // Test the server once before creating the VPN, with a hard timeout.
            val probe = FutureTask<Long> { Libv2ray.measureOutboundDelay(finalConfig, TEST_URL) }
            Thread(probe, "tunnel-server-check").apply { isDaemon = true; start() }
            val delay = try {
                probe.get(TEST_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                probe.cancel(true)
                error("Server did not respond")
            }
            if (delay < 0L) error("Server did not respond")

            val dns = Store.dns(this).split(",").map { it.trim() }.filter { it.isNotBlank() }
            val builder = Builder().setSession("ON Tunnel VPN").setMtu(1500)
                .addAddress("10.111.0.1", 32).addRoute("0.0.0.0", 0)
            (dns.ifEmpty { listOf("1.1.1.1", "8.8.8.8") }).forEach {
                try { builder.addDnsServer(it) } catch (_: Exception) {}
            }
            try { builder.addDisallowedApplication(packageName) } catch (_: Exception) {}
            tun = builder.establish() ?: error("Failed to create VPN interface")

            val callback = object : CoreCallbackHandler {
                override fun startup(): Long = 0
                override fun shutdown(): Long = 0
                override fun onEmitStatus(code: Long, message: String?): Long = 0
            }
            core = Libv2ray.newCoreController(callback)
            core!!.startLoop(finalConfig, tun!!.fd.toLong().toInt())

            running = true
            updateNotification(if (serverName.isBlank()) "Connected" else "Connected · $serverName")
            TunnelState.status.value = VpnStatus.Connected
        } catch (e: Exception) {
            stopCore()
            TunnelState.error.value = e.message?.takeIf { it.isNotBlank() } ?: "Failed to start connection"
            TunnelState.status.value = VpnStatus.Disconnected
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** Xray needs a 32-byte URL-safe Base64 (no padding) XUDP base key; generated once. */
    private fun xudpBaseKey(): String {
        val prefs = getSharedPreferences("core", MODE_PRIVATE)
        val flags = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        prefs.getString("xudp_key", null)?.let { saved ->
            try {
                if (Base64.decode(saved, flags).size == 32 && !saved.contains("=")) return saved
            } catch (_: Exception) {}
        }
        val key = Base64.encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) }, flags)
        prefs.edit().putString("xudp_key", key).apply()
        return key
    }

    private fun stopCore() {
        running = false
        try { core?.stopLoop() } catch (_: Exception) {}
        core = null
        try { tun?.close() } catch (_: Exception) {}
        tun = null
    }

    private fun stopTunnel() {
        TunnelState.status.value = VpnStatus.Disconnecting
        stopCore()
        TunnelState.status.value = VpnStatus.Disconnected
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopTunnel()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopCore()
        if (TunnelState.status.value != VpnStatus.Disconnected) TunnelState.status.value = VpnStatus.Disconnected
        super.onDestroy()
    }

    private fun updateNotification(text: String) {
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text))
        } catch (_: Exception) {}
    }

    private fun notification(text: String): Notification {
        val channel = "on_tunnel_vpn"
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "VPN status", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_vpn)
            .setContentTitle("ON Tunnel VPN")
            .setContentText(text)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START = "com.ontunnel.vpn.START"
        const val ACTION_STOP = "com.ontunnel.vpn.STOP"
        const val EXTRA_CONFIG = "config"
        const val EXTRA_NAME = "name"
        const val NOTIFICATION_ID = 7001
        private const val TEST_URL = "https://www.google.com/generate_204"
        private const val TEST_TIMEOUT_MS = 30_000L

        @Volatile
        var running: Boolean = false
    }
}
