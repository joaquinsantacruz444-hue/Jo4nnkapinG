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
            setPadding(0, dp(16), 0, 0)
        })
        val card = tarjeta()
        card.addView(tx("Bloqueo total", 19f))
        card.addView(tx("Descarta todos los paquetes...", 15f, Color.GRAY))
        card.addView(tx("☁ Joannka Ping ✓", 14f, Color.GRAY).apply { setPadding(0, dp(6), 0, 0) })
        col.addView(card)
        val crear = Button(this); crear.text = "+  Crear Impair"; crear.textSize = 17f
        crear.setOnClickListener { crear() }
        col.addView(crear)
        raiz.addView(barra(1)); setContentView(raiz)
    }

    fun crear() {
        val (raiz, col) = pantalla("←  Crear Impair")
        raiz.getChildAt(0).setOnClickListener { impairs() }
        col.addView(tx("Nombre *", 16f).apply { setPadding(0, dp(16), 0, dp(6)) })
        col.addView(EditText(this).apply { hint = "Red 3G, red muy mala..."; setTextColor(Color.WHITE) })
        col.addView(tx("Descripción", 16f).apply { setPadding(0, dp(14), 0, dp(6)) })
        col.addView(EditText(this).apply { setTextColor(Color.WHITE) })
        col.addView(tx("Subida     Descarga", 16f, Color.parseColor("#1E90FF")).apply {
            setPadding(0, dp(18), 0, dp(6))
        })
        for (op in listOf("🕐  Retraso de red", "✕  Pérdida de paquetes", "⏸  Pausas de conexión",
            "◐  Velocidad y cola", "⇅  Orden y paquetes duplicados", "▦  Retención")) {
            val c = tarjeta(); c.addView(tx(op, 17f)); col.addView(c)
        }
        val btn = Button(this); btn.text = "Crear"; btn.textSize = 18f
        btn.setOnClickListener {
            Toast.makeText(this, "Pronto, primero el bloqueo total", Toast.LENGTH_SHORT).show()
        }
        col.addView(btn); setContentView(raiz)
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
        startService(Intent(this, PingService::class.java))
        Toast.makeText(this, "VPN conectada", Toast.LENGTH_SHORT).show()
    }
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK) flotar()
        else Toast.makeText(this, "Sin permiso VPN no bloquea", Toast.LENGTH_LONG).show()
    }
class PingService : VpnService() {
    lateinit var wm: WindowManager
    lateinit var p: WindowManager.LayoutParams
    lateinit var burbuja: TextView
    lateinit var panel: LinearLayout
    lateinit var txtSeg: TextView
    lateinit var barraSeg: SeekBar
    lateinit var txtTam: TextView
    lateinit var barraTam: SeekBar
    var decimas = 20; var tam = 56
    var bloqueando = false; var ejecutarHasta = false; var bloquearPos = false
    var destruyendo = false
    var tun: ParcelFileDescriptor? = null
    val handler = Handler(Looper.getMainLooper())
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun fondo(c: String, r: Int) = fondoDe(c, r, resources.displayMetrics.density)
    fun tx(t: String, s: Float, c: Int = Color.WHITE) = TextView(this).apply {
        text = t; textSize = s; setTextColor(c)
    }
    fun check(t: String) = CheckBox(this).apply {
        text = t; textSize = 15f; setTextColor(Color.WHITE); setPadding(0, dp(8), 0, dp(8))
    }
    fun botonChico(t: String) = Button(this).apply {
        text = t; textSize = 18f; minWidth = 0; minimumWidth = 0; setPadding(0, 0, 0, 0)
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    }
    fun fmt(d: Int) = "${d / 10},${d % 10}"
    override fun onBind(i: Intent?) = super.onBind(i)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        p = WindowManager.LayoutParams(dp(tam), dp(tam),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START; p.x = dp(16); p.y = dp(120)       
        Toast.makeText(this, "Servicio creado", Toast.LENGTH_LONG).show()
        crearBurbuja(); crearPanel(); wm.addView(burbuja, p)
        Thread { establecer(false) }.start()
    }

    fun establecer(bloquear: Boolean) {
        val apps = getSharedPreferences("joannka", MODE_PRIVATE)
            .getStringSet("apps", emptySet()) ?: emptySet()
        if (apps.isEmpty()) return
        try { tun?.close() } catch (e: Exception) { }
        tun = null
        try {
            val b = Builder().setSession("Joannka Ping")
                .addAddress("10.0.0.2", 32).addDnsServer("8.8.8.8")
            if (bloquear) b.addRoute("0.0.0.0", 0)
            else b.addRoute("10.0.0.0", 24)
            for (app in apps) try { b.addAllowedApplication(app) } catch (e: Exception) { }
            tun = b.establish()
        } catch (e: Exception) { }
    }
    fun cortar() { Thread { establecer(true) }.start() }
    fun volver() {
        if (destruyendo) {
            try { tun?.close() } catch (e: Exception) { }
            tun = null
        } else Thread { establecer(false) }.start()
    }

    fun crearBurbuja() {
        burbuja = tx("🚀", 22f); burbuja.gravity = Gravity.CENTER
        burbuja.background = fondo("#1A1A1A", 50)
        var dx = 0f; var dy = 0f; var ix = 0; var iy = 0
        var movio = false; var abrio = false; var ignorarUp = false
        val largo = Runnable { abrio = true; abrirPanel() }
        burbuja.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (bloqueando) {
                        parar(); ignorarUp = true
                        return@setOnTouchListener true
                    }
                    dx = e.rawX; dy = e.rawY; ix = p.x; iy = p.y
                    movio = false; abrio = false; handler.postDelayed(largo, 500)
                }
                MotionEvent.ACTION_MOVE -> if (!bloquearPos) {
                    val mx = (e.rawX - dx).toInt(); val my = (e.rawY - dy).toInt()
                    if (Math.abs(mx) > 10 || Math.abs(my) > 10) {
                        movio = true; handler.removeCallbacks(largo)
                    }
                    p.x = ix + mx; p.y = iy + my; wm.updateViewLayout(burbuja, p)
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(largo)
                    if (ignorarUp) ignorarUp = false
                    else if (!movio && !abrio) bloquear()
                }
            }
            true
        }
    }

    fun crearPanel() {
        panel = LinearLayout(this); panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(18), dp(14), dp(18), dp(18))
        panel.background = fondo("#101010", 20)
        val filaTitulo = LinearLayout(this)
        val titulo = tx("Joannka Ping", 20f)
        titulo.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val menos = tx("  —  ", 20f); menos.setOnClickListener { cerrarPanel() }
        filaTitulo.addView(titulo); filaTitulo.addView(menos)
        panel.addView(filaTitulo); arrastrar(filaTitulo)
        val paginas = Array(3) { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } }
        val filaTabs = LinearLayout(this); filaTabs.setPadding(0, dp(10), 0, dp(6))
        val tabs = listOf("◆", "((•))", "☰").map { icono ->
            tx(icono, 18f, Color.GRAY).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                filaTabs.addView(this)
            }
        }
        fun mostrar(n: Int) {
            for (i in 0..2) {
                paginas[i].visibility = if (i == n) View.VISIBLE else View.GONE
                var color = Color.GRAY; if (i == n) color = Color.parseColor("#1E90FF")
                tabs[i].setTextColor(color)
            }
        }
        for (i in 0..2) tabs[i].setOnClickListener { mostrar(i) }
        panel.addView(filaTabs)
        val chkHasta = check("Ejecutar hasta detener")
        chkHasta.setOnCheckedChangeListener { _, v -> ejecutarHasta = v }
        paginas[0].addView(chkHasta)
        val filaSeg = LinearLayout(this); filaSeg.gravity = Gravity.CENTER_VERTICAL
        txtSeg = tx("Detener: 2,0s", 16f); txtSeg.setSingleLine(true)
        txtSeg.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val bMenos = botonChico("-"); val bMas = botonChico("+")
        bMenos.setOnClickListener { cambiarSeg(decimas - 1) }
        bMas.setOnClickListener { cambiarSeg(decimas + 1) }
        filaSeg.addView(txtSeg); filaSeg.addView(bMenos); filaSeg.addView(bMas)
        paginas[0].addView(filaSeg)
        barraSeg = SeekBar(this); barraSeg.max = 99; barraSeg.progress = 19
        barraSeg.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, prog: Int, user: Boolean) {
                if (user) cambiarSeg(prog + 1)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        paginas[0].addView(barraSeg)
        paginas[0].addView(tx("Lista de Impair", 16f).apply { setPadding(0, dp(12), 0, dp(8)) })
        val filaChips = LinearLayout(this)
        val chipTodo = tx("  Todo  ", 14f); chipTodo.background = fondo("#1E90FF", 20)
        chipTodo.setPadding(dp(10), dp(5), dp(10), dp(5))
        val chipMios = tx("  Creados por ti  ", 14f, Color.GRAY)
        chipMios.background = fondo("#2A2A2A", 20)
        chipMios.setPadding(dp(10), dp(5), dp(10), dp(5))
        filaChips.addView(chipTodo); filaChips.addView(chipMios)
        paginas[0].addView(filaChips)
        val impair = tx("Bloqueo total  ✓\nDescarta todo...", 15f, Color.parseColor("#1E90FF"))
        impair.setPadding(dp(12), dp(10), dp(12), dp(10))
        impair.background = fondo("#1C1C1C", 14)
        impair.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        paginas[0].addView(impair)
        paginas[1].addView(check("Sensor de agitación"))
        paginas[1].addView(tx("Ajustes del sensor        >", 15f, Color.GRAY).apply {
            setPadding(0, dp(6), 0, dp(6))
        })
        paginas[1].addView(check("Sensor de botón de volumen"))
        paginas[1].addView(tx("Ajustes del sensor        >", 15f, Color.GRAY).apply {
            setPadding(0, dp(6), 0, dp(6))
        })
        paginas[2].addView(tx("Botón flotante            >", 16f).apply {
            setPadding(0, dp(8), 0, dp(8))
        })
        val filaTam = LinearLayout(this)
        val lblTam = tx("Tamaño mini", 16f)
        lblTam.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        txtTam = tx("56 dp", 16f, Color.GRAY)
        filaTam.addView(lblTam); filaTam.addView(txtTam)
        paginas[2].addView(filaTam)
        barraTam = SeekBar(this); barraTam.max = 60; barraTam.progress = 16
        barraTam.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, prog: Int, user: Boolean) {
                if (user) cambiarTam(prog + 40)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        paginas[2].addView(barraTam)
        val chkPos = check("Bloquear posición")
        chkPos.setOnCheckedChangeListener { _, v -> bloquearPos = v }
        paginas[2].addView(chkPos)
        for (pag in paginas) panel.addView(pag)
        mostrar(0)
    }

    fun cambiarSeg(nuevo: Int) {
        decimas = nuevo.coerceIn(1, 100)
        txtSeg.text = "Detener: ${fmt(decimas)}s"; barraSeg.progress = decimas - 1
    }
    fun cambiarTam(nuevo: Int) {
        tam = nuevo.coerceIn(40, 100); txtTam.text = "$tam dp"
        barraTam.progress = tam - 40; burbuja.textSize = tam * 0.4f
    }
    fun parar() {
        volver(); bloqueando = false; handler.removeCallbacksAndMessages(null)
        burbuja.text = "🚀"; burbuja.textSize = tam * 0.4f
        burbuja.background = fondo("#1A1A1A", 50)
    }
    fun bloquear() {
        if (bloqueando) { parar(); return }
        bloqueando = true; cortar(); burbuja.background = fondo("#1E90FF", 50)
        if (ejecutarHasta) { burbuja.text = "■"; return }
        var quedan = decimas + 5
        burbuja.textSize = tam * 0.32f; burbuja.text = fmt(decimas)
        val cuenta = object : Runnable {
            override fun run() {
                quedan--
                if (quedan > 0) {
                    burbuja.text = fmt(maxOf(quedan - 5, 0))
                    handler.postDelayed(this, 100)
                } else parar()
            }
        }
        handler.postDelayed(cuenta, 100)
    }
    fun abrirPanel() {
        if (bloqueando) return
        wm.removeView(burbuja); p.width = dp(320); p.height = -2; wm.addView(panel, p)
    }
    fun cerrarPanel() {
        wm.removeView(panel); p.width = dp(tam); p.height = dp(tam); wm.addView(burbuja, p)
    }
    fun arrastrar(v: View) {
        var dx = 0f; var dy = 0f; var ix = 0; var iy = 0
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; ix = p.x; iy = p.y }
                MotionEvent.ACTION_MOVE -> {
                    p.x = ix + (e.rawX - dx).toInt(); p.y = iy + (e.rawY - dy).toInt()
                    wm.updateViewLayout(panel, p)
                }
            }
            true
        }
    }
    override fun onDestroy() {
        super.onDestroy(); destruyendo = true; parar()
        try { wm.removeView(burbuja) } catch (e: Exception) {}
        try { wm.removeView(panel) } catch (e: Exception) {}
    }
}
}
