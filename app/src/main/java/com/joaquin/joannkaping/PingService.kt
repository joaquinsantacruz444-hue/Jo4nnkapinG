package com.joaquin.joannkaping

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.random.Random

class PingService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    @Volatile private var running = false
    @Volatile private var pauseUntil = 0L
    private var salida: FileOutputStream? = null
    private val sesiones = ConcurrentHashMap<String, DatagramSocket>()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "STOP" -> { stopVpn(); stopSelf(); return START_NOT_STICKY }
            "PAUSE" -> {
                val ms = intent.getLongExtra("duration", 0L)
                if (!running) thread { establecer() }
                if (ms <= 0L) { pauseUntil = 0L; return START_STICKY }
                val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
                val activa = prefs.getString("escena_activa", "") ?: ""
                var duracion = ms
                if (activa.isNotEmpty()) {
                    val prob = maxOf(
                        prefs.getInt("esc_subida_pau_prob", 0),
                        prefs.getInt("esc_subida_per_aleatoria", 0))
                    if (prob in 1..99 && Random.nextInt(100) >= prob) return START_STICKY
                    val durPausa = prefs.getInt("esc_subida_pau_duracion", 0)
                    if (durPausa > 0) duracion = durPausa.toLong()
                    val retardo = prefs.getInt("esc_subida_ret_base", 0)
                    if (retardo > 0) duracion = retardo.toLong()
                }
                pauseUntil = System.currentTimeMillis() + duracion
                return START_STICKY
            }
        }
        if (!running) thread { establecer() }
        return START_STICKY
    }

    @Synchronized
    private fun establecer() {
        if (running) return
        val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
        val apps = prefs.getStringSet("apps", emptySet()) ?: emptySet()
        val builder = Builder()
            .setSession("JoannkaPing")
            .addAddress("10.0.0.2", 32)
            .addDnsServer("8.8.8.8")
            .addRoute("0.0.0.0", 0)
            .setMtu(1500)
            .setBlocking(true)
        for (app in apps) {
            try { builder.addAllowedApplication(app) } catch (e: Exception) {}
        }
        vpnInterface = try { builder.establish() } catch (e: Exception) { null }
        val fd = vpnInterface ?: return
        running = true
        salida = FileOutputStream(fd.fileDescriptor)
        val input = FileInputStream(fd.fileDescriptor)
        val buffer = ByteArray(32767)
        while (running) {
            val length = try { input.read(buffer) } catch (e: Exception) { break }
            if (length <= 0) continue
            val paquete = buffer.copyOf(length)
            procesar(paquete)
        }
    }

    private fun procesar(p: ByteArray) {
        if (p.size < 28) return
        val version = (p[0].toInt() shr 4) and 0xF
        if (version != 4) return
        val ihl = (p[0].toInt() and 0xF) * 4
        if (p[9].toInt() != 17) return // solo UDP, que es lo del juego
        val srcIp = p.copyOfRange(12, 16)
        val dstIp = p.copyOfRange(16, 20)
        val srcPort = ((p[ihl].toInt() and 0xFF) shl 8) or (p[ihl + 1].toInt() and 0xFF)
        val dstPort = ((p[ihl + 2].toInt() and 0xFF) shl 8) or (p[ihl + 3].toInt() and 0xFF)
        val udpLen = ((p[ihl + 4].toInt() and 0xFF) shl 8) or (p[ihl + 5].toInt() and 0xFF)
        val datosLen = udpLen - 8
        if (datosLen < 0 || ihl + 8 + datosLen > p.size) return
        val datos = p.copyOfRange(ihl + 8, ihl + 8 + datosLen)
        val clave = "$srcPort-${dstIp.joinToString(".") { (it.toInt() and 0xFF).toString() }}-$dstPort"

        var socket = sesiones[clave]
        if (socket == null || socket.isClosed) {
            socket = DatagramSocket()
            protect(socket)
            sesiones[clave] = socket
            val s = socket
            thread {
                val buf = ByteArray(32767)
                while (running && !s.isClosed) {
                    try {
                        val resp = DatagramPacket(buf, buf.size)
                        s.receive(resp)
                        val respuesta = armarPaquete(
                            dstIp, srcIp, dstPort, srcPort,
                            buf.copyOf(resp.length))
                        synchronized(this) { salida?.write(respuesta) }
                    } catch (e: Exception) { break }
                }
            }
        }
        val s = socket
        val enviar = {
            try {
                s.send(DatagramPacket(
                    datos, datos.size,
                    InetAddress.getByAddress(dstIp), dstPort))
            } catch (e: Exception) {}
        }
        val falta = pauseUntil - System.currentTimeMillis()
        if (falta > 0) {
            thread { Thread.sleep(falta); enviar() }
        } else enviar()
    }

    private fun armarPaquete(
        srcIp: ByteArray, dstIp: ByteArray,
        srcPort: Int, dstPort: Int, datos: ByteArray
    ): ByteArray {
        val total = 20 + 8 + datos.size
        val p = ByteArray(total)
        p[0] = 0x45
        p[2] = (total shr 8).toByte(); p[3] = total.toByte()
        p[8] = 64; p[9] = 17
        System.arraycopy(srcIp, 0, p, 12, 4)
        System.arraycopy(dstIp, 0, p, 16, 4)
        var suma = 0
        var i = 0
        while (i < 20) {
            suma += ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF)
            i += 2
        }
        while (suma shr 16 != 0) suma = (suma and 0xFFFF) + (suma shr 16)
        val checksum = suma.inv() and 0xFFFF
        p[10] = (checksum shr 8).toByte(); p[11] = checksum.toByte()
        p[20] = (srcPort shr 8).toByte(); p[21] = srcPort.toByte()
        p[22] = (dstPort shr 8).toByte(); p[23] = dstPort.toByte()
        val udpLen = 8 + datos.size
        p[24] = (udpLen shr 8).toByte(); p[25] = udpLen.toByte()
        // checksum UDP en 0, válido en IPv4
        System.arraycopy(datos, 0, p, 28, datos.size)
        return p
    }

    private fun stopVpn() {
        running = false
        pauseUntil = 0L
        for (s in sesiones.values) try { s.close() } catch (e: Exception) {}
        sesiones.clear()
        try { vpnInterface?.close() } catch (e: Exception) {}
        vpnInterface = null
    }

    override fun onRevoke() { stopVpn(); super.onRevoke() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }
}
