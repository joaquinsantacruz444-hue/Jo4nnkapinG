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

    @Volatile private var ghostPulsosUntil = 0L
    private val pulsoRetenerMs = 350L
    private val pulsoSoltarMs = 150L
    @Volatile private var ultimoPaqueteUdpMs = 0L

    private val colaGhost = ConcurrentLinkedQueue<() -> Unit>()
    private val maxPaquetesGhost = 35
    private val pausaSaltitoMs = 45L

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

    private fun vaciarColaDeGolpe() {
        ghostUntil = 0L
        while (colaGhost.isNotEmpty()) {
            try { colaGhost.poll()?.invoke() } catch (e: Exception) {}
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
                        "__ghost_pulsos" -> {
                            ghostPulsosUntil = 0L
                            vaciarColaDeGolpe()
                        }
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
                        ghostPulsosUntil = 0L
                        colaGhost.clear()
                        soltandoGhost = false
                        ghostUntil = fin
                        Handler(Looper.getMainLooper()).postDelayed({
                            if (System.currentTimeMillis() >= ghostUntil && ghostUntil > 0L) {
                                soltarGhost()
                            }
                        }, ms + 20L)
                    }
                    "__ghost_pulsos" -> {
                        colaGhost.clear()
                        soltandoGhost = false
                        ghostPulsosUntil = fin
                        val h = Handler(Looper.getMainLooper())
                        h.post(object : Runnable {
                            override fun run() {
                                val ahora = System.currentTimeMillis()
                                if (ahora < ghostPulsosUntil && running.get()) {
                                    ghostUntil = ahora + pulsoRetenerMs
                                    h.postDelayed({
                                        if (System.currentTimeMillis() < ghostPulsosUntil) {
                                            vaciarColaDeGolpe()
                                        }
                                    }, pulsoRetenerMs)
                                    h.postDelayed(this, pulsoRetenerMs + pulsoSoltarMs)
                                } else {
                                    ghostPulsosUntil = 0L
                                    vaciarColaDeGolpe()
                                }
                            }
                        })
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
                        Handler(Looper.getMainLooper()).post {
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
        private fun esPaqueteSoloPosicion(bArr: ByteArray): Boolean {
        if (!running.get() || bArr.size < 20) return false
        val version = (bArr[0].toInt() shr 4) and 0x0F
        if (version != 4) return false

        val ihl = (bArr[0].toInt() and 0x0F) * 4
        if (bArr.size < ihl + 8) return false

        val protocolo = bArr[9].toInt() and 0xFF
        if (protocolo != 17) return false

        val puertoDestino = ((bArr[ihl + 2].toInt() and 0xFF) shl 8) or (bArr[ihl + 3].toInt() and 0xFF)
        if (puertoDestino == 53) return false

        val ahora = System.currentTimeMillis()
        val deltaMs = ahora - ultimoPaqueteUdpMs
        ultimoPaqueteUdpMs = ahora

        if (bArr.size > 135 || deltaMs < 15L) {
            return false
        }

        return bArr.size >= 55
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

        if (ghostActivo() || retenerPorEscena || soltandoGhost) {
            if (esPaqueteSoloPosicion(p)) {
                if (colaGhost.size >= limiteCola) {
                    colaGhost.poll()
                }
                colaGhost.add(enviar)
                return
            } else if (p.size >= 55 && dstPort != 53) {
                while (colaGhost.isNotEmpty()) {
                    try { colaGhost.poll()?.invoke() } catch (e: Exception) {}
                }
                enviar()
                return
            }
        }

        val retraso = if (dstPort == 53) 0L else calcularRetraso(cfgSubida, pausaSubidaHasta, "UDP", ipDstStr, dstPort, datos.size)
        if (retraso > 0) colaSubida.encolar(retraso) { enviar() } else enviar()
        if (dstPort != 53 && debeDuplicar(cfgSubida, "UDP", ipDstStr, dstPort, datos.size)) {
            enviar()
        }
    }
        private fun procesarTcp(p: ByteArray, ihl: Int, fin: Int) {
        if (fin < ihl + 20) return
        val srcIp = p.copyOfRange(12, 16)
        val dstIp = p.copyOfRange(16, 20)
        val srcPort = puerto(p, ihl)
        val dstPort = puerto(p, ihl + 2)
        val seq = leer32(p, ihl + 4)
        val ack = leer32(p, ihl + 8)
        val dataOffset = ((p[ihl + 12].toInt() shr 4) and 0xF) * 4
        val flags = p[ihl + 13].toInt() and 0xFF
        val window = puerto(p, ihl + 14)
        val datos = if (fin > ihl + dataOffset) p.copyOfRange(ihl + dataOffset, fin) else ByteArray(0)
        val ipDstStr = ipStr(dstIp)
        val clave = "$srcPort-$ipDstStr-$dstPort"

        val syn = flags and 0x02 != 0
        val ackFlag = flags and 0x10 != 0
        val finFlag = flags and 0x01 != 0
        val rstFlag = flags and 0x04 != 0

        if (rstFlag) {
            tcpSesiones.remove(clave)?.socket?.let { try { it.close() } catch (e: Exception) {} }
            return
        }

        if (syn && !ackFlag) {
            var scale = 0
            var i = ihl + 20
            val finOpciones = ihl + dataOffset
            while (i < finOpciones) {
                val kind = p[i].toInt() and 0xFF
                if (kind == 0) break
                if (kind == 1) { i++; continue }
                if (i + 1 >= finOpciones) break
                val len = p[i + 1].toInt() and 0xFF
                if (len < 2) break
                if (kind == 3 && len == 3 && i + 2 < finOpciones) {
                    scale = minOf(p[i + 2].toInt() and 0xFF, 14)
                }
                i += len
            }

            tcpSesiones.remove(clave)?.socket?.let { try { it.close() } catch (e: Exception) {} }
            val sesion = TcpSesion(srcIp, dstIp, srcPort, dstPort, (seq + 1) and 0xFFFFFFFFL)
            sesion.windowScale = scale
            sesion.clientWindow = window shl scale
            sesion.clientAck = sesion.serverNext
            tcpSesiones[clave] = sesion

            thread {
                try {
                    protect(sesion.socket)
                    sesion.socket.tcpNoDelay = true
                    sesion.socket.receiveBufferSize = 1024 * 1024
                    sesion.socket.sendBufferSize = 1024 * 1024
                    sesion.socket.connect(InetSocketAddress(InetAddress.getByAddress(dstIp), dstPort), 10000)
                    sesion.conectado = true

                    val synAck = armarTcp(dstIp, srcIp, dstPort, srcPort, sesion.serverSeq, sesion.esperado, 0x12, ByteArray(0), scale)
                    escribir(synAck)

                    synchronized(sesion.pendientes) {
                        for (d in sesion.pendientes) {
                            try { sesion.socket.getOutputStream().write(d) } catch (e: Exception) {}
                        }
                        sesion.pendientes.clear()
                    }

                    val entrada = sesion.socket.getInputStream()
                    val buf = ByteArray(16384)
                    while (running.get() && !sesion.socket.isClosed) {
                        val n = try { entrada.read(buf) } catch (e: Exception) { -1 }
                        if (n < 0) break
                        if (n == 0) continue
                        var offset = 0
                        while (offset < n) {
                            val disponible = sesion.clientWindow
                            if (disponible <= 0) {
                                Thread.sleep(20)
                                continue
                            }
                            val chunk = minOf(n - offset, 1200, disponible)
                            val datosResp = buf.copyOfRange(offset, offset + chunk)
                            offset += chunk

                            if (evaluarPerdida(cfgBajada, "TCP", ipDstStr, dstPort, datosResp.size)) {
                                sesion.serverNext = (sesion.serverNext + datosResp.size) and 0xFFFFFFFFL
                                continue
                            }
                            val seqActual = sesion.serverNext
                            sesion.serverNext = (sesion.serverNext + datosResp.size) and 0xFFFFFFFFL
                            val retraso = calcularRetraso(cfgBajada, pausaBajadaHasta, "TCP", ipDstStr, dstPort, datosResp.size)
                            val pkt = armarTcp(dstIp, srcIp, dstPort, srcPort, seqActual, sesion.esperado, 0x18, datosResp, 0)
                            if (retraso > 0) colaBajada.encolar(retraso) { escribir(pkt) } else escribir(pkt)
                        }
                    }
                    val finPkt = armarTcp(dstIp, srcIp, dstPort, srcPort, sesion.serverNext, sesion.esperado, 0x11, ByteArray(0), 0)
                    escribir(finPkt)
                    sesion.serverNext = (sesion.serverNext + 1) and 0xFFFFFFFFL
                } catch (e: Exception) {
                    try {
                        escribir(armarTcp(dstIp, srcIp, dstPort, srcPort, sesion.serverNext, sesion.esperado, 0x14, ByteArray(0), 0))
                    } catch (e2: Exception) {}
                } finally {
                    tcpSesiones.remove(clave)
                    try { sesion.socket.close() } catch (e: Exception) {}
                }
            }
            return
        }

        val sesion = tcpSesiones[clave] ?: return
        if (ackFlag) {
            sesion.clientAck = ack
            sesion.clientWindow = window shl sesion.windowScale
        }

        if (datos.isNotEmpty()) {
            if (seq == sesion.esperado || esSeqAnterior(seq, sesion.esperado)) {
                val desde = if (esSeqAnterior(seq, sesion.esperado)) {
                    (sesion.esperado - seq).toInt().coerceIn(0, datos.size)
                } else 0
                if (desde < datos.size) {
                    val nuevos = datos.copyOfRange(desde, datos.size)
                    sesion.esperado = (sesion.esperado + nuevos.size) and 0xFFFFFFFFL
                    if (!evaluarPerdida(cfgSubida, "TCP", ipDstStr, dstPort, nuevos.size)) {
                        val retraso = calcularRetraso(cfgSubida, pausaSubidaHasta, "TCP", ipDstStr, dstPort, nuevos.size)
                        val enviar = {
                            try {
                                if (sesion.conectado) {
                                    sesion.socket.getOutputStream().write(nuevos)
                                    sesion.socket.getOutputStream().flush()
                                } else {
                                    synchronized(sesion.pendientes) { sesion.pendientes.add(nuevos) }
                                }
                            } catch (e: Exception) {}
                        }
                        if (retraso > 0) colaSubida.encolar(retraso) { enviar() } else enviar()
                    }
                }
            }
            val ackPkt = armarTcp(dstIp, srcIp, dstPort, srcPort, sesion.serverNext, sesion.esperado, 0x10, ByteArray(0), 0)
            escribir(ackPkt)
        }

        if (finFlag) {
            sesion.esperado = (sesion.esperado + 1) and 0xFFFFFFFFL
            val ackPkt = armarTcp(dstIp, srcIp, dstPort, srcPort, sesion.serverNext, sesion.esperado, 0x10, ByteArray(0), 0)
            escribir(ackPkt)
            try { sesion.socket.shutdownOutput() } catch (e: Exception) {}
        }
    }

    private fun esSeqAnterior(seq: Long, esperado: Long): Boolean {
        val diff = (esperado - seq) and 0xFFFFFFFFL
        return diff in 1..1000000L
    }

    private fun leer32(p: ByteArray, o: Int): Long {
        return ((p[o].toLong() and 0xFF) shl 24) or
            ((p[o + 1].toLong() and 0xFF) shl 16) or
            ((p[o + 2].toLong() and 0xFF) shl 8) or
            (p[o + 3].toLong() and 0xFF)
    }

    private fun escribir32(p: ByteArray, o: Int, v: Long) {
        p[o] = (v shr 24).toByte()
        p[o + 1] = (v shr 16).toByte()
        p[o + 2] = (v shr 8).toByte()
        p[o + 3] = v.toByte()
    }

    private fun rechazarV6(p: ByteArray) {
        if (p.size < 40) return
        val src = p.copyOfRange(8, 24)
        val dst = p.copyOfRange(24, 40)
        val icmp = ByteArray(48)
        icmp[0] = 1
        icmp[1] = 0
        System.arraycopy(p, 0, icmp, 8, minOf(40, p.size))

        val pkt = ByteArray(40 + icmp.size)
        pkt[0] = 0x60
        pkt[4] = (icmp.size shr 8).toByte()
        pkt[5] = icmp.size.toByte()
        pkt[6] = 58
        pkt[7] = 64
        System.arraycopy(dst, 0, pkt, 8, 16)
        System.arraycopy(src, 0, pkt, 24, 16)
        System.arraycopy(icmp, 0, pkt, 40, icmp.size)

        var suma = 0L
        for (i in 8 until 40 step 2) {
            suma += ((pkt[i].toInt() and 0xFF) shl 8) or (pkt[i + 1].toInt() and 0xFF)
        }
        suma += icmp.size.toLong()
        suma += 58L
        var i = 40
        while (i < pkt.size) {
            val hi = pkt[i].toInt() and 0xFF
            val lo = if (i + 1 < pkt.size) pkt[i + 1].toInt() and 0xFF else 0
            suma += (hi shl 8) or lo
            i += 2
        }
        while ((suma shr 16) != 0L) suma = (suma and 0xFFFFL) + (suma shr 16)
        val cs = (suma.inv() and 0xFFFFL).toInt()
        pkt[42] = (cs shr 8).toByte()
        pkt[43] = cs.toByte()
        escribir(pkt)
    }

    private fun armarIp(srcIp: ByteArray, dstIp: ByteArray, proto: Int, payload: ByteArray): ByteArray {
        val pkt = ByteArray(20 + payload.size)
        pkt[0] = 0x45
        val total = pkt.size
        pkt[2] = (total shr 8).toByte()
        pkt[3] = total.toByte()
        pkt[8] = 64
        pkt[9] = proto.toByte()
        System.arraycopy(srcIp, 0, pkt, 12, 4)
        System.arraycopy(dstIp, 0, pkt, 16, 4)
        val cs = checksum(pkt, 0, 20)
        pkt[10] = (cs shr 8).toByte()
        pkt[11] = cs.toByte()
        System.arraycopy(payload, 0, pkt, 20, payload.size)
        return pkt
    }

    private fun armarUdp(srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dstPort: Int, datos: ByteArray): ByteArray {
        val udp = ByteArray(8 + datos.size)
        udp[0] = (srcPort shr 8).toByte(); udp[1] = srcPort.toByte()
        udp[2] = (dstPort shr 8).toByte(); udp[3] = dstPort.toByte()
        udp[4] = (udp.size shr 8).toByte(); udp[5] = udp.size.toByte()
        System.arraycopy(datos, 0, udp, 8, datos.size)
        val cs = checksumPseudo(srcIp, dstIp, 17, udp)
        udp[6] = (cs shr 8).toByte(); udp[7] = cs.toByte()
        return armarIp(srcIp, dstIp, 17, udp)
    }

    private fun armarTcp(
        srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dstPort: Int,
        seq: Long, ack: Long, flags: Int, datos: ByteArray, windowScale: Int
    ): ByteArray {
        val opciones = if (windowScale > 0) byteArrayOf(3, 3, windowScale.toByte(), 1) else ByteArray(0)
        val headerLen = 20 + opciones.size
        val tcp = ByteArray(headerLen + datos.size)
        tcp[0] = (srcPort shr 8).toByte(); tcp[1] = srcPort.toByte()
        tcp[2] = (dstPort shr 8).toByte(); tcp[3] = dstPort.toByte()
        escribir32(tcp, 4, seq)
        escribir32(tcp, 8, ack)
        tcp[12] = ((headerLen / 4) shl 4).toByte()
        tcp[13] = flags.toByte()
        tcp[14] = (65535 shr 8).toByte(); tcp[15] = 65535.toByte()
        System.arraycopy(opciones, 0, tcp, 20, opciones.size)
        System.arraycopy(datos, 0, tcp, headerLen, datos.size)
        val cs = checksumPseudo(srcIp, dstIp, 6, tcp)
        tcp[16] = (cs shr 8).toByte(); tcp[17] = cs.toByte()
        return armarIp(srcIp, dstIp, 6, tcp)
    }

    private fun checksumPseudo(srcIp: ByteArray, dstIp: ByteArray, proto: Int, payload: ByteArray): Int {
        var suma = 0L
        for (i in 0 until 4 step 2) {
            suma += ((srcIp[i].toInt() and 0xFF) shl 8) or (srcIp[i + 1].toInt() and 0xFF)
            suma += ((dstIp[i].toInt() and 0xFF) shl 8) or (dstIp[i + 1].toInt() and 0xFF)
        }
        suma += proto.toLong()
        suma += payload.size.toLong()
        var i = 0
        while (i < payload.size) {
            val hi = payload[i].toInt() and 0xFF
            val lo = if (i + 1 < payload.size) payload[i + 1].toInt() and 0xFF else 0
            suma += (hi shl 8) or lo
            i += 2
        }
        while ((suma shr 16) != 0L) suma = (suma and 0xFFFFL) + (suma shr 16)
        return (suma.inv() and 0xFFFFL).toInt()
    }

    private fun checksum(p: ByteArray, inicio: Int, fin: Int): Int {
        var suma = 0L
        var i = inicio
        while (i < fin) {
            val hi = p[i].toInt() and 0xFF
            val lo = if (i + 1 < fin) p[i + 1].toInt() and 0xFF else 0
            suma += (hi shl 8) or lo
            i += 2
        }
        while ((suma shr 16) != 0L) suma = (suma and 0xFFFFL) + (suma shr 16)
        return (suma.inv() and 0xFFFFL).toInt()
    }

    private fun escribir(pkt: ByteArray) {
        synchronized(candadoSalida) {
            try {
                salida?.write(pkt)
                salida?.flush()
            } catch (e: Exception) {}
        }
    }

    private fun stopVpn() {
        running.set(false)
        pausaSubidaHasta = 0L
        pausaBajadaHasta = 0L
        impairUntil = 0L
        ghostUntil = 0L
        ghostPulsosUntil = 0L
        colaGhost.clear()
        colaSubida.limpiar()
        colaBajada.limpiar()
        for (s in udpSesiones.values) {
            try { s.close() } catch (e: Exception) {}
        }
        udpSesiones.clear()
        for (s in tcpSesiones.values) {
            try { s.socket.close() } catch (e: Exception) {}
        }
        tcpSesiones.clear()
        try { salida?.close() } catch (e: Exception) {}
        salida = null
        try { vpnInterface?.close() } catch (e: Exception) {}
        vpnInterface = null
        try {
            getSharedPreferences("joannka", MODE_PRIVATE).edit()
                .putBoolean("vpn_activa", false).apply()
        } catch (e: Exception) {}
    }

    override fun onRevoke() {
        stopVpn()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }
}
