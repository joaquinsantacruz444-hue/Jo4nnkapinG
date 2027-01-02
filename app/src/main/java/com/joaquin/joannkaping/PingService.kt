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
    private val maxPaquetesGhost = 75
    private val pausaSaltitoMs = 17L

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
        private var hilo: Thread? = null

        fun iniciar() {
            if (activa) return
            activa = true
            hilo = thread {
                while (activa) {
                    try {
                        val (cuando, accion) = cola.take()
                        val falta = cuando - System.currentTimeMillis()
                        if (falta > 0) Thread.sleep(falta)
                        if (activa) accion()
                    } catch (e: InterruptedException) {
                        break
                    } catch (e: Exception) {}
                }
            }
        }

        fun encolar(retrasoMs: Long, accion: () -> Unit) {
            iniciar()
            cola.put(System.currentTimeMillis() + retrasoMs to accion)
        }

        fun limpiar() {
            activa = false
            cola.clear()
            hilo?.interrupt()
            hilo = null
        }
    }

    private val colaSubida = ColaOrdenada()
    private val colaBajada = ColaOrdenada()

    class TcpSesion(
        val srcIp: ByteArray, val dstIp: ByteArray,
        val srcPort: Int, val dstPort: Int,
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
    private fun pausaSubidaActiva() = System.currentTimeMillis() < pausaSubidaHasta
    private fun pausaBajadaActiva() = System.currentTimeMillis() < pausaBajadaHasta
        private fun cargarConfigDir(prefs: android.content.SharedPreferences, dir: String, cfg: ConfigDir) {
        cfg.retBase = prefs.getInt("esc_${dir}_ret_base", 0).toLong()
        cfg.retVar = prefs.getInt("esc_${dir}_ret_var", 0).toLong()
        cfg.picoProb = prefs.getInt("esc_${dir}_ret_pico_prob", 0)
        cfg.picoDur = prefs.getInt("esc_${dir}_ret_pico_dur", 0).toLong()
        cfg.picoHasta = 0L

        cfg.perAleatoria = prefs.getInt("esc_${dir}_per_aleatoria", 0)
        cfg.perConsecutiva = prefs.getInt("esc_${dir}_per_consecutiva", 0)
        cfg.perDuracion = prefs.getInt("esc_${dir}_per_duracion", 0).toLong()
        cfg.perHasta = 0L
        cfg.perPaso = prefs.getInt("esc_${dir}_per_paso", 0)
        cfg.contadorPaso.set(0)

        cfg.pauProb = prefs.getInt("esc_${dir}_pau_prob", 0)
        cfg.pauDuracion = prefs.getInt("esc_${dir}_pau_duracion", 0).toLong()
        cfg.pauHasta = 0L

        cfg.velLimiteKbps = prefs.getInt("esc_${dir}_vel_limite", 0).toLong()
        cfg.velColaMs = prefs.getInt("esc_${dir}_vel_cola", 0).toLong()
        cfg.velCongestion = prefs.getInt("esc_${dir}_vel_congestion", 0)
        cfg.ventanaTiempo.set(0L)
        cfg.bytesVentana.set(0L)

        cfg.reoProb = prefs.getInt("esc_${dir}_reo_prob", 0)
        cfg.reoVentana = prefs.getInt("esc_${dir}_reo_ventana", 0)
        cfg.dupProb = prefs.getInt("esc_${dir}_reo_duplicacion", 0)

        cfg.cicloActivoMs = prefs.getInt("esc_${dir}_ciclo_activo", 0) * 1000L
        cfg.cicloDescansoMs = prefs.getInt("esc_${dir}_ciclo_descanso", 0) * 1000L

        cfg.retenerUdp = prefs.getBoolean("esc_${dir}_retener_udp", false)
        val buferStr = prefs.getString("esc_${dir}_bufer", "") ?: ""
        cfg.buferMax = when {
            buferStr.contains("Pequeña") -> 25
            buferStr.contains("Grande") -> 180
            else -> 85
        }

        val protStr = prefs.getString("esc_${dir}_protocolo", "") ?: ""
        cfg.protocolos = protStr.split(",").map { it.trim().uppercase() }.filter { it.isNotEmpty() }.toSet()
        cfg.ipFiltro = (prefs.getString("esc_${dir}_ip", "") ?: "").trim()

        val pStr = (prefs.getString("esc_${dir}_puerto", "") ?: "").trim()
        if (pStr.contains("-")) {
            val partes = pStr.split("-")
            cfg.puertoMin = partes.getOrNull(0)?.trim()?.toIntOrNull() ?: 0
            cfg.puertoMax = partes.getOrNull(1)?.trim()?.toIntOrNull() ?: 65535
        } else {
            val pUnico = pStr.toIntOrNull()
            cfg.puertoMin = pUnico ?: 0
            cfg.puertoMax = pUnico ?: 65535
        }

        val tMin = prefs.getInt("esc_${dir}_tam_min", 0)
        val tMax = prefs.getInt("esc_${dir}_tam_max", 0)
        cfg.tamMin = tMin
        cfg.tamMax = if (tMax > 0) tMax else 65535
        cfg.modoExcepto = prefs.getBoolean("esc_${dir}_modo_excepto", false)
    }

    private fun aplicarPresetBloqueoAmbos() {
        impairInicio = System.currentTimeMillis()

        // Configuración Subida (Uplink)
        cfgSubida.velLimiteKbps = 3000L
        cfgSubida.velColaMs = 50L
        cfgSubida.velCongestion = 100
        cfgSubida.ventanaTiempo.set(0L)
        cfgSubida.bytesVentana.set(0L)

        cfgSubida.retBase = 3000L
        cfgSubida.retVar = 3000L
        cfgSubida.picoProb = 0
        cfgSubida.picoHasta = 0L

        cfgSubida.perAleatoria = 0
        cfgSubida.perConsecutiva = 100
        cfgSubida.perDuracion = 3000L
        cfgSubida.perHasta = 0L
        cfgSubida.perPaso = 0
        cfgSubida.contadorPaso.set(0)

        cfgSubida.cicloActivoMs = 3000L
        cfgSubida.cicloDescansoMs = 3000L

        cfgSubida.pauProb = 0
        cfgSubida.pauHasta = 0L
        cfgSubida.reoProb = 0
        cfgSubida.dupProb = 0
        cfgSubida.retenerUdp = false

        cfgSubida.protocolos = setOf("UDP")
        cfgSubida.ipFiltro = ""
        cfgSubida.puertoMin = 0
        cfgSubida.puertoMax = 65535
        cfgSubida.tamMin = 0
        cfgSubida.tamMax = 65535
        cfgSubida.modoExcepto = false

        // Configuración Bajada (Downlink)
        cfgBajada.velLimiteKbps = 300L
        cfgBajada.velColaMs = 50L
        cfgBajada.velCongestion = 100
        cfgBajada.ventanaTiempo.set(0L)
        cfgBajada.bytesVentana.set(0L)

        cfgBajada.retBase = 3000L
        cfgBajada.retVar = 3000L
        cfgBajada.picoProb = 0
        cfgBajada.picoHasta = 0L

        cfgBajada.perAleatoria = 0
        cfgBajada.perConsecutiva = 100
        cfgBajada.perDuracion = 3000L
        cfgBajada.perHasta = 0L
        cfgBajada.perPaso = 0
        cfgBajada.contadorPaso.set(0)

        cfgBajada.cicloActivoMs = 3000L
        cfgBajada.cicloDescansoMs = 3000L

        cfgBajada.pauProb = 0
        cfgBajada.pauHasta = 0L
        cfgBajada.reoProb = 0
        cfgBajada.dupProb = 0
        cfgBajada.retenerUdp = false

        cfgBajada.protocolos = setOf("UDP")
        cfgBajada.ipFiltro = ""
        cfgBajada.puertoMin = 0
        cfgBajada.puertoMax = 65535
        cfgBajada.tamMin = 0
        cfgBajada.tamMax = 65535
        cfgBajada.modoExcepto = false
    }
        private fun aplicarPresetBloqueoBajada() {
        impairInicio = System.currentTimeMillis()

        // Configuración Subida (Uplink) - Sin afectar subida
        cfgSubida.velLimiteKbps = 0L
        cfgSubida.velColaMs = 0L
        cfgSubida.velCongestion = 0
        cfgSubida.ventanaTiempo.set(0L)
        cfgSubida.bytesVentana.set(0L)

        cfgSubida.retBase = 0L
        cfgSubida.retVar = 0L
        cfgSubida.picoProb = 0
        cfgSubida.picoHasta = 0L

        cfgSubida.perAleatoria = 0
        cfgSubida.perConsecutiva = 0
        cfgSubida.perDuracion = 0L
        cfgSubida.perHasta = 0L
        cfgSubida.perPaso = 0
        cfgSubida.contadorPaso.set(0)

        cfgSubida.cicloActivoMs = 0L
        cfgSubida.cicloDescansoMs = 0L

        cfgSubida.pauProb = 0
        cfgSubida.pauHasta = 0L
        cfgSubida.reoProb = 0
        cfgSubida.dupProb = 0
        cfgSubida.retenerUdp = false

        cfgSubida.protocolos = setOf("UDP")
        cfgSubida.ipFiltro = ""
        cfgSubida.puertoMin = 0
        cfgSubida.puertoMax = 65535
        cfgSubida.tamMin = 0
        cfgSubida.tamMax = 65535
        cfgSubida.modoExcepto = false

        // Configuración Bajada (Downlink)
        cfgBajada.velLimiteKbps = 3000L
        cfgBajada.velColaMs = 50L
        cfgBajada.velCongestion = 100
        cfgBajada.ventanaTiempo.set(0L)
        cfgBajada.bytesVentana.set(0L)

        cfgBajada.retBase = 3000L
        cfgBajada.retVar = 3000L
        cfgBajada.picoProb = 0
        cfgBajada.picoHasta = 0L

        cfgBajada.perAleatoria = 0
        cfgBajada.perConsecutiva = 100
        cfgBajada.perDuracion = 3000L
        cfgBajada.perHasta = 0L
        cfgBajada.perPaso = 0
        cfgBajada.contadorPaso.set(0)

        cfgBajada.cicloActivoMs = 3000L
        cfgBajada.cicloDescansoMs = 3000L

        cfgBajada.pauProb = 0
        cfgBajada.pauHasta = 0L
        cfgBajada.reoProb = 0
        cfgBajada.dupProb = 0
        cfgBajada.retenerUdp = false

        cfgBajada.protocolos = setOf("UDP")
        cfgBajada.ipFiltro = ""
        cfgBajada.puertoMin = 0
        cfgBajada.puertoMax = 65535
        cfgBajada.tamMin = 0
        cfgBajada.tamMax = 65535
        cfgBajada.modoExcepto = false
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
        private fun calcularPerdida(cfg: ConfigDir, proto: String, ipRemota: String, puerto: Int, tamano: Int): Boolean {
        val ahora = System.currentTimeMillis()
        if (!impairActivo() || !enFaseActivaCiclo(cfg, ahora) || !coincideFiltro(cfg, proto, ipRemota, puerto, tamano)) return false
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

    private fun calcularRetraso(cfg: ConfigDir, proto: String, ipRemota: String, puerto: Int, tamano: Int): Long {
        val ahora = System.currentTimeMillis()
        if (!impairActivo() || !enFaseActivaCiclo(cfg, ahora) || !coincideFiltro(cfg, proto, ipRemota, puerto, tamano)) return 0L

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
        return maxOf(0L, extra)
    }

    private fun debeDuplicar(cfg: ConfigDir, proto: String, ipRemota: String, puerto: Int, tamano: Int): Boolean =
        impairActivo() && enFaseActivaCiclo(cfg, System.currentTimeMillis()) && cfg.dupProb > 0 &&
            coincideFiltro(cfg, proto, ipRemota, puerto, tamano) && Random.nextInt(100) < cfg.dupProb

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
            "STOP" -> { stopVpn(); stopSelf(); return START_NOT_STICKY }
            "PAUSE" -> {
                val ms = intent.getLongExtra("duration", 0L)
                val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
                var escena = intent.getStringExtra("escena") ?: prefs.getString("escena_activa", "") ?: ""
                if (escena.isEmpty()) escena = "__bajada"

                if (!running.get()) thread { establecer() }

                if (ms <= 0L) {
                    when (escena) {
                        "__subida" -> pausaSubidaHasta = 0L
                        "__bajada" -> {
                            pausaBajadaHasta = 0L
                            impairUntil = 0L
                        }
                        "__ambos" -> {
                            pausaSubidaHasta = 0L
                            pausaBajadaHasta = 0L
                            impairUntil = 0L
                        }
                        "__ghost" -> soltarGhost()
                        else -> impairUntil = 0L
                    }
                    return START_STICKY
                }

                val fin = System.currentTimeMillis() + ms
                when (escena) {
                    "__subida" -> pausaSubidaHasta = fin
                    "__bajada" -> {
                        pausaSubidaHasta = 0L
                        pausaBajadaHasta = 0L
                        aplicarPresetBloqueoBajada()
                        impairUntil = fin
                    }
                    "__ambos" -> {
                        pausaSubidaHasta = 0L
                        pausaBajadaHasta = 0L
                        aplicarPresetBloqueoAmbos()
                        impairUntil = fin
                    }
                    "__ghost" -> {
                        mainHandler.removeCallbacks(finGhostRunnable)
                        colaGhost.clear()
                        soltandoGhost = false
                        ghostUntil = fin
                        mainHandler.postDelayed(finGhostRunnable, ms + 20L)
                    }
                    else -> {
                        cargarConfigDir(prefs, "subida", cfgSubida)
                        cargarConfigDir(prefs, "bajada", cfgBajada)
                        impairInicio = System.currentTimeMillis()
                        impairUntil = fin
                        mainHandler.post {
                            Toast.makeText(
                                this,
                                "$escena | S:${cfgSubida.retBase}ms/${cfgSubida.perAleatoria}% B:${cfgBajada.retBase}ms/${cfgBajada.perAleatoria}%",
                                Toast.LENGTH_SHORT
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
        if (calcularPerdida(cfgBajada, "ICMP", ipStr(dstIp), 0, icmp.size)) return
        icmp[0] = 0; icmp[2] = 0; icmp[3] = 0
        val cs = checksum(icmp, 0, icmp.size)
        icmp[2] = (cs shr 8).toByte(); icmp[3] = cs.toByte()
        val retraso = calcularRetraso(cfgBajada, "ICMP", ipStr(dstIp), 0, icmp.size)
        if (retraso > 0) colaBajada.encolar(retraso) {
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
        val ipDstStr = ipStr(dstIp)
        val clave = "$srcPort-$ipDstStr-$dstPort"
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
                        if (srcPort != 53 && pausaBajadaActiva() && respuesta.size >= 55) continue
                        if (srcPort != 53 && calcularPerdida(cfgBajada, "UDP", ipDstStr, dstPort, respuesta.size)) continue
                        val retraso = if (srcPort == 53) 0L else calcularRetraso(cfgBajada, "UDP", ipDstStr, dstPort, respuesta.size)
                        val pkt = armarUdp(dstIp, srcIp, dstPort, srcPort, respuesta)
                        if (retraso > 0) colaBajada.encolar(retraso) { escribir(pkt) } else escribir(pkt)
                        if (srcPort != 53 && debeDuplicar(cfgBajada, "UDP", ipDstStr, dstPort, respuesta.size)) {
                            escribir(pkt)
                        }
                    } catch (e: Exception) { break }
                }
            }
        }
        if (dstPort != 53 && pausaSubidaActiva() && datos.size >= 55) return
        if (dstPort != 53 && calcularPerdida(cfgSubida, "UDP", ipDstStr, dstPort, datos.size)) return
        val s = socket
        val enviar = {
            try { s.send(DatagramPacket(datos, datos.size, InetAddress.getByAddress(dstIp), dstPort)) }
            catch (e: Exception) {}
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

        val retraso = if (dstPort == 53) 0L else calcularRetraso(cfgSubida, "UDP", ipDstStr, dstPort, datos.size)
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

    private fun procesarTcp(p: ByteArray, ihl: Int, fin: Int) {
        if (fin < ihl + 20) return
        val srcIp = p.copyOfRange(12, 16); val dstIp = p.copyOfRange(16, 20)
        val srcPort = puerto(p, ihl); val dstPort = puerto(p, ihl + 2)
        val seq = leer32(p, ihl + 4)
        val ackNum = leer32(p, ihl + 8)
        val ventana = puerto(p, ihl + 14)
        val offset = ((p[ihl + 12].toInt() shr 4) and 0xF) * 4
        val flags = p[ihl + 13].toInt() and 0xFF
        val datosInicio = ihl + offset
        var datos = if (fin > datosInicio) p.copyOfRange(datosInicio, fin) else ByteArray(0)
        val ipDstStr = ipStr(dstIp)
        val clave = "$srcPort-$ipDstStr-$dstPort"
        val syn = flags and 0x02 != 0; val ackF = flags and 0x10 != 0
        val finF = flags and 0x01 != 0; val rstF = flags and 0x04 != 0
        if (rstF) { tcpSesiones.remove(clave)?.let { try { it.socket.close() } catch (e: Exception) {} }; return }
        if (syn && !ackF) {
            var sesion = tcpSesiones[clave]
            if (sesion == null) {
                sesion = TcpSesion(srcIp, dstIp, srcPort, dstPort, seq + 1)
                sesion.clientWindow = ventana
                sesion.windowScale = leerEscalaVentana(p, ihl, offset)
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
                                val retraso = calcularRetraso(cfgBajada, "TCP", ipDstStr, s.dstPort, parte.size)
                                if (retraso > 0) {
                                    val seqActual = s.serverNext
                                    colaBajada.encolar(retraso) {
                                        escribir(armarTcp(s.dstIp, s.srcIp, s.dstPort, s.srcPort,
                                            seqActual, s.clientSeq, 0x18, parte))
                                    }
                                } else enviarTcp(s, 0x18, parte)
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
            val retraso = calcularRetraso(cfgSubida, "TCP", ipDstStr, dstPort, datosFinales.size)
            if (retraso > 0) colaSubida.encolar(retraso) { escribirDatos() } else escribirDatos()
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
        t[4] = (seq shr 24).toByte(); t[5] = (seq shr 16).toByte(); t[6] = (seq shr 8).toByte(); t[7] = seq.toByte()
        t[8] = (ack shr 24).toByte(); t[9] = (ack shr 16).toByte(); t[10] = (ack shr 8).toByte(); t[11] = ack.toByte()
        t[12] = ((cabecera / 4) shl 4).toByte()
        t[13] = flags.toByte()
        t[14] = 0xFF.toByte(); t[15] = 0xFF.toByte()
        if (esSyn) {
            t[20] = 2; t[21] = 4; t[22] = 0x05; t[23] = 0xB4.toByte()
        }
        System.arraycopy(datos, 0, t, cabecera, datos.size)
        val pseudo = ByteArray(12 + t.size)
        System.arraycopy(srcIp, 0, pseudo, 0, 4)
        System.arraycopy(dstIp, 0, pseudo, 4, 4)
        pseudo[9] = 6
        pseudo[10] = (t.size shr 8).toByte()
        pseudo[11] = t.size.toByte()
        System.arraycopy(t, 0, pseudo, 12, t.size)
        val cs = checksum(pseudo, 0, pseudo.size)
        t[16] = (cs shr 8).toByte(); t[17] = cs.toByte()
        return armarIp(srcIp, dstIp, 6, t)
    }

    private fun checksum(buf: ByteArray, offset: Int, len: Int): Int {
        var sum = 0L
        var i = offset
        val fin = offset + len
        while (i < fin - 1) {
            sum += ((buf[i].toLong() and 0xFF) shl 8) or (buf[i + 1].toLong() and 0xFF)
            i += 2
        }
        if (i < fin) sum += (buf[i].toLong() and 0xFF) shl 8
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv().toInt() and 0xFFFF
    }

    private fun stopVpn() {
        running.set(false)
        ghostUntil = 0L
        impairUntil = 0L
        pausaSubidaHasta = 0L
        pausaBajadaHasta = 0L
        soltandoGhost = false
        mainHandler.removeCallbacks(finGhostRunnable)
        colaGhost.clear()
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
