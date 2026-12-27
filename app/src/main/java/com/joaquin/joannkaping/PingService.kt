package com.joaquin.joannkaping

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import kotlin.concurrent.thread

class PingService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopVpn()
            stopSelf()
            return START_NOT_STICKY
        }
        startVpn()
        return START_STICKY
    }

    private fun startVpn() {
        if (running) return
        vpnInterface = Builder()
            .setSession("JoannkaPing")
            .addAddress("10.0.0.2", 32)
            .addDnsServer("8.8.8.8")
            .setMtu(1500)
            .establish()
        running = true
        val fd = vpnInterface ?: return
        thread {
            val input = FileInputStream(fd.fileDescriptor)
            val buffer = ByteArray(32767)
            while (running) {
                try {
                    val length = input.read(buffer)
                    if (length <= 0) Thread.sleep(50)
                } catch (e: Exception) {
                    break
                }
            }
        }
    }

    private fun stopVpn() {
        running = false
        try { vpnInterface?.close() } catch (e: Exception) {}
        vpnInterface = null
    }

    override fun onRevoke() {
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }
}
