package com.joaquin.joannkaping

import android.content.Intent
import android.net.VpnService
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.Toast
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.random.Random

class PingService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private val running = AtomicBoolean(false)

    @Volatile private var pausaSubidaHasta = 0L
    @Volatile private var pausaBajadaHasta = 0L
    @Volatile private var impairUntil = 0L
    @Volatile private var impairInicio = 0L
    @Volatile private var ghostUntil = 0L
    @Volatile private var soltandoGhost = false

    private val colaGhost = ConcurrentLinkedQueue<() -> Unit>()
    private val maxPaquetesGhost = 25
    private val pausaSaltitoMs = 45L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val finGhostRunnable = Runnable {
        if (System.currentTimeMillis() >= ghostUntil && ghostUntil > 0L) {
            soltarGhost()
        }
    }

    private var salida: FileOutputStream? = null
    private val candadoSalida = Any()
    private val udpSesiones = ConcurrentHashMap<String, DatagramSocket>()
    private val tcpSesiones = ConcurrentHashMap<String, TcpSesion>()

    private class ConfigDir {
        @Volatile var retBase = 0L
        @Volatile var retVar = 0L
        @Volatile var picoProb = 0
        @Volatile var picoDur = 0L
        @Volatile var picoHasta = 0L

        @Volatile var perAleatoria = 0
        @Volatile var perConsecutiva = 0
        @Volatile var perDuracion = 0L
        @Volatile var perHasta = 0L
        @Volatile var perPaso = 0
        val contadorPaso = AtomicInteger(0)

        @Volatile var pauProb = 0
        @Volatile var pauDuracion = 0L
        @Volatile var pauHasta = 0L

        @Volatile var velLimiteKbps = 0L
        @Volatile var velColaMs = 0L
        @Volatile var velCongestion = 0
        val ventanaTiempo = AtomicLong(0L)
        val bytesVentana = AtomicLong(0L)

        @Volatile var reoProb = 0
        @Volatile var reoVentana = 0
        @Volatile var dupProb = 0

        @Volatile var cicloActivoMs = 0L
        @Volatile var cicloDescansoMs = 0L

        @Volatile var retenerUdp = false
        @Volatile var buferMax = 85

        @Volatile var protocolos: Set<String> = emptySet()
        @Volatile var ipFiltro = ""
        @Volatile var puertoMin = 0
        @Volatile var puertoMax = 65535
        @Volatile var tamMin = 0
        @Volatile var tamMax = 65535
        @Volatile var modoExcepto = false
    }

    private val cfgSubida = ConfigDir()
    private val cfgBajada = ConfigDir()

    private class ColaOrdenada {
        private val cola = LinkedBlockingQueue<Pair<Long, () -> Unit>>()
        @Volatile private var activa = false

        fun iniciar() {
            if (activa) return
            activa = true
            thread {
                while (activa) {
                    try {
                        val (cuando, accion) = cola.take()
                        val falta = cuando - System.currentTimeMillis()
                        if (falta > 0) Thread.sleep(falta)
                        accion()
                    } catch (e: Exception) {}
                }
            }
        }

        fun encolar(retrasoMs: Long, accion: () -> Unit) {
            iniciar()
            cola.put(System.currentTimeMillis() + retrasoMs to accion)
        }

        fun limpiar() {
            cola.clear()
        }
    }

    private val colaSubida = ColaOrdenada()
    private val colaBajada = ColaOrdenada()

    class TcpSesion(
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        var clientSeq: Long
    ) {
        val socket = Socket()
        var serverSeq: Long = Random.nextInt(100000, 2000000000).toLong()
        var serverNext: Long = serverSeq + 1
        var esperado: Long = clientSeq
        @Volatile var clientAck: Long = serverNext
        @Volatile var clientWindow: Int = 65535
        @Volatile var windowScale: Int = 0
        @Volatile var conectado = false
        val pendientes = mutableListOf<ByteArray>()
    }

    private fun impairActivo() = System.currentTimeMillis() < impairUntil
    private fun ghostActivo() = System.currentTimeMillis() < ghostUntil
        private fun cargarConfigDir(
        prefs: android.content.SharedPreferences,
        prefPrefix: String,
        dir: String,
        cfg: ConfigDir
    ) {
        cfg.retBase = prefs.getInt("${prefPrefix}${dir}_ret_base", 0).toLong()
        cfg.retVar = prefs.getInt("${prefPrefix}${dir}_ret_var", 0).toLong()
        cfg.picoProb = prefs.getInt("${prefPrefix}${dir}_ret_pico_prob", 0)
        cfg.picoDur = prefs.getInt("${prefPrefix}${dir}_ret_pico_dur", 0).toLong()
        cfg.picoHasta = 0L

        cfg.perAleatoria = prefs.getInt("${prefPrefix}${dir}_per_aleatoria", 0)
        cfg.perConsecutiva = prefs.getInt("${prefPrefix}${dir}_per_consecutiva", 0)
        cfg.perDuracion = prefs.getInt("${prefPrefix}${dir}_per_duracion", 0).toLong()
        cfg.perHasta = 0L
        cfg.perPaso = prefs.getInt("${prefPrefix}${dir}_per_paso", 0)
        cfg.contadorPaso.set(0)

        cfg.pauProb = prefs.getInt("${prefPrefix}${dir}_pau_prob", 0)
        cfg.pauDuracion = prefs.getInt("${prefPrefix}${dir}_pau_duracion", 0).toLong()
        cfg.pauHasta = 0L

        cfg.velLimiteKbps = prefs.getInt("${prefPrefix}${dir}_vel_limite", 0).toLong()
        cfg.velColaMs = prefs.getInt("${prefPrefix}${dir}_vel_cola", 0).toLong()
        cfg.velCongestion = prefs.getInt("${prefPrefix}${dir}_vel_congestion", 0)
        cfg.ventanaTiempo.set(0L)
        cfg.bytesVentana.set(0L)

        cfg.reoProb = prefs.getInt("${prefPrefix}${dir}_reo_prob", 0)
        cfg.reoVentana = prefs.getInt("${prefPrefix}${dir}_reo_ventana", 0)
        cfg.dupProb = prefs.getInt("${prefPrefix}${dir}_reo_duplicacion", 0)

        cfg.cicloActivoMs = prefs.getInt("${prefPrefix}${dir}_ciclo_activo", 0) * 1000L
        cfg.cicloDescansoMs = prefs.getInt("${prefPrefix}${dir}_ciclo_descanso", 0) * 1000L

        cfg.retenerUdp = prefs.getBoolean("${prefPrefix}${dir}_retener_udp", false)
        val buferStr = prefs.getString("${prefPrefix}${dir}_bufer", "") ?: ""
        cfg.buferMax = when {
            buferStr.contains("Pequeña") -> 25
            buferStr.contains("Grande") -> 180
            else -> 85
        }

        val protStr = prefs.getString("${prefPrefix}${dir}_protocolo", "") ?: ""
        cfg.protocolos = protStr.split(",").map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
        cfg.ipFiltro = (prefs.getString("${prefPrefix}${dir}_ip", "") ?: "").trim()

        val pStr = (prefs.getString("${prefPrefix}${dir}_puerto", "") ?: "").trim()
        if (pStr.contains("-")) {
            val partes = pStr.split("-")
            cfg.puertoMin = partes.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
            cfg.puertoMax = partes.getOrNull(1)?.trim()?.toIntOrNull() ?: 65535
        } else {
            val pUnico = pStr.toIntOrNull()
            cfg.puertoMin = pUnico ?: 0
            cfg.puertoMax = pUnico ?: 65535
        }

        val tMin = prefs.getInt("${prefPrefix}${dir}_tam_min", 0)
        val tMax = prefs.getInt("${prefPrefix}${dir}_tam_max", 0)
        cfg.tamMin = tMin
        cfg.tamMax = if (tMax > 0) tMax else 65535
        cfg.modoExcepto = prefs.getBoolean("${prefPrefix}${dir}_modo_excepto", false)
    }

    private fun enFaseActivaCiclo(cfg: ConfigDir, ahora: Long): Boolean {
        if (cfg.cicloActivoMs <= 0L || cfg.cicloDescansoMs <= 0L) return true
        val totalCiclo = cfg.cicloActivoMs + cfg.cicloDescansoMs
        val pos = (ahora - impairInicio) % totalCiclo
        return pos < cfg.cicloActivoMs
    }

    private fun coincideIp(filtro: String, ipRemota: String): Boolean {
        if (filtro.isEmpty()) return true
        val base = filtro.substringBefore("/")
        return ipRemota == base || ipRemota.startsWith(base.substringBeforeLast(".") + ".")
    }

    private fun coincideFiltro(cfg: ConfigDir, proto: String, ipRemota: String, puerto: Int, tamano: Int): Boolean {
        val okProto = cfg.protocolos.isEmpty() || cfg.protocolos.contains(proto)
        val okIp = coincideIp(cfg.ipFiltro, ipRemota)
        val okPuerto = puerto in cfg.puertoMin..cfg.puertoMax
        val okTam = tamano in cfg.tamMin..cfg.tamMax
        val coincide = okProto && okIp && okPuerto && okTam
        return if (cfg.modoExcepto) !coincide else coincide
    }

    private fun evaluarPerdida(cfg: ConfigDir, proto: String, ipRemota: String, puerto: Int, tamano: Int): Boolean {
        val ahora = System.currentTimeMillis()
        if (!impairActivo() || !enFaseActivaCiclo(cfg, ahora) || !coincideFiltro(cfg, proto, ipRemota, puerto, tamano)) {
            return false
        }
        var perder = false
        if (ahora < cfg.perHasta) {
            perder = true
        } else if (cfg.perConsecutiva > 0 && Random.nextInt(100) < cfg.perConsecutiva) {
            cfg.perHasta = ahora + maxOf(cfg.perDuracion, 80L)
            perder = true
        } else if (cfg.perAleatoria > 0 && Random.nextInt(100) < cfg.perAleatoria) {
            perder = true
        }
        if (perder && cfg.perPaso > 0) {
            val cuenta = cfg.contadorPaso.incrementAndGet()
            if (cuenta >= cfg.perPaso) {
                cfg.contadorPaso.set(0)
                return false
            }
        }
        if (perder) return true

        if (cfg.velLimiteKbps > 0L) {
            val secActual = ahora / 1000L
            if (cfg.ventanaTiempo.get() != secActual) {
                cfg.ventanaTiempo.set(secActual)
                cfg.bytesVentana.set(0L)
            }
            val acumulado = cfg.bytesVentana.addAndGet(tamano.toLong())
            val maxBytes = (cfg.velLimiteKbps * 1000L) / 8L
            if (acumulado > maxBytes && cfg.velCongestion > 0 && Random.nextInt(100) < cfg.velCongestion) {
                return true
            }
        }
        return false
    }

    private fun calcularRetraso(
        cfg: ConfigDir,
        pausaHasta: Long,
        proto: String,
        ipRemota: String,
        puerto: Int,
        tamano: Int
    ): Long {
        val ahora = System.currentTimeMillis()
        val falta = pausaHasta - ahora
        val dePausa = if (falta > 0) falta else 0L
        if (!impairActivo() || !enFaseActivaCiclo(cfg, ahora) || !coincideFiltro(cfg, proto, ipRemota, puerto, tamano)) {
            return dePausa
        }

        var extra = cfg.retBase
        if (cfg.retVar > 0) {
            extra += Random.nextLong(-cfg.retVar, cfg.retVar + 1)
        }
        if (ahora < cfg.picoHasta) {
            extra += maxOf(cfg.retBase, 150L)
        } else if (cfg.picoProb > 0 && Random.nextInt(100) < cfg.picoProb) {
            cfg.picoHasta = ahora + maxOf(cfg.picoDur, 100L)
            extra += maxOf(cfg.retBase, 150L)
        }

        if (ahora < cfg.pauHasta) {
            extra += (cfg.pauHasta - ahora)
        } else if (cfg.pauProb > 0 && Random.nextInt(100) < cfg.pauProb) {
            val dur = maxOf(cfg.pauDuracion, 100L)
            cfg.pauHasta = ahora + dur
            extra += dur
        }

        if (cfg.velLimiteKbps > 0L) {
            val maxBytes = (cfg.velLimiteKbps * 1000L) / 8L
            if (cfg.bytesVentana.get() > maxBytes) {
                extra += cfg.velColaMs
            }
        }

        if (cfg.reoProb > 0 && Random.nextInt(100) < cfg.reoProb) {
            val maxVentanaMs = maxOf(cfg.reoVentana * 12L, 30L)
            extra += Random.nextLong(10L, maxVentanaMs + 1L)
        }

        return dePausa + maxOf(0L, extra)
    }

    private fun debeDuplicar(cfg: ConfigDir, proto: String, ipRemota: String, puerto: Int, tamano: Int): Boolean {
        val ahora = System.currentTimeMillis()
        return impairActivo() && enFaseActivaCiclo(cfg, ahora) && cfg.dupProb > 0 &&
            coincideFiltro(cfg, proto, ipRemota, puerto, tamano) && Random.nextInt(100) < cfg.dupProb
    }

    private fun soltarGhost() {
        ghostUntil = 0L
        mainHandler.removeCallbacks(finGhostRunnable)
        if (soltandoGhost || colaGhost.isEmpty()) return
        soltandoGhost = true
        thread {
            try {
                while (running.get()) {
                    val accion = colaGhost.poll() ?: break
                    try { accion() } catch (e: Exception) {}
                    if (colaGhost.isNotEmpty()) {
                        try { Thread.sleep(pausaSaltitoMs) } catch (e: Exception) {}
                    }
                }
            } finally {
                soltandoGhost = false
            }
        }
    }
        override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "STOP" -> {
                stopVpn()
                stopSelf()
                return START_NOT_STICKY
            }
            "PAUSE" -> {
                val ms = intent.getLongExtra("duration", 0L)
                val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
                var escena = intent.getStringExtra("escena") ?: prefs.getString("escena_activa", "") ?: ""
                if (escena.isEmpty()) escena = "__bajada"

                if (!running.get()) thread { establecer() }

                if (ms <= 0L) {
                    when (escena) {
                        "__subida" -> pausaSubidaHasta = 0L
                        "__bajada" -> pausaBajadaHasta = 0L
                        "__ambos" -> {
                            pausaSubidaHasta = 0L
                            pausaBajadaHasta = 0L
                        }
                        "__ghost" -> soltarGhost()
                        else -> impairUntil = 0L
                    }
                    return START_STICKY
                }

                val now = System.currentTimeMillis()
                val fin = now + ms
                when (escena) {
                    "__subida" -> pausaSubidaHasta = fin
                    "__bajada" -> pausaBajadaHasta = fin
                    "__ambos" -> {
                        pausaSubidaHasta = fin
                        pausaBajadaHasta = fin
                    }
                    "__ghost" -> {
                        mainHandler.removeCallbacks(finGhostRunnable)
                        colaGhost.clear()
                        soltandoGhost = false
                        ghostUntil = fin
                        mainHandler.postDelayed(finGhostRunnable, ms + 20L)
                    }
                    else -> {
                        val nombreReal = escena.removePrefix("custom:")
                        val prefPrefix = if (prefs.contains("esc_${nombreReal}_subida_ret_base") ||
                            prefs.contains("esc_${nombreReal}_bajada_ret_base") ||
                            prefs.contains("esc_${nombreReal}_desc")
                        ) "esc_${nombreReal}_" else "esc_"

                        cargarConfigDir(prefs, prefPrefix, "subida", cfgSubida)
                        cargarConfigDir(prefs, prefPrefix, "bajada", cfgBajada)
                        impairInicio = now
                        impairUntil = fin
                        mainHandler.post {
                            Toast.makeText(
                                this,
                                "$nombreReal subida:${cfgSubida.retBase}ms/${cfgSubida.perAleatoria}% bajada:${cfgBajada.retBase}ms/${cfgBajada.perAleatoria}%",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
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
            .setMtu(1280)
            .setBlocking(true)

        if (apps.isEmpty()) {
            try { builder.addDisallowedApplication(packageName) } catch (e: Exception) {}
        } else {
            for (app in apps) {
                try { builder.addAllowedApplication(app) } catch (e: Exception) {}
            }
        }

        try {
            builder.addAddress("fd00:1::2", 128)
            builder.addRoute("::", 0)
        } catch (e: Exception) {}

        vpnInterface = try { builder.establish() } catch (e: Exception) { null }
        val fd = vpnInterface ?: run {
            running.set(false)
            return
        }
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
        val version = (p[0].toInt() shr 4) and 0xF
        if (version == 6) { rechazarV6(p); return }
        if (version != 4) return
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
        val srcIp = p.copyOfRange(12, 16)
        val dstIp = p.copyOfRange(16, 20)
        val ipDstStr = ipStr(dstIp)
        val icmp = p.copyOfRange(ihl, fin)
        if (evaluarPerdida(cfgBajada, "ICMP", ipDstStr, 0, icmp.size)) return
        icmp[0] = 0
        icmp[2] = 0
        icmp[3] = 0
        val cs = checksum(icmp, 0, icmp.size)
        icmp[2] = (cs shr 8).toByte()
        icmp[3] = cs.toByte()
        val retraso = calcularRetraso(cfgBajada, pausaBajadaHasta, "ICMP", ipDstStr, 0, icmp.size)
        if (retraso > 0) {
            colaBajada.encolar(retraso) { escribir(armarIp(dstIp, srcIp, 1, icmp)) }
        } else {
            escribir(armarIp(dstIp, srcIp, 1, icmp))
        }
    }

    private fun ipStr(ip: ByteArray) = ip.joinToString(".") { (it.toInt() and 0xFF).toString() }
    private fun puerto(p: ByteArray, o: Int) = ((p[o].toInt() and 0xFF) shl 8) or (p[o + 1].toInt() and 0xFF)
        private fun procesarUdp(p: ByteArray, ihl: Int, fin: Int) {
        if (fin < ihl + 8) return
        val srcIp = p.copyOfRange(12, 16)
        val dstIp = p.copyOfRange(16, 20)
        val srcPort = puerto(p, ihl)
        val dstPort = puerto(p, ihl + 2)
        val datos = p.copyOfRange(ihl + 8, fin)
        val ipDstStr = ipStr(dstIp)
        val clave = "$srcPort-$ipDstStr-$dstPort"
        var socket = udpSesiones[clave]
        if (socket == null || socket.isClosed) {
            socket = DatagramSocket()
            try { socket.receiveBufferSize = 1024 * 1024 } catch (e: Exception) {}
            try { socket.sendBufferSize = 1024 * 1024 } catch (e: Exception) {}
            protect(socket)
            udpSesiones[clave] = socket
            val s = socket
            thread {
                val buf = ByteArray(32767)
                while (running.get() && !s.isClosed) {
                    try {
                        val resp = DatagramPacket(buf, buf.size)
                        s.receive(resp)
                        val respuesta = buf.copyOf(resp.length)
                        if (srcPort != 53 && evaluarPerdida(cfgBajada, "UDP", ipDstStr, dstPort, respuesta.size)) continue
                        val retraso = if (srcPort == 53) 0L else calcularRetraso(cfgBajada, pausaBajadaHasta, "UDP", ipDstStr, dstPort, respuesta.size)
                        val pkt = armarUdp(dstIp, srcIp, dstPort, srcPort, respuesta)
                        if (retraso > 0) colaBajada.encolar(retraso) { escribir(pkt) } else escribir(pkt)
                        if (srcPort != 53 && debeDuplicar(cfgBajada, "UDP", ipDstStr, dstPort, respuesta.size)) {
                            escribir(pkt)
                        }
                    } catch (e: Exception) { break }
                }
            }
        }
        if (dstPort != 53 && evaluarPerdida(cfgSubida, "UDP", ipDstStr, dstPort, datos.size)) return
        val s = socket
        val enviar = {
            try {
                s.send(DatagramPacket(datos, datos.size, InetAddress.getByAddress(dstIp), dstPort))
            } catch (e: Exception) {}
        }

        val retenerPorEscena = impairActivo() && cfgSubida.retenerUdp &&
            enFaseActivaCiclo(cfgSubida, System.currentTimeMillis()) &&
            coincideFiltro(cfgSubida, "UDP", ipDstStr, dstPort, datos.size)
        val limiteCola = if (retenerPorEscena) cfgSubida.buferMax else maxPaquetesGhost

        if (dstPort != 53 && datos.size >= 55) {
            if (ghostActivo() || retenerPorEscena) {
                if (colaGhost.size >= limiteCola) {
                    colaGhost.poll()
                }
                colaGhost.add(enviar)
                return
            } else if (soltandoGhost) {
                if (colaGhost.size >= limiteCola) {
                    colaGhost.poll()
                }
                colaGhost.add(enviar)
                return
            }
        }

        val retraso = if (dstPort == 53) 0L else calcularRetraso(cfgSubida, pausaSubidaHasta, "UDP", ipDstStr, dstPort, datos.size)
        if (retraso > 0) colaSubida.encolar(retraso) { enviar() } else enviar()
        if (dstPort != 53 && debeDuplicar(cfgSubida, "UDP", ipDstStr, dstPort, datos.size)) {
            enviar()
        }
    }

    private fun leerEscalaVentana(p: ByteArray, ihl: Int, offset: Int): Int {
        var i = ihl + 20
        val fin = ihl + offset
        while (i < fin) {
            val kind = p[i].toInt() and 0xFF
            if (kind == 0) break
            if (kind == 1) { i++; continue }
            if (i + 1 >= fin) break
            val len = p[i + 1].toInt() and 0xFF
            if (len < 2) break
            if (kind == 3 && len == 3 && i + 2 < fin)
                return minOf(14, p[i + 2].toInt() and 0xFF)
            i += len
        }
        return 0
    }

    private fun rechazarV6(p: ByteArray) {
        if (p.size < 40) return
        if ((p[6].toInt() and 0xFF) == 58) return
        val src = p.copyOfRange(8, 24)
        val dst = p.copyOfRange(24, 40)
        val orig = minOf(p.size, 48)
        val icmpLen = 8 + orig
        val pkt = ByteArray(40 + icmpLen)
        pkt[0] = 0x60
        pkt[4] = (icmpLen shr 8).toByte()
        pkt[5] = icmpLen.toByte()
        pkt[6] = 58
        pkt[7] = 64
        dst.copyInto(pkt, 8)
        src.copyInto(pkt, 24)
        pkt[40] = 1
        p.copyInto(pkt, 48, 0, orig)
        val pseudo = ByteArray(40 + icmpLen)
        dst.copyInto(pseudo, 0)
        src.copyInto(pseudo, 16)
        pseudo[34] = (icmpLen shr 8).toByte()
        pseudo[35] = icmpLen.toByte()
        pseudo[39] = 58
        pkt.copyInto(pseudo, 40, 40, 40 + icmpLen)
        val cs = checksum(pseudo, 0, pseudo.size)
        pkt[42] = (cs shr 8).toByte()
        pkt[43] = cs.toByte()
        escribir(pkt)
    }

    private fun procesarTcp(p: ByteArray, ihl: Int, fin: Int) {
        if (fin < ihl + 20) return
        val srcIp = p.copyOfRange(12, 16)
        val dstIp = p.copyOfRange(16, 20)
        val srcPort = puerto(p, ihl)
        val dstPort = puerto(p, ihl + 2)
        val seq = leer32(p, ihl + 4)
        val ackNum = leer32(p, ihl + 8)
        val ventana = puerto(p, ihl + 14)
        val offset = ((p[ihl + 12].toInt() shr 4) and 0xF) * 4
        val flags = p[ihl + 13].toInt() and 0xFF
        val datosInicio = ihl + offset
        var datos = if (fin > datosInicio) p.copyOfRange(datosInicio, fin) else ByteArray(0)
        val ipDstStr = ipStr(dstIp)
        val clave = "$srcPort-$ipDstStr-$dstPort"
        val syn = flags and 0x02 != 0
        val ackF = flags and 0x10 != 0
        val finF = flags and 0x01 != 0
        val rstF = flags and 0x04 != 0

        if (rstF) {
            tcpSesiones.remove(clave)?.let { try { it.socket.close() } catch (e: Exception) {} }
            return
        }
        if (syn && !ackF) {
            var sesion = tcpSesiones[clave]
            if (sesion == null) {
                sesion = TcpSesion(srcIp, dstIp, srcPort, dstPort, seq + 1)
                sesion.clientWindow = ventana
                sesion.windowScale = 0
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
                            var off = 0
                            while (off < pedazo.size) {
                                val chunk = minOf(1000, pedazo.size - off)
                                val parte = pedazo.copyOfRange(off, off + chunk)
                                val limite = System.currentTimeMillis() + 15000
                                while (running.get() && !s.socket.isClosed &&
                                    System.currentTimeMillis() < limite) {
                                    val ventanaEf = s.clientWindow.toLong() shl s.windowScale
                                    val sinAck = s.serverNext - s.clientAck
                                    if (sinAck + chunk <= maxOf(1000L, ventanaEf)) break
                                    Thread.sleep(5)
                                }
                                val retraso = calcularRetraso(cfgBajada, pausaBajadaHasta, "TCP", ipDstStr, s.dstPort, parte.size)
                                if (retraso > 0) {
                                    val seqActual = s.serverNext
                                    colaBajada.encolar(retraso) {
                                        escribir(armarTcp(s.dstIp, s.srcIp, s.dstPort, s.srcPort, seqActual, s.clientSeq, 0x18, parte))
                                    }
                                } else {
                                    enviarTcp(s, 0x18, parte)
                                }
                                s.serverNext += chunk
                                off += chunk
                            }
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
        sesion.clientWindow = ventana
        if (ackF && ackNum > sesion.clientAck) sesion.clientAck = ackNum
        if (datos.isNotEmpty()) {
            synchronized(sesion) {
                if (seq + datos.size <= sesion.esperado) {
                    enviarTcp(sesion, 0x10, ByteArray(0))
                    return
                }
                if (seq > sesion.esperado) {
                    enviarTcp(sesion, 0x10, ByteArray(0))
                    return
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
                    } else {
                        synchronized(sesion.pendientes) { sesion.pendientes.add(datosFinales) }
                    }
                } catch (e: Exception) {}
            }
            enviarTcp(sesion, 0x10, ByteArray(0))
            val retraso = calcularRetraso(cfgSubida, pausaSubidaHasta, "TCP", ipDstStr, dstPort, datosFinales.size)
            if (retraso > 0) colaSubida.encolar(retraso) { escribirDatos() } else escribirDatos()
        }
        if (finF) {
            sesion.clientSeq = sesion.esperado + 1
            enviarTcp(sesion, 0x10, ByteArray(0))
            try { sesion.socket.shutdownOutput() } catch (e: Exception) {}
        }
    }
        private fun enviarTcp(s: TcpSesion, flags: Int, datos: ByteArray) {
        escribir(armarTcp(s.dstIp, s.srcIp, s.dstPort, s.srcPort, s.serverNext, s.clientSeq, flags, datos))
    }

    private fun escribir(pkt: ByteArray) {
        synchronized(candadoSalida) {
            try {
                salida?.write(pkt)
                salida?.flush()
            } catch (e: Exception) {}
        }
    }

    private fun leer32(p: ByteArray, o: Int): Long =
        ((p[o].toLong() and 0xFF) shl 24) or ((p[o + 1].toLong() and 0xFF) shl 16) or
            ((p[o + 2].toLong() and 0xFF) shl 8) or (p[o + 3].toLong() and 0xFF)

    private fun poner32(p: ByteArray, o: Int, v: Long) {
        p[o] = (v shr 24).toByte()
        p[o + 1] = (v shr 16).toByte()
        p[o + 2] = (v shr 8).toByte()
        p[o + 3] = v.toByte()
    }

    private fun armarIp(src: ByteArray, dst: ByteArray, proto: Int, payload: ByteArray): ByteArray {
        val total = 20 + payload.size
        val pkt = ByteArray(total)
        pkt[0] = 0x45
        pkt[2] = (total shr 8).toByte()
        pkt[3] = total.toByte()
        pkt[8] = 64
        pkt[9] = proto.toByte()
        src.copyInto(pkt, 12)
        dst.copyInto(pkt, 16)
        val cs = checksum(pkt, 0, 20)
        pkt[10] = (cs shr 8).toByte()
        pkt[11] = cs.toByte()
        payload.copyInto(pkt, 20)
        return pkt
    }

    private fun armarUdp(src: ByteArray, dst: ByteArray, srcPort: Int, dstPort: Int, datos: ByteArray): ByteArray {
        val len = 8 + datos.size
        val udp = ByteArray(len)
        udp[0] = (srcPort shr 8).toByte()
        udp[1] = srcPort.toByte()
        udp[2] = (dstPort shr 8).toByte()
        udp[3] = dstPort.toByte()
        udp[4] = (len shr 8).toByte()
        udp[5] = len.toByte()
        datos.copyInto(udp, 8)
        val pseudo = ByteArray(12 + len)
        src.copyInto(pseudo, 0)
        dst.copyInto(pseudo, 4)
        pseudo[9] = 17
        pseudo[10] = (len shr 8).toByte()
        pseudo[11] = len.toByte()
        udp.copyInto(pseudo, 12)
        var cs = checksum(pseudo, 0, pseudo.size)
        if (cs == 0) cs = 0xFFFF
        udp[6] = (cs shr 8).toByte()
        udp[7] = cs.toByte()
        return armarIp(src, dst, 17, udp)
    }

    private fun armarTcp(
        src: ByteArray, dst: ByteArray, srcPort: Int, dstPort: Int,
        seq: Long, ack: Long, flags: Int, datos: ByteArray
    ): ByteArray {
        val syn = flags and 0x02 != 0
        val offset = if (syn) 24 else 20
        val len = offset + datos.size
        val tcp = ByteArray(len)
        tcp[0] = (srcPort shr 8).toByte()
        tcp[1] = srcPort.toByte()
        tcp[2] = (dstPort shr 8).toByte()
        tcp[3] = dstPort.toByte()
        poner32(tcp, 4, seq)
        poner32(tcp, 8, ack)
        tcp[12] = ((offset / 4) shl 4).toByte()
        tcp[13] = flags.toByte()
        tcp[14] = (65535 shr 8).toByte()
        tcp[15] = 65535.toByte()
        if (syn) {
            tcp[20] = 2
            tcp[21] = 4
            tcp[22] = (1280 shr 8).toByte()
            tcp[23] = 1280.toByte()
        }
        datos.copyInto(tcp, offset)
        val pseudo = ByteArray(12 + len)
        src.copyInto(pseudo, 0)
        dst.copyInto(pseudo, 4)
        pseudo[9] = 6
        pseudo[10] = (len shr 8).toByte()
        pseudo[11] = len.toByte()
        tcp.copyInto(pseudo, 12)
        val cs = checksum(pseudo, 0, pseudo.size)
        tcp[16] = (cs shr 8).toByte()
        tcp[17] = cs.toByte()
        return armarIp(src, dst, 6, tcp)
    }

    private fun checksum(p: ByteArray, desde: Int, hasta: Int): Int {
        var suma = 0L
        var i = desde
        while (i < hasta - 1) {
            suma += ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < hasta) suma += (p[i].toInt() and 0xFF) shl 8
        while (suma shr 16 != 0L) suma = (suma and 0xFFFF) + (suma shr 16)
        return suma.toInt().inv() and 0xFFFF
    }

    private fun stopVpn() {
        running.set(false)
        mainHandler.removeCallbacks(finGhostRunnable)
        ghostUntil = 0L
        soltandoGhost = false
        colaGhost.clear()
        impairUntil = 0L
        pausaSubidaHasta = 0L
        pausaBajadaHasta = 0L
        colaSubida.limpiar()
        colaBajada.limpiar()
        udpSesiones.values.forEach { try { it.close() } catch (e: Exception) {} }
        udpSesiones.clear()
        tcpSesiones.values.forEach { try { it.socket.close() } catch (e: Exception) {} }
        tcpSesiones.clear()
        try { vpnInterface?.close() } catch (e: Exception) {}
        vpnInterface = null
        salida = null
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }
}
