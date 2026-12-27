package com.joaquin.joannkaping
import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.*
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*

fun fondoDe(c: String, r: Int, d: Float) = GradientDrawable().apply {
    setColor(Color.parseColor(c)); cornerRadius = r * d
    setStroke((1 * d).toInt(), Color.parseColor("#333333"))
}

class MainActivity : Activity() {
    val prefs by lazy { getSharedPreferences("joannka", MODE_PRIVATE) }
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun tx(t: String, s: Float, c: Int = Color.WHITE) = TextView(this).apply {
        text = t; textSize = s; setTextColor(c)
    }
    fun tarjeta() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16))
        background = fondoDe("#141414", 18, resources.displayMetrics.density)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
    }
    fun pantalla(titulo: String): Pair<LinearLayout, LinearLayout> {
        val raiz = LinearLayout(this); raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(Color.parseColor("#0A0A0A"))
        raiz.setPadding(dp(18), dp(20), dp(18), dp(10))
        raiz.addView(tx(titulo, 26f))
        val scroll = ScrollView(this)
        scroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        scroll.addView(col); raiz.addView(scroll)
        return Pair(raiz, col)
    }
    override fun onCreate(b: Bundle?) { super.onCreate(b); inicio() }
    fun sel(): MutableSet<String> = HashSet(prefs.getStringSet("apps", emptySet()) ?: emptySet())
    fun nombreDe(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    fun inicio() {
        val (raiz, col) = pantalla("Joannka Ping")
        val card = tarjeta()
        card.addView(tx("⚡  Conexión básica", 17f, Color.GRAY))
        card.addView(tx("Apps seleccionadas", 19f).apply { setPadding(0, dp(10), 0, 0) })
        var sub = "Ninguna, toca para elegir"
        if (sel().isNotEmpty()) sub = sel().joinToString("\n") { "▦  " + nombreDe(it) }
        card.addView(tx(sub, 16f, Color.GRAY).apply { setPadding(0, dp(8), 0, dp(14)) })
        card.setOnClickListener { apps() }
        val btn = Button(this); btn.text = "🚀  Iniciar"; btn.textSize = 18f
        btn.setTextColor(Color.WHITE)
        btn.background = fondoDe("#1E90FF", 14, resources.displayMetrics.density)
        btn.layoutParams = LinearLayout.LayoutParams(-1, dp(56))
        btn.setOnClickListener { iniciar() }
        card.addView(btn); col.addView(card)
        col.addView(tx("Panel flotante", 17f).apply { setPadding(0, dp(18), 0, 0) })
        col.addView(tx("  Botón flotante 1  ", 15f).apply {
            background = fondoDe("#1E90FF", 20, resources.displayMetrics.density)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        })
        col.addView(tx("Utilidades", 22f).apply { setPadding(0, dp(22), 0, 0) })
        val util = tarjeta()
        util.addView(tx("Personalización avanzada", 17f))
        util.addView(tx("◎  Botón flotante", 16f, Color.GRAY).apply { setPadding(0, dp(16), 0, 0) })
        util.addView(tx("Activación rápida", 17f).apply { setPadding(0, dp(20), 0, 0) })
        val fila = LinearLayout(this)
        for (t in listOf("📳\nAgitar teléfono", "🔊\nBotón de volumen")) {
            fila.addView(tx(t, 15f, Color.GRAY).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                setPadding(0, dp(12), 0, 0)
            })
        }
        util.addView(fila)
        util.addView(tx("Utilidades de pantalla", 17f).apply { setPadding(0, dp(20), 0, 0) })
        util.addView(tx("◎  Mira", 16f, Color.GRAY).apply { setPadding(0, dp(12), 0, 0) })
        col.addView(util)
        val stop = Button(this); stop.text = "Detener"
        stop.setOnClickListener { stopService(Intent(this, PingService::class.java)) }
        col.addView(stop)
        raiz.addView(barra(0)); setContentView(raiz)
    }

    fun apps() {
        val (raiz, col) = pantalla("←  Apps de destino")
        raiz.getChildAt(0).setOnClickListener { inicio() }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val lista = packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }.filter { it.first != packageName }
            .sortedBy { it.second.lowercase() }
        for ((pkg, nombre) in lista) {
            val chk = CheckBox(this)
            chk.text = "$nombre\n$pkg"; chk.textSize = 16f; chk.setTextColor(Color.WHITE)
            chk.isChecked = sel().contains(pkg)
            chk.setPadding(dp(8), dp(12), dp(8), dp(12))
            chk.setOnCheckedChangeListener { _, v ->
                val s = sel(); if (v) s.add(pkg) else s.remove(pkg)
                prefs.edit().putStringSet("apps", s).apply()
            }
            col.addView(chk)
        }
        setContentView(raiz)
    }

    fun impairs() {
        val (raiz, col) = pantalla("Lista de Impair")
        col.addView(tx("Todo     Creados por ti", 17f, Color.parseColor("#1E90FF")).apply {
            setPadding(0, dp(16), 0, dp(6))
        })
        val activa = prefs.getString("escena_activa", "") ?: ""
        val card = tarjeta()
        card.addView(tx("Bloqueo total" + if (activa.isEmpty()) "  ✓" else "", 19f))
        card.addView(tx("Descarta todos los paquetes...", 15f, Color.GRAY))
        card.addView(tx("☁ Joannka Ping", 14f, Color.GRAY).apply { setPadding(0, dp(6), 0, 0) })
        card.setOnClickListener {
            prefs.edit().putString("escena_activa", "").apply(); impairs()
        }
        col.addView(card)
        val nombreEsc = prefs.getString("escena_nombre", "") ?: ""
        if (nombreEsc.isNotEmpty()) {
            val c2 = tarjeta()
            c2.addView(tx(nombreEsc + if (activa == nombreEsc) "  ✓" else "", 19f))
            c2.addView(tx(prefs.getString("escena_desc", "") ?: "", 15f, Color.GRAY))
            c2.addView(tx("☁ Creados por ti", 14f, Color.GRAY).apply { setPadding(0, dp(6), 0, 0) })
            c2.setOnClickListener {
                prefs.edit().putString("escena_activa", nombreEsc).apply(); impairs()
            }
            col.addView(c2)
        }
        val crear = Button(this); crear.text = "+  Crear Impair"; crear.textSize = 17f
        crear.setOnClickListener { crear() }
        col.addView(crear)
        raiz.addView(barra(1)); setContentView(raiz)
    }

    fun seccion(col: LinearLayout, titulo: String): LinearLayout {
        val card = tarjeta()
        val cab = tx("$titulo   ⌄", 19f)
        val cuerpo = LinearLayout(this); cuerpo.orientation = LinearLayout.VERTICAL
        cuerpo.visibility = View.GONE
        cab.setOnClickListener {
            cuerpo.visibility = if (cuerpo.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        card.addView(cab); card.addView(cuerpo); col.addView(card)
        return cuerpo
    }
    fun deslizador(cuerpo: LinearLayout, dir: String, clave: String, etiqueta: String, max: Int, unidad: String) {
        val fila = LinearLayout(this)
        val lbl = tx(etiqueta, 16f, Color.GRAY)
        lbl.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val k = "esc_${dir}_$clave"
        val valor = tx("${prefs.getInt(k, 0)} $unidad", 16f)
        fila.addView(lbl); fila.addView(valor)
        fila.setPadding(0, dp(14), 0, 0)
        cuerpo.addView(fila)
        val barra = SeekBar(this); barra.max = max; barra.progress = prefs.getInt(k, 0)
        barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, prog: Int, user: Boolean) {
                valor.text = "$prog $unidad"
                prefs.edit().putInt(k, prog).apply()
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        cuerpo.addView(barra)
    }
    fun interruptor(cuerpo: LinearLayout, dir: String, clave: String, etiqueta: String) {
        val k = "esc_${dir}_$clave"
        val chk = CheckBox(this); chk.text = etiqueta; chk.textSize = 16f
        chk.setTextColor(Color.WHITE); chk.isChecked = prefs.getBoolean(k, false)
        chk.setPadding(0, dp(12), 0, dp(4))
        chk.setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(k, v).apply() }
        cuerpo.addView(chk)
    }
    fun chips(cuerpo: LinearLayout, dir: String, clave: String, opciones: List<String>) {
        val fila = LinearLayout(this); fila.setPadding(0, dp(12), 0, dp(4))
        val k = "esc_${dir}_$clave"
        for (op in opciones) {
            val c = tx("  $op  ", 15f)
            fun pintar() {
                val selOp = (prefs.getString(k, "") ?: "").split(",").contains(op)
                c.background = fondoDe(if (selOp) "#00C853" else "#2A2A2A", 12, resources.displayMetrics.density)
            }
            pintar(); c.setPadding(dp(10), dp(7), dp(10), dp(7))
            c.setOnClickListener {
                val s = (prefs.getString(k, "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableSet()
                if (s.contains(op)) s.remove(op) else s.add(op)
                prefs.edit().putString(k, s.joinToString(",")).apply(); pintar()
            }
            fila.addView(c)
        }
        cuerpo.addView(fila)
    }
    fun campo(cuerpo: LinearLayout, dir: String, clave: String, pista: String): EditText {
        val et = EditText(this); et.hint = pista; et.setTextColor(Color.WHITE)
        et.setHintTextColor(Color.GRAY)
        et.setText(prefs.getString("esc_${dir}_$clave", "") ?: "")
        cuerpo.addView(et)
        return et
    }

    fun crear(dir: String = "subida") {
        val (raiz, col) = pantalla("←  Añadir Escena")
        raiz.getChildAt(0).setOnClickListener { impairs() }
        col.addView(tx("Nombre *", 16f).apply { setPadding(0, dp(16), 0, dp(6)) })
        val etNombre = EditText(this); etNombre.hint = "Red 3G, red muy mala..."
        etNombre.setTextColor(Color.WHITE); etNombre.setHintTextColor(Color.GRAY)
        etNombre.setText(prefs.getString("escena_nombre", "") ?: "")
        col.addView(etNombre)
        col.addView(tx("Descripción", 16f).apply { setPadding(0, dp(14), 0, dp(6)) })
        val etDesc = EditText(this); etDesc.setTextColor(Color.WHITE)
        etDesc.setText(prefs.getString("escena_desc", "") ?: "")
        col.addView(etDesc)
        val filaDir = LinearLayout(this); filaDir.setPadding(0, dp(18), 0, dp(4))
        for ((d, t) in listOf("subida" to "Subida", "bajada" to "Bajada")) {
            val b = tx("  $t  ", 17f)
            b.background = fondoDe(if (d == dir) "#00C853" else "#2A2A2A", 12, resources.displayMetrics.density)
            b.setPadding(dp(16), dp(9), dp(16), dp(9))
            b.setOnClickListener { crear(d) }
            filaDir.addView(b)
        }
        col.addView(filaDir)
        col.addView(tx("Parámetros", 20f).apply { setPadding(0, dp(16), 0, 0) })

        var s = seccion(col, "🕐  Retardo de red")
        deslizador(s, dir, "ret_base", "Retardo base", 2000, "ms")
        deslizador(s, dir, "ret_var", "Variación", 1000, "ms")
        deslizador(s, dir, "ret_pico_prob", "Probabilidad de pico", 100, "%")
        deslizador(s, dir, "ret_pico_dur", "Duración del pico", 5000, "ms")

        s = seccion(col, "✕  Pérdida de paquetes")
        deslizador(s, dir, "per_aleatoria", "Pérdida aleatoria", 100, "%")
        deslizador(s, dir, "per_consecutiva", "Pérdida consecutiva", 100, "%")
        deslizador(s, dir, "per_duracion", "Duración", 5000, "ms")
        deslizador(s, dir, "per_paso", "Paso de paquetes", 100, "")

        s = seccion(col, "⏸  Pausas de conexión")
        deslizador(s, dir, "pau_prob", "Probabilidad de pausa", 100, "%")
        deslizador(s, dir, "pau_duracion", "Duración de la pausa", 5000, "ms")

        s = seccion(col, "◐  Velocidad y cola")
        deslizador(s, dir, "vel_limite", "Límite de velocidad", 10000, "kbps")
        deslizador(s, dir, "vel_cola", "Retardo en cola", 2000, "ms")
        deslizador(s, dir, "vel_congestion", "Pérdida por congestión", 100, "%")

        s = seccion(col, "⇅  Reordenación y duplicación")
        deslizador(s, dir, "reo_prob", "Probabilidad de reordenación", 100, "%")
        deslizador(s, dir, "reo_ventana", "Ventana", 50, "")
        deslizador(s, dir, "reo_duplicacion", "Duplicación", 100, "%")

        s = seccion(col, "▦  Retención")
        interruptor(s, dir, "retener_udp", "Retener paquetes UDP")

        s = seccion(col, "▤  Búfer")
        chips(s, dir, "bufer", listOf("Pequeña", "Estándar", "Grande"))

        s = seccion(col, "◷  Ciclo actividad / descanso")
        deslizador(s, dir, "ciclo_activo", "Actividad", 60, "s")
        deslizador(s, dir, "ciclo_descanso", "Descanso", 60, "s")

        col.addView(tx("Aplicar a", 20f).apply { setPadding(0, dp(20), 0, 0) })

        s = seccion(col, "🛡  Protocolo")
        s.addView(tx("Puedes seleccionar varios protocolos. Si no seleccionas ninguno, las reglas se aplican a todos.", 15f, Color.GRAY).apply {
            setPadding(0, dp(10), 0, 0)
        })
        chips(s, dir, "protocolo", listOf("TCP", "UDP", "ICMP"))

        s = seccion(col, "▦  Dirección del servidor")
        s.addView(tx("También admite rangos IP, p. ej., 198.51.100.0/24", 15f, Color.GRAY).apply {
            setPadding(0, dp(10), 0, dp(6))
        })
        val etIp = campo(s, dir, "ip", "Dirección IP o rango...")

        s = seccion(col, "⚙  Puerto")
        s.addView(tx("También admite rangos de puertos, p. ej., 7000-8000", 15f, Color.GRAY).apply {
            setPadding(0, dp(10), 0, dp(6))
        })
        val etPuerto = campo(s, dir, "puerto", "Puerto o rango de puertos...")

        s = seccion(col, "▣  Tamaño (bytes)")
        s.addView(tx("Parte del paquete a medir: Paquete completo", 16f, Color.GRAY).apply {
            setPadding(0, dp(10), 0, dp(6))
        })
        deslizador(s, dir, "tam_min", "Mín.", 1500, "B")
        deslizador(s, dir, "tam_max", "Máx.", 1500, "B")

        s = seccion(col, "⧉  Modo de coincidencia")
        interruptor(s, dir, "modo_excepto", "Aplicar a todo el tráfico excepto al que coincida con los filtros anteriores")

        val btn = Button(this); btn.text = "Guardar"; btn.textSize = 18f
        btn.setTextColor(Color.WHITE)
        btn.background = fondoDe("#00C853", 14, resources.displayMetrics.density)
        btn.layoutParams = LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(10) }
        btn.setOnClickListener {
            val nombre = etNombre.text.toString().trim()
            if (nombre.isEmpty()) {
                Toast.makeText(this, "Ponle un nombre a la escena", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            prefs.edit()
                .putString("escena_nombre", nombre)
                .putString("escena_desc", etDesc.text.toString())
                .putString("escena_activa", nombre)
                .putString("esc_${dir}_ip", etIp.text.toString())
                .putString("esc_${dir}_puerto", etPuerto.text.toString())
                .apply()
            Toast.makeText(this, "Escena guardada: $nombre", Toast.LENGTH_SHORT).show()
            impairs()
        }
        raiz.addView(btn)
        setContentView(raiz)
    }

    fun ajustes() {
        val (raiz, col) = pantalla("Ajustes")
        val card = tarjeta()
        card.addView(tx("Botón flotante", 17f))
        card.addView(tx("El tamaño y bloquear posición se ajustan desde la burbuja, dejándola presionada.", 15f, Color.GRAY).apply {
            setPadding(0, dp(8), 0, 0)
        })
        col.addView(card)
        raiz.addView(barra(2)); setContentView(raiz)
    }

    fun barra(activa: Int): LinearLayout {
        val fila = LinearLayout(this); fila.setPadding(0, dp(10), 0, dp(6))
        val nombres = listOf("⌂\nInicio", "▦\nImpairs", "⚙\nAjustes")
        for (i in 0..2) {
            var color = Color.GRAY; if (i == activa) color = Color.WHITE
            val t = tx(nombres[i], 15f, color); t.gravity = Gravity.CENTER
            t.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            t.setOnClickListener {
                when (i) { 0 -> inicio(); 1 -> impairs(); else -> ajustes() }
            }
            fila.addView(t)
        }
        return fila
    }

    fun iniciar() {
        if (sel().isEmpty()) {
            Toast.makeText(this, "Elige al menos una app, por ejemplo Free Fire", Toast.LENGTH_LONG).show()
            apps(); return
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Activa el permiso y regresa", Toast.LENGTH_LONG).show()
        } else {
            val vpn = VpnService.prepare(this)
            if (vpn != null) startActivityForResult(vpn, 1) else flotar()
        }
    }
    fun flotar() {
        stopService(Intent(this, PingService::class.java))
        startService(Intent(this, PingService::class.java))
        Toast.makeText(this, "VPN conectada", Toast.LENGTH_SHORT).show()
    }
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK) flotar()
        else Toast.makeText(this, "Sin permiso VPN no bloquea", Toast.LENGTH_LONG).show()
    }
}
package com.joaquin.joannkaping
import android.app.*
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.VpnService
import android.os.*
import android.view.*
import android.widget.*

class PingService : VpnService() {
    var tunel: ParcelFileDescriptor? = null
    var ventana: WindowManager? = null
    var burbuja: TextView? = null
    var panel: LinearLayout? = null
    var params: WindowManager.LayoutParams? = null
    var ocupado = false
    var tamano = 64
    var bloqueado = false
    var txtDur: TextView? = null
    var txtImpair: TextView? = null
    var modoDur = true
    val prefs by lazy { getSharedPreferences("joannka", MODE_PRIVATE) }
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun decimas() = prefs.getInt("decimas", 12)
    fun textoDur(): String {
        val d = decimas()
        return if (modoDur) "${d / 10},${d % 10}" else "Duración"
    }
    fun nombreImpair(): String {
        val a = prefs.getString("escena_activa", "") ?: ""
        return if (a.isEmpty()) "Bloqueo total" else a
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (tunel == null) {
            var builder = Builder().setSession("Joannka Ping")
                .addAddress("10.8.0.2", 32).addRoute("0.0.0.0", 0)
            val apps = prefs.getStringSet("apps", emptySet()) ?: emptySet()
            for (a in apps) try { builder = builder.addAllowedApplication(a) } catch (e: Exception) {}
            tunel = builder.establish()
        }
        if (burbuja == null) mostrarBurbuja()
        return START_STICKY
    }

    fun mostrarBurbuja() {
        ventana = getSystemService(WINDOW_SERVICE) as WindowManager
        tamano = prefs.getInt("tamano", 64)
        val tv = TextView(this)
        tv.text = "🐱"; tv.textSize = (tamano * 0.45f); tv.gravity = Gravity.CENTER
        tv.setTextColor(Color.WHITE)
        tv.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(Color.parseColor("#1E90FF"))
        }
        burbuja = tv
        val tipo = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        params = WindowManager.LayoutParams(
            dp(tamano), dp(tamano), tipo,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params!!.gravity = Gravity.TOP or Gravity.START
        params!!.x = prefs.getInt("posx", dp(20))
        params!!.y = prefs.getInt("posy", dp(300))
        ventana!!.addView(tv, params)
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var movio = false
        var presionado = 0L
        tv.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = params!!.x; startY = params!!.y
                    movio = false; presionado = System.currentTimeMillis(); true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt(); val dy = (ev.rawY - downY).toInt()
                    if (Math.abs(dx) > 12 || Math.abs(dy) > 12) movio = true
                    if (movio) {
                        params!!.x = startX + dx; params!!.y = startY + dy
                        ventana!!.updateViewLayout(tv, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    prefs.edit().putInt("posx", params!!.x).putInt("posy", params!!.y).apply()
                    if (!movio) {
                        if (System.currentTimeMillis() - presionado > 600) menu()
                        else alternarPanel()
                    }
                    true
                }
                else -> false
            }
        }
    }

    fun alternarPanel() { if (panel == null) mostrarPanel() else quitarPanel() }
    fun quitarPanel() {
        panel?.let { try { ventana!!.removeView(it) } catch (e: Exception) {} }
        panel = null; txtDur = null; txtImpair = null
    }
    fun refrescar() {
        txtDur?.text = textoDur()
        txtImpair?.text = nombreImpair()
    }

    fun mostrarPanel() {
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(14), dp(16), dp(14))
        col.background = fondoDe("#111111", 20, resources.displayMetrics.density)
        fun filaIcono(icono: String, titulo: String, sub: String): TextView {
            val t = TextView(this); t.text = "$icono   $titulo\n       $sub"
            t.textSize = 17f; t.setTextColor(Color.WHITE)
            t.setPadding(0, dp(12), 0, dp(12))
            col.addView(t); return t
        }
        txtImpair = TextView(this); txtImpair!!.text = nombreImpair()
        txtImpair!!.textSize = 15f; txtImpair!!.setTextColor(Color.GRAY)
        col.addView(txtImpair)
        val go = Button(this); go.text = "▶  GO"; go.textSize = 19f
        go.setTextColor(Color.WHITE)
        go.background = fondoDe("#00C853", 14, resources.displayMetrics.density)
        go.layoutParams = LinearLayout.LayoutParams(dp(230), dp(54)).apply { topMargin = dp(8) }
        go.setOnClickListener { bloquear() }
        col.addView(go)
        txtDur = filaIcono("🕐", textoDur(), "Duración")
        txtDur!!.setOnClickListener { modoDur = !modoDur; refrescar() }
        val fila = LinearLayout(this)
        val menos = Button(this); menos.text = "−"; menos.textSize = 20f
        menos.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        menos.setOnClickListener {
            val d = (decimas() - 1).coerceAtLeast(1)
            prefs.edit().putInt("decimas", d).apply(); modoDur = true; refrescar()
        }
        val mas = Button(this); mas.text = "+"; mas.textSize = 20f
        mas.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        mas.setOnClickListener {
            val d = (decimas() + 1).coerceAtMost(100)
            prefs.edit().putInt("decimas", d).apply(); modoDur = true; refrescar()
        }
        fila.addView(menos); fila.addView(mas); col.addView(fila)
        val apps = prefs.getStringSet("apps", emptySet()) ?: emptySet()
        val nombreApp = try {
            val p = apps.firstOrNull() ?: ""
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString()
        } catch (e: Exception) { "Sin app" }
        filaIcono("▦", nombreApp, "App de destino").setOnClickListener { abrirApp() }
        filaIcono("▦", "Bloqueo total / Escena", "Impair").setOnClickListener { abrirApp() }
        filaIcono("⚙", "Ajustes", "").setOnClickListener { abrirApp() }
        val cerrar = TextView(this); cerrar.text = "✕  Cerrar panel"
        cerrar.textSize = 16f; cerrar.setTextColor(Color.GRAY)
        cerrar.setPadding(0, dp(14), 0, dp(4))
        cerrar.setOnClickListener { quitarPanel() }
        col.addView(cerrar)
        panel = col
        val tipo = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            tipo, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = (params!!.x + dp(tamano + 8)).coerceAtMost(resources.displayMetrics.widthPixels - dp(275))
        p.y = params!!.y
        ventana!!.addView(col, p)
    }

    fun abrirApp() {
        quitarPanel()
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
    }

    fun menu() {
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(14), dp(16), dp(14))
        col.background = fondoDe("#111111", 20, resources.displayMetrics.density)
        fun item(t: String, accion: () -> Unit) {
            val tv = TextView(this); tv.text = t; tv.textSize = 17f
            tv.setTextColor(Color.WHITE); tv.setPadding(0, dp(12), 0, dp(12))
            tv.setOnClickListener { quitarPanel(); accion() }
            col.addView(tv)
        }
        item("＋  Más grande") { cambiarTamano(10) }
        item("－  Más chica") { cambiarTamano(-10) }
        item("🔒  Bloquear posición") { toast("Posición guardada") }
        item("✕  Cerrar burbuja") { detenerTodo() }
        panel = col
        val tipo = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            tipo, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = params!!.x; p.y = params!!.y + dp(tamano + 8)
        ventana!!.addView(col, p)
    }

    fun cambiarTamano(delta: Int) {
        tamano = (tamano + delta).coerceIn(44, 110)
        prefs.edit().putInt("tamano", tamano).apply()
        params!!.width = dp(tamano); params!!.height = dp(tamano)
        burbuja!!.textSize = tamano * 0.45f
        ventana!!.updateViewLayout(burbuja, params)
    }
    fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
    fun detenerTodo() {
        quitarPanel()
        burbuja?.let { try { ventana!!.removeView(it) } catch (e: Exception) {} }
        burbuja = null
        try { tunel?.close() } catch (e: Exception) {}
        tunel = null; stopSelf()
    }

    fun ponerBloqueo(bloquear: Boolean) {
        if (bloqueado == bloquear) return
        bloqueado = bloquear
        var builder = Builder().setSession("Joannka Ping")
            .addAddress("10.8.0.2", 32)
        if (bloquear) builder = builder.addRoute("0.0.0.0", 0)
        val apps = prefs.getStringSet("apps", emptySet()) ?: emptySet()
        for (a in apps) try { builder = builder.addAllowedApplication(a) } catch (e: Exception) {}
        val nuevo = builder.establish()
        val viejo = tunel; tunel = nuevo
        try { viejo?.close() } catch (e: Exception) {}
    }

    fun bloquear() {
        if (ocupado) return
        ocupado = true
        val total = decimas()
        val activa = prefs.getString("escena_activa", "") ?: ""
        Thread {
            if (activa.isEmpty()) {
                Handler(Looper.getMainLooper()).post { ponerBloqueo(true) }
                var queda = total
                while (queda > 0) {
                    val q = queda
                    Handler(Looper.getMainLooper()).post {
                        txtDur?.text = "${q / 10},${q % 10}"
                    }
                    Thread.sleep(100); queda--
                }
                Handler(Looper.getMainLooper()).post {
                    ponerBloqueo(false); refrescar()
                }
            } else {
                val ret = prefs.getInt("esc_subida_ret_base", 0)
                val pauProb = prefs.getInt("esc_subida_pau_prob", 0)
                val pauDur = prefs.getInt("esc_subida_pau_duracion", 0)
                val per = prefs.getInt("esc_subida_per_aleatoria", 0)
                val vel = prefs.getInt("esc_subida_vel_limite", 0)
                var corte = maxOf(ret, pauDur * pauProb / 100, per * 15)
                if (vel in 1..500) corte = maxOf(corte, 600)
                corte = corte.coerceIn(150, 2000)
                val fin = System.currentTimeMillis() + total * 100L
                while (System.currentTimeMillis() < fin) {
                    Handler(Looper.getMainLooper()).post { ponerBloqueo(true) }
                    Thread.sleep(minOf(corte.toLong(), maxOf(0L, fin - System.currentTimeMillis())))
                    if (System.currentTimeMillis() >= fin) break
                    Handler(Looper.getMainLooper()).post { ponerBloqueo(false) }
                    Thread.sleep(minOf(300L, maxOf(0L, fin - System.currentTimeMillis())))
                    val q = ((fin - System.currentTimeMillis()) / 100).toInt()
                    Handler(Looper.getMainLooper()).post {
                        txtDur?.text = "${q / 10},${q % 10}"
                    }
                }
                Handler(Looper.getMainLooper()).post {
                    ponerBloqueo(false); refrescar()
                }
            }
            ocupado = false
        }.start()
    }

    override fun onDestroy() {
        quitarPanel()
        burbuja?.let { try { ventana!!.removeView(it) } catch (e: Exception) {} }
        try { tunel?.close() } catch (e: Exception) {}
        super.onDestroy()
    }
}
