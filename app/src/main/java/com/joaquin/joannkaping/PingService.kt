package com.joaquin.joannkaping

import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.Toast
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.random.Random

class PingService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)
    @Volatile private var pauseUntil = 0L
    @Volatile private var impairUntil = 0L
    private var salida: FileOutputStream? = null
    private val candadoSalida = Any()
    private val udpSesiones = ConcurrentHashMap<String, DatagramSocket>()
    private val tcpSesiones = ConcurrentHashMap<String, TcpSesion>()

    @Volatile private var retardoImpair = 0L
    @Volatile private var perdidaImpair = 0L

    class TcpSesion(
        val srcIp: ByteArray, val dstIp: ByteArray,
        val srcPort: Int, val dstPort: Int,
        var clientSeq: Long
    ) {
        val socket = Socket()
        var serverSeq: Long = Random.nextInt(100000, 2000000000).toLong()
        var serverNext: Long = serverSeq + 1
        var esperado: Long = clientSeq
        @Volatile var conectado = false
        val pendientes = mutableListOf<ByteArray>()
    }

    private fun numeroEnTexto(textoOriginal: String, palabras: List<String>): Long {
        val texto = textoOriginal.lowercase()
        var mayor = 0L
        for (palabra in palabras) {
            var i = texto.indexOf(palabra)
            while (i >= 0) {
                val resto = texto.substring(i + palabra.length).take(40)
                val n = Regex("\\d+").find(resto)?.value?.toLongOrNull()
                if (n != null && n in 1..60000 && n > mayor) mayor = n
                i = texto.indexOf(palabra, i + 1)
            }
        }
        return mayor
    }

    private fun buscarValor(palabras: List<String>): Long {
        var mayor = 0L
        try {
            val carpeta = File(applicationInfo.dataDir, "shared_prefs")
            val nombres = carpeta.listFiles()
                ?.map { it.name.removeSuffix(".xml") } ?: listOf("joannka")
            for (nombre in nombres) {
                val prefs = getSharedPreferences(nombre, MODE_PRIVATE)
                for ((clave, valor) in prefs.all) {
                    val k = clave.lowercase()
                    val numero: Long? = when (valor) {
                        is Int -> valor.toLong()
                        is Long -> valor
                        is Float -> valor.toLong()
                        is String -> valor.toLongOrNull()
                        else -> null
                    }
                    if (numero != null && numero in 1..60000 &&
                        palabras.any { k.contains(it) } && numero > mayor) mayor = numero
                    if (valor is String && valor.length > 10) {
                        val n = numeroEnTexto(valor, palabras)
                        if (n > mayor) mayor = n
                    }
                }
            }
        } catch (e: Exception) {}
        try {
            filesDir.walkTopDown().maxDepth(3)
                .filter { it.isFile && it.length() in 1..500000 }
                .forEach { archivo ->
                    try {
                        val n = numeroEnTexto(archivo.readText(), palabras)
                        if (n > mayor) mayor = n
                    } catch (e: Exception) {}
                }
        } catch (e: Exception) {}
        return mayor
    }

    private fun leerImpair() {
        retardoImpair = buscarValor(
            listOf("retardo", "delay", "latencia", "latency", "ret_base", "retbase"))
        perdidaImpair = buscarValor(
            listOf("perdida", "pérdida", "loss", "per_aleatoria", "perdida_aleatoria"))
            .coerceIn(0L, 100L)
        if (retardoImpair == 0L && perdidaImpair == 0L) {
            retardoImpair = 1000L
        }
    }

    private fun impairActivo() = System.currentTimeMillis() < impairUntil

    private fun sePierde(): Boolean =
        impairActivo() && perdidaImpair > 0 && Random.nextInt(100) < perdidaImpair

    private fun retrasoTotal(): Long {
        val faltaPausa = pauseUntil - System.currentTimeMillis()
        val dePausa = if (faltaPausa > 0) faltaPausa else 0L
        val deImpair = if (impairActivo()) retardoImpair else 0L
        return dePausa + deImpair
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "STOP" -> { stopVpn(); stopSelf(); return START_NOT_STICKY }
            "PAUSE" -> {
                val ms = intent.getLongExtra("duration", 0L)
                if (!running.get()) thread { establecer() }
                if (ms <= 0L) {
                    pauseUntil = 0L; impairUntil = 0L
                    return START_STICKY
                }
                leerImpair()
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        this,
                        "Impair: retardo=$retardoImpair perdida=$perdidaImpair tiempo=$ms",
                        Toast.LENGTH_LONG
                    ).show()
                }
                if (retardoImpair > 0 || perdidaImpair > 0) {
                    impairUntil = System.currentTimeMillis() + ms
                    pauseUntil = 0L
                } else {
                    pauseUntil = System.currentTimeMillis() + ms
                    impairUntil = 0L
                }
                return START_STICKY
            }
        }
        if (!running.get()) thread { establecer() }
        return START_STICKY
    }

    private fun establecer() {
        if (!running.compareAndSet(false, true)) return
        val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
        val apps = prefs.getStringSet("apps", emptySet()) ?: emptySet()
        val builder = Builder()
            .setSession("JoannkaPing")
            .addAddress("10.0.0.2", 32)
            .addDnsServer("8.8.8.8")
            .addRoute("0.0.0.0", 0)
            .setMtu(1500)
            .setBlocking(true)
        if (apps.isEmpty()) {
            try { builder.addDisallowedApplication(packageName) } catch (e: Exception) {}
        } else {
            for (app in apps) {
                try { builder.addAllowedApplication(app) } catch (e: Exception) {}
            }
        }
        vpnInterface = try { builder.establish() } catch (e: Exception) { null }
        val fd = vpnInterface ?: run { running.set(false); return }
        salida = FileOutputStream(fd.fileDescriptor)
        val input = FileInputStream(fd.fileDescriptor)
        val buffer = ByteArray(32767)
        while (running.get()) {
            val length = try { input.read(buffer) } catch (e: Exception) { break }
            if (length <= 0) continue
            procesar(buffer.copyOf(length))
        }
    }

    private fun procesar(p: ByteArray) {
        if (p.size < 20) return
        if (((p[0].toInt() shr 4) and 0xF) != 4) return
        val ihl = (p[0].toInt() and 0xF) * 4
        val totalLen = ((p[2].toInt() and 0xFF) shl 8) or (p[3].toInt() and 0xFF)
        val fin = minOf(totalLen, p.size)
        when (p[9].toInt()) {
            1 -> procesarIcmp(p, ihl, fin)
            17 -> procesarUdp(p, ihl, fin)
            6 -> procesarTcp(p, ihl, fin)
        }
    }

    private fun procesarIcmp(p: ByteArray, ihl: Int, fin: Int) {
        if (fin < ihl + 8) return
        if (p[ihl].toInt() != 8) return
        val srcIp = p.copyOfRange(12, 16); val dstIp = p.copyOfRange(16, 20)
        val icmp = p.copyOfRange(ihl, fin)
        icmp[0] = 0
        icmp[2] = 0; icmp[3] = 0
        val cs = checksum(icmp, 0, icmp.size)
        icmp[2] = (cs shr 8).toByte(); icmp[3] = cs.toByte()
        val retraso = retrasoTotal()
        if (retraso > 0) thread {
            Thread.sleep(retraso)
            escribir(armarIp(dstIp, srcIp, 1, icmp))
        } else escribir(armarIp(dstIp, srcIp, 1, icmp))
    }

    private fun ipStr(ip: ByteArray) = ip.joinToString(".") { (it.toInt() and 0xFF).toString() }
    private fun puerto(p: ByteArray, o: Int) =
        ((p[o].toInt() and 0xFF) shl 8) or (p[o + 1].toInt() and 0xFF)

    private fun procesarUdp(p: ByteArray, ihl: Int, fin: Int) {
        if (fin < ihl + 8) return
        val srcIp = p.copyOfRange(12, 16); val dstIp = p.copyOfRange(16, 20)
        val srcPort = puerto(p, ihl); val dstPort = puerto(p, ihl + 2)
        val datos = p.copyOfRange(ihl + 8, fin)
        val clave = "$srcPort-${ipStr(dstIp)}-$dstPort"
        var socket = udpSesiones[clave]
        if (socket == null || socket.isClosed) {
            socket = DatagramSocket()
            try { socket.receiveBufferSize = 1024 * 1024 } catch (e: Exception) {}
            try { socket.sendBufferSize = 1024 * 1024 } catch (e: Exception) {}
            protect(socket); udpSesiones[clave] = socket
            val s = socket
            thread {
                val buf = ByteArray(32767)
                while (running.get() && !s.isClosed) {
                    try {
                        val resp = DatagramPacket(buf, buf.size); s.receive(resp)
                        val respuesta = buf.copyOf(resp.length)
                        if (srcPort != 53 && sePierde()) continue
                        val retraso = if (srcPort == 53) 0L else retrasoTotal()
                        if (retraso > 0) thread {
                            Thread.sleep(retraso)
                            escribir(armarUdp(dstIp, srcIp, dstPort, srcPort, respuesta))
                        } else escribir(armarUdp(dstIp, srcIp, dstPort, srcPort, respuesta))
                    } catch (e: Exception) { break }
                }
            }
        }
        if (dstPort != 53 && sePierde()) return
        val s = socket
        val enviar = {
            try { s.send(DatagramPacket(datos, datos.size, InetAddress.getByAddress(dstIp), dstPort)) }
            catch (e: Exception) {}
        }
        val retraso = if (dstPort == 53) 0L else retrasoTotal()
        if (retraso > 0) thread { Thread.sleep(retraso); enviar() } else enviar()
    }

    private fun procesarTcp(p: ByteArray, ihl: Int, fin: Int) {
        if (fin < ihl + 20) return
        val srcIp = p.copyOfRange(12, 16); val dstIp = p.copyOfRange(16, 20)
        val srcPort = puerto(p, ihl); val dstPort = puerto(p, ihl + 2)
        val seq = leer32(p, ihl + 4)
        val offset = ((p[ihl + 12].toInt() shr 4) and 0xF) * 4
        val flags = p[ihl + 13].toInt() and 0xFF
        val datosInicio = ihl + offset
        var datos = if (fin > datosInicio) p.copyOfRange(datosInicio, fin) else ByteArray(0)
        val clave = "$srcPort-${ipStr(dstIp)}-$dstPort"
        val syn = flags and 0x02 != 0; val ackF = flags and 0x10 != 0
        val finF = flags and 0x01 != 0; val rstF = flags and 0x04 != 0

        if (rstF) { tcpSesiones.remove(clave)?.let { try { it.socket.close() } catch (e: Exception) {} }; return }

        if (syn && !ackF) {
            var sesion = tcpSesiones[clave]
            if (sesion == null) {
                sesion = TcpSesion(srcIp, dstIp, srcPort, dstPort, seq + 1)
                tcpSesiones[clave] = sesion
                val s = sesion
                thread {
                    try {
                        protect(s.socket)
                        s.socket.tcpNoDelay = true
                        s.socket.connect(InetSocketAddress(InetAddress.getByAddress(dstIp), dstPort), 10000)
                        s.conectado = true
                        enviarTcp(s, 0x12, ByteArray(0))
                        synchronized(s.pendientes) {
                            for (d in s.pendientes) s.socket.getOutputStream().write(d)
                            s.socket.getOutputStream().flush()
                            s.pendientes.clear()
                        }
                        val entrada = s.socket.getInputStream()
                        val buf = ByteArray(1400)
                        while (running.get() && !s.socket.isClosed) {
                            val n = entrada.read(buf)
                            if (n < 0) break
                            val pedazo = buf.copyOf(n)
                            val retraso = retrasoTotal()
                            if (retraso > 0) {
                                val seqActual = s.serverNext
                                thread {
                                    Thread.sleep(retraso)
                                    escribir(armarTcp(s.dstIp, s.srcIp, s.dstPort, s.srcPort,
                                        seqActual, s.clientSeq, 0x18, pedazo))
                                }
                            } else enviarTcp(s, 0x18, pedazo)
                            s.serverNext += n
                        }
                        enviarTcp(s, 0x11, ByteArray(0))
                        s.serverNext += 1
                    } catch (e: Exception) {
                        enviarTcp(s, 0x14, ByteArray(0))
                    }
                }
            } else if (sesion.conectado) {
                enviarTcp(sesion, 0x12, ByteArray(0))
            }
            return
        }

        val sesion = tcpSesiones[clave] ?: return
        if (datos.isNotEmpty()) {
            synchronized(sesion) {
                if (seq + datos.size <= sesion.esperado) {
                    enviarTcp(sesion, 0x10, ByteArray(0)); return
                }
                if (seq > sesion.esperado) {
                    enviarTcp(sesion, 0x10, ByteArray(0)); return
                }
                if (seq < sesion.esperado) {
                    datos = datos.copyOfRange((sesion.esperado - seq).toInt(), datos.size)
                }
                sesion.esperado += datos.size
                sesion.clientSeq = sesion.esperado
            }
            val datosFinales = datos
            val escribirDatos = {
                try {
                    if (sesion.conectado) {
                        sesion.socket.getOutputStream().write(datosFinales)
                        sesion.socket.getOutputStream().flush()
                    } else synchronized(sesion.pendientes) { sesion.pendientes.add(datosFinales) }
                } catch (e: Exception) {}
                enviarTcp(sesion, 0x10, ByteArray(0))
            }
            val retraso = retrasoTotal()
            if (retraso > 0) thread { Thread.sleep(retraso); escribirDatos() } else escribirDatos()
        }
        if (finF) {
            sesion.clientSeq = sesion.esperado + 1
            enviarTcp(sesion, 0x10, ByteArray(0))
            try { sesion.socket.shutdownOutput() } catch (e: Exception) {}
        }
    }

    private fun enviarTcp(s: TcpSesion, flags: Int, datos: ByteArray) {
        val seq = if (flags and 0x02 != 0) s.serverSeq else s.serverNext
        escribir(armarTcp(s.dstIp, s.srcIp, s.dstPort, s.srcPort, seq, s.clientSeq, flags, datos))
    }

    private fun escribir(paquete: ByteArray) {
        synchronized(candadoSalida) { try { salida?.write(paquete) } catch (e: Exception) {} }
    }

    private fun leer32(p: ByteArray, o: Int): Long =
        ((p[o].toLong() and 0xFF) shl 24) or ((p[o + 1].toLong() and 0xFF) shl 16) or
        ((p[o + 2].toLong() and 0xFF) shl 8) or (p[o + 3].toLong() and 0xFF)

    private fun armarIp(srcIp: ByteArray, dstIp: ByteArray, proto: Int, payload: ByteArray): ByteArray {
        val total = 20 + payload.size
        val p = ByteArray(total)
        p[0] = 0x45; p[2] = (total shr 8).toByte(); p[3] = total.toByte()
        p[8] = 64; p[9] = proto.toByte()
        System.arraycopy(srcIp, 0, p, 12, 4); System.arraycopy(dstIp, 0, p, 16, 4)
        val cs = checksum(p, 0, 20)
        p[10] = (cs shr 8).toByte(); p[11] = cs.toByte()
        System.arraycopy(payload, 0, p, 20, payload.size)
        return p
    }

    private fun armarUdp(srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dstPort: Int, datos: ByteArray): ByteArray {
        val u = ByteArray(8 + datos.size)
        u[0] = (srcPort shr 8).toByte(); u[1] = srcPort.toByte()
        u[2] = (dstPort shr 8).toByte(); u[3] = dstPort.toByte()
        u[4] = (u.size shr 8).toByte(); u[5] = u.size.toByte()
        System.arraycopy(datos, 0, u, 8, datos.size)
        return armarIp(srcIp, dstIp, 17, u)
    }

    private fun armarTcp(
        srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dstPort: Int,
        seq: Long, ack: Long, flags: Int, datos: ByteArray
    ): ByteArray {
        val esSyn = flags and 0x02 != 0
        val cabecera = if (esSyn) 24 else 20
        val t = ByteArray(cabecera + datos.size)
        t[0] = (srcPort shr 8).toByte(); t[1] = srcPort.toByte()
        t[2] = (dstPort shr 8).toByte(); t[3] = dstPort.toByte()
        for (i in 0..3) t[4 + i] = (seq shr (24 - i * 8)).toByte()
        for (i in 0..3) t[8 + i] = (ack shr (24 - i * 8)).toByte()
        t[12] = ((cabecera / 4) shl 4).toByte(); t[13] = flags.toByte()
        t[14] = 0xFF.toByte(); t[15] = 0xFF.toByte()
        if (esSyn) { t[20] = 2; t[21] = 4; t[22] = 0x05; t[23] = 0xB4.toByte() }
        System.arraycopy(datos, 0, t, cabecera, datos.size)
        val pseudo = ByteArray(12 + t.size)
        System.arraycopy(srcIp, 0, pseudo, 0, 4); System.arraycopy(dstIp, 0, pseudo, 4, 4)
        pseudo[9] = 6; pseudo[10] = (t.size shr 8).toByte(); pseudo[11] = t.size.toByte()
        System.arraycopy(t, 0, pseudo, 12, t.size)
        val cs = checksum(pseudo, 0, pseudo.size)
        t[16] = (cs shr 8).toByte(); t[17] = cs.toByte()
        return armarIp(srcIp, dstIp, 6, t)
    }

    private fun checksum(p: ByteArray, inicio: Int, largo: Int): Int {
        var suma = 0L; var i = inicio; val fin = inicio + largo
        while (i + 1 < fin) {
            suma += ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF); i += 2
        }
        if (i < fin) suma += (p[i].toInt() and 0xFF) shl 8
        while (suma shr 16 != 0L) suma = (suma and 0xFFFF) + (suma shr 16)
        return (suma.inv() and 0xFFFF).toInt()
    }

    private fun stopVpn() {
        running.set(false); pauseUntil = 0L; impairUntil = 0L
        for (s in udpSesiones.values) try { s.close() } catch (e: Exception) {}
        for (s in tcpSesiones.values) try { s.socket.close() } catch (e: Exception) {}
        udpSesiones.clear(); tcpSesiones.clear()
        try { vpnInterface?.close() } catch (e: Exception) {}
        vpnInterface = null
    }

    override fun onRevoke() { stopVpn(); super.onRevoke() }
    override fun onDestroy() { stopVpn(); super.onDestroy() }
}
