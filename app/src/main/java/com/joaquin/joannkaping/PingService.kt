package com.joaquin.joannkaping

import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import kotlin.concurrent.thread
import kotlin.random.Random

class PingService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile private var running = false
    @Volatile private var generacion = 0
    private val handler = Handler(Looper.getMainLooper())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "STOP" -> { stopVpn(); stopSelf(); return START_NOT_STICKY }
            "PAUSE" -> {
                val ms = intent.getLongExtra("duration", 0L)
                if (ms <= 0L) {
                    handler.removeCallbacksAndMessages(null)
                    thread { establecer(false) }
                } else {
                    val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
                    val activa = prefs.getString("escena_activa", "") ?: ""
                    var bloquear = true
                    var duracion = ms
                    if (activa.isNotEmpty()) {
                        val probPausa = prefs.getInt("esc_subida_pau_prob", 0)
                        val perdida = prefs.getInt("esc_subida_per_aleatoria", 0)
                        val prob = maxOf(probPausa, perdida)
                        if (prob in 1..99) bloquear = Random.nextInt(100) < prob
                        val durPausa = prefs.getInt("esc_subida_pau_duracion", 0)
                        if (durPausa > 0) duracion = durPausa.toLong()
                    }
                    if (bloquear) {
                        thread { establecer(true) }
                        handler.removeCallbacksAndMessages(null)
                        if (duracion < 86400000L) {
                            handler.postDelayed({
                                if (running) thread { establecer(false) }
                            }, duracion)
                        }
                    }
                }
                return START_STICKY
            }
        }
        if (!running) thread { establecer(false) }
        return START_STICKY
    }

    @Synchronized
    private fun establecer(bloquear: Boolean) {
        val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
        val apps = prefs.getStringSet("apps", emptySet()) ?: emptySet()
        generacion++
        val miGen = generacion
        try { vpnInterface?.close() } catch (e: Exception) {}
        val builder = Builder()
            .setSession("JoannkaPing")
            .addAddress("10.0.0.2", 32)
            .addAddress("fd00::2", 128)
            .addDnsServer("8.8.8.8")
            .setMtu(1500)
        for (app in apps) {
            try { builder.addAllowedApplication(app) } catch (e: Exception) {}
        }
        if (bloquear) {
            builder.addRoute("0.0.0.0", 0)
            builder.addRoute("::", 0)
        }
        vpnInterface = try { builder.establish() } catch (e: Exception) { null }
        running = true
        val fd = vpnInterface ?: return
        thread {
            val input = FileInputStream(fd.fileDescriptor)
            val buffer = ByteArray(32767)
            while (running && miGen == generacion) {
                try {
                    val length = input.read(buffer)
                    if (length <= 0) Thread.sleep(50)
                } catch (e: Exception) { break }
            }
        }
    }

    private fun stopVpn() {
        running = false
        generacion++
        handler.removeCallbacksAndMessages(null)
        try { vpnInterface?.close() } catch (e: Exception) {}
        vpnInterface = null
    }

    override fun onRevoke() { stopVpn(); super.onRevoke() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }
}    
