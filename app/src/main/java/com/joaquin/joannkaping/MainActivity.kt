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

fun fondoDe(color: String, radio: Int, d: Float) = GradientDrawable().apply {
    setColor(Color.parseColor(color)); cornerRadius = radio * d
    setStroke((1 * d).toInt(), Color.parseColor("#333333"))
}

class MainActivity : Activity() {
    val prefs by lazy { getSharedPreferences("joannka", MODE_PRIVATE) }
    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun texto(t: String, tam: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(color)
    }
    fun tarjeta() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(18), dp(16), dp(18), dp(16))
        background = fondoDe("#141414", 18, resources.displayMetrics.density)
        val lp = LinearLayout.LayoutParams(-1, -2); lp.topMargin = dp(14); layoutParams = lp
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        mostrarInicio()
    }

    fun seleccionadas(): MutableSet<String> =
        HashSet(prefs.getStringSet("apps", emptySet()) ?: emptySet())

    fun mostrarInicio() {
        val raiz = LinearLayout(this)
        raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(Color.parseColor("#0A0A0A"))
        raiz.setPadding(dp(18), dp(20), dp(18), dp(10))

        raiz.addView(texto("Joannka Ping", 26f))

        val scroll = ScrollView(this)
        scroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        scroll.addView(col); raiz.addView(scroll)

        val card = tarjeta()
        val sel = seleccionadas()
        card.addView(texto("⊕  Seleccionar apps", 20f).apply { gravity = Gravity.CENTER })
        val sub = if (sel.isEmpty()) "Simula las condiciones de red de las apps que elijas"
            else sel.joinToString(", ") { nombreDe(it) }
        card.addView(texto(sub, 15f, Color.GRAY).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(14))
        })
        card.setOnClickListener { mostrarApps() }

        val iniciar = Button(this)
        iniciar.text = "🚀  Iniciar"; iniciar.textSize = 18f; iniciar.setTextColor(Color.WHITE)
        iniciar.background = fondoDe("#1E90FF", 14, resources.displayMetrics.density)
        iniciar.layoutParams = LinearLayout.LayoutParams(-1, dp(56))
        iniciar.setOnClickListener { iniciar() }
        card.addView(iniciar)
        col.addView(card)

        col.addView(texto("Utilidades", 22f).apply { setPadding(0, dp(22), 0, 0) })
        val util = tarjeta()
        util.addView(texto("Personalización avanzada", 17f))
        util.addView(texto("◎  Botón flotante", 16f, Color.GRAY).apply { setPadding(0, dp(16), 0, 0) })
        util.addView(texto("Activación rápida", 17f).apply { setPadding(0, dp(20), 0, 0) })
        val fila = LinearLayout(this)
        val agitar = texto("📳\nAgitar teléfono", 15f, Color.GRAY).apply {
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setPadding(0, dp(12), 0, 0)
        }
        val volumen = texto("🔊\nBotón de volumen", 15f, Color.GRAY).apply {
            gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setPadding(0, dp(12), 0, 0)
        }
        fila.addView(agitar); fila.addView(volumen); util.addView(fila)
        util.addView(texto("Utilidades de pantalla", 17f).apply { setPadding(0, dp(20), 0, 0) })
        util.addView(texto("◎  Mira", 16f, Color.GRAY).apply { setPadding(0, dp(12), 0, 0) })
        col.addView(util)

        val stop = Button(this); stop.text = "DETENER"
        stop.setOnClickListener { stopService(Intent(this, PingService::class.java)) }
        col.addView(stop)

        raiz.addView(barraAbajo(0))
        setContentView(raiz)
    }

    fun nombreDe(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) { pkg }

    fun mostrarApps() {
        val raiz = LinearLayout(this)
        raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(Color.parseColor("#0A0A0A"))
        raiz.setPadding(dp(18), dp(20), dp(18), dp(10))
        val titulo = texto("←  Apps de destino", 24f)
        titulo.setOnClickListener { mostrarInicio() }
        raiz.addView(titulo)

        val scroll = ScrollView(this)
        scroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        scroll.addView(col); raiz.addView(scroll)

        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName }
            .sortedBy { it.second.lowercase() }
        val sel = seleccionadas()
        for ((pkg, nombre) in apps) {
            val chk = CheckBox(this)
            chk.text = "$nombre\n$pkg"; chk.textSize = 16f; chk.setTextColor(Color.WHITE)
            chk.isChecked = sel.contains(pkg)
            chk.setPadding(dp(8), dp(12), dp(8), dp(12))
            chk.setOnCheckedChangeListener { _, v ->
                val s = seleccionadas()
                if (v) s.add(pkg) else s.remove(pkg)
                prefs.edit().putStringSet("apps", s).apply()
            }
            col.addView(chk)
        }
        setContentView(raiz)
    }

    fun mostrarImpairs() {
        val raiz = LinearLayout(this)
        raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(Color.parseColor("#0A0A0A"))
        raiz.setPadding(dp(18), dp(20), dp(18), dp(10))
        raiz.addView(texto("Lista de Impair", 26f))
        raiz.addView(texto("Todo     Creados por ti", 17f, Color.parseColor("#1E90FF")).apply {
            setPadding(0, dp(16), 0, 0)
        })
        val card = tarjeta()
        card.addView(texto("Bloqueo total", 19f))
        card.addView(texto("Descarta todos los paquetes...", 15f, Color.GRAY))
        card.addView(texto("☁ Joannka Ping ✓", 14f, Color.GRAY).apply { setPadding(0, dp(6), 0, 0) })
        raiz.addView(card)
        val crear = Button(this); crear.text = "+  Crear Impair"; crear.textSize = 17f
        crear.setOnClickListener { mostrarCrear() }
        raiz.addView(crear)
        raiz.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) })
        raiz.addView(barraAbajo(1))
        setContentView(raiz)
    }

    fun mostrarCrear() {
        val raiz = LinearLayout(this)
        raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(Color.parseColor("#0A0A0A"))
        raiz.setPadding(dp(18), dp(20), dp(18), dp(10))
        val titulo = texto("←  Crear Impair", 24f)
        titulo.setOnClickListener { mostrarImpairs() }
        raiz.addView(titulo)
        val scroll = ScrollView(this)
        scroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        scroll.addView(col); raiz.addView(scroll)
        col.addView(texto("Nombre *", 16f).apply { setPadding(0, dp(16), 0, dp(6)) })
        col.addView(EditText(this).apply { hint = "Red 3G, red muy mala..."; setTextColor(Color.WHITE) })
        col.addView(texto("Descripción", 16f).apply { setPadding(0, dp(14), 0, dp(6)) })
        col.addView(EditText(this).apply { setTextColor(Color.WHITE) })
        col.addView(texto("Subida     Descarga", 16f, Color.parseColor("#1E90FF")).apply {
            setPadding(0, dp(18), 0, dp(6))
        })
        for (op in listOf("🕐  Retraso de red", "✕  Pérdida de paquetes", "⏸  Pausas de conexión",
            "◐  Velocidad y cola", "⇅  Orden y paquetes duplicados", "▦  Retención")) {
            val c = tarjeta(); c.addView(texto(op, 17f)); col.addView(c)
        }
        val crear = Button(this); crear.text = "Crear"; crear.textSize = 18f
        crear.setOnClickListener {
            Toast.makeText(this, "Pronto, primero el bloqueo total", Toast.LENGTH_SHORT).show()
        }
        col.addView(crear)
        setContentView(raiz)
    }

    fun mostrarAjustes() {
        val raiz = LinearLayout(this)
        raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(Color.parseColor("#0A0A0A"))
        raiz.setPadding(dp(18), dp(20), dp(18), dp(10))
        raiz.addView(texto("Ajustes", 26f))
        val card = tarjeta()
        card.addView(texto("Botón flotante", 17f))
        card.addView(texto("El tamaño y bloquear posición se ajustan desde la burbuja, dejándola presionada.", 15f, Color.GRAY).apply {
            setPadding(0, dp(8), 0, 0)
        })
        raiz.addView(card)
        raiz.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) })
        raiz.addView(barraAbajo(2))
        setContentView(raiz)
    }

    fun barraAbajo(activa: Int): LinearLayout {
        val fila = LinearLayout(this)
        fila.setPadding(0, dp(10), 0, dp(6))
        val nombres = listOf("⌂\nInicio", "▦\nImpairs", "⚙\nAjustes")
        for (i in 0..2) {
            val t = texto(nombres[i], 15f,
                if (i == activa) Color.WHITE else Color.GRAY)
            t.gravity = Gravity.CENTER
            t.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            t.setOnClickListener {
                when (i) { 0 -> mostrarInicio(); 1 -> mostrarImpairs(); else -> mostrarAjustes() }
            }
            fila.addView(t)
        }
        return fila
    }

    fun iniciar() {
        if (seleccionadas().isEmpty()) {
            Toast.makeText(this, "Elige al menos una app, por ejemplo Free Fire", Toast.LENGTH_LONG).show()
            mostrarApps(); return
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
        Toast.makeText(this, "Flotando", Toast.LENGTH_SHORT).show()
    }
    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 1 && res == RESULT_OK) flotar()
        else Toast.makeText(this, "Sin permiso VPN no bloquea", Toast.LENGTH_LONG).show()
    }
}

class PingService : VpnService() {
    lateinit var wm: WindowManager
    lateinit var p: WindowManager.LayoutParams
    lateinit var burbuja: TextView
    lateinit var panel: LinearLayout
    lateinit var txtSeg: TextView
    lateinit var barra: SeekBar
    lateinit var txtTam: TextView
    lateinit var barraTam: SeekBar
    var decimas = 20
    var tam = 56
    var bloqueando = false
    var ejecutarHasta = false
    var bloquearPos = false
    var tun: ParcelFileDescriptor? = null
    val handler = Handler(Looper.getMainLooper())

    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun fondo(color: String, radio: Int) =
        fondoDe(color, radio, resources.displayMetrics.density)
    fun texto(t: String, tamano: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = t; textSize = tamano; setTextColor(color)
    }
    fun check(t: String) = CheckBox(this).apply {
        text = t; textSize = 15f; setTextColor(Color.WHITE)
        setPadding(0, dp(8), 0, dp(8))
    }
    fun botonChico(t: String) = Button(this).apply {
        text = t; textSize = 18f
        minWidth = 0; minimumWidth = 0
        setPadding(0, 0, 0, 0)
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    }
    fun fmt(d: Int) = "${d / 10},${d % 10}"

    override fun onBind(i: Intent?) = super.onBind(i)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        p = WindowManager.LayoutParams(dp(tam), dp(tam),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        p.x = dp(16); p.y = dp(120)
        crearBurbuja(); crearPanel()
        wm.addView(burbuja, p)
    }

    fun cortarInternet() {
        try {
            val b = Builder()
                .setSession("Joannka Ping")
                .addAddress("10.0.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
            val apps = getSharedPreferences("joannka", MODE_PRIVATE)
                .getStringSet("apps", emptySet()) ?: emptySet()
            for (app in apps) {
                try { b.addAllowedApplication(app) } catch (e: Exception) { }
            }
            tun = b.establish()
        } catch (e: Exception) {
            Toast.makeText(this, "Error VPN: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun volverInternet() {
        try { tun?.close() } catch (e: Exception) { }
        tun = null
    }

    fun crearBurbuja() {
        burbuja = texto("▶", 22f)
        burbuja.gravity = Gravity.CENTER
        burbuja.background = fondo("#1A1A1A", 50)
        var dx = 0f; var dy = 0f; var ix = 0; var iy = 0
        var movio = false; var abrio = false
        val abrirLargo = Runnable { abrio = true; abrirPanel() }
        burbuja.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (bloqueando) { pararBloqueo(); return@setOnTouchListener true }
                    dx = e.rawX; dy = e.rawY; ix = p.x; iy = p.y
                    movio = false; abrio = false
                    handler.postDelayed(abrirLargo, 500)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!bloquearPos) {
                        val mx = (e.rawX - dx).toInt(); val my = (e.rawY - dy).toInt()
                        if (Math.abs(mx) > 10 || Math.abs(my) > 10) {
                            movio = true; handler.removeCallbacks(abrirLargo)
                        }
                        p.x = ix + mx; p.y = iy + my
                        wm.updateViewLayout(burbuja, p)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(abrirLargo)
                    if (!movio && !abrio) bloquear()
                }
            }
            true
        }
    }

    fun crearPanel() {
        panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(18), dp(14), dp(18), dp(18))
        panel.background = fondo("#101010", 20)

        val filaTitulo = LinearLayout(this)
        val titulo = texto("Joannka Ping", 20f)
        titulo.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val menos = texto("  —  ", 20f)
        menos.setOnClickListener { cerrarPanel() }
        filaTitulo.addView(titulo); filaTitulo.addView(menos)
        panel.addView(filaTitulo)
        arrastrar(filaTitulo)

        val paginas = Array(3) { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } }

        val filaTabs = LinearLayout(this)
        filaTabs.setPadding(0, dp(10), 0, dp(6))
        val tabs = listOf("◆", "((•))", "☰").map { icono ->
            texto(icono, 18f, Color.GRAY).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                filaTabs.addView(this)
            }
        }
        fun mostrar(n: Int) {
            for (i in 0..2) {
                paginas[i].visibility = if (i == n) View.VISIBLE else View.GONE
                tabs[i].setTextColor(if (i == n) Color.parseColor("#1E90FF") else Color.GRAY)
            }
        }
        for (i in 0..2) tabs[i].setOnClickListener { mostrar(i) }
        panel.addView(filaTabs)

        val chkHasta = check("Ejecutar hasta detener")
        chkHasta.setOnCheckedChangeListener { _, v -> ejecutarHasta = v }
        paginas[0].addView(chkHasta)

        val filaSeg = LinearLayout(this)
        filaSeg.gravity = Gravity.CENTER_VERTICAL
        txtSeg = texto("Detener: 2,0s", 16f)
        txtSeg.setSingleLine(true)
        txtSeg.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val bMenos = botonChico("-")
        val bMas = botonChico("+")
        bMenos.setOnClickListener { cambiarSeg(decimas - 1) }
        bMas.setOnClickListener { cambiarSeg(decimas + 1) }
        filaSeg.addView(txtSeg); filaSeg.addView(bMenos); filaSeg.addView(bMas)
        paginas[0].addView(filaSeg)

        barra = SeekBar(this); barra.max = 99; barra.progress = 19
        barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, prog: Int, user: Boolean) { if (user) cambiarSeg(prog + 1) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        paginas[0].addView(barra)

        val lista = texto("Lista de Impair", 16f)
        lista.setPadding(0, dp(12), 0, dp(8))
        paginas[0].addView(lista)

        val filaChips = LinearLayout(this)
        val chipTodo = texto("  Todo  ", 14f)
        chipTodo.background = fondo("#1E90FF", 20)
        chipTodo.setPadding(dp(10), dp(5), dp(10), dp(5))
        val chipMios = texto("  Creados por ti  ", 14f, Color.GRAY)
        chipMios.background = fondo("#2A2A2A", 20)
        chipMios.setPadding(dp(10), dp(5), dp(10), dp(5))
        filaChips.addView(chipTodo); filaChips.addView(chipMios)
        paginas[0].addView(filaChips)

        val impair = texto("Bloqueo total  ✓\nDescarta todo...", 15f, Color.parseColor("#1E90FF"))
        impair.setPadding(dp(12), dp(10), dp(12), dp(10))
        impair.background = fondo("#1C1C1C", 14)
        val lpImpair = LinearLayout.LayoutParams(-1, -2)
        lpImpair.topMargin = dp(12)
        impair.layoutParams = lpImpair
        paginas[0].addView(impair)

        paginas[1].addView(check("Sensor de agitación"))
        val aj1 = texto("Ajustes del sensor        >", 15f, Color.GRAY)
        aj1.setPadding(0, dp(6), 0, dp(6)); paginas[1].addView(aj1)
        paginas[1].addView(check("Sensor de botón de volumen"))
        val aj2 = texto("Ajustes del sensor        >", 15f, Color.GRAY)
        aj2.setPadding(0, dp(6), 0, dp(6)); paginas[1].addView(aj2)

        val botonFlotante = texto("Botón flotante            >", 16f)
        botonFlotante.setPadding(0, dp(8), 0, dp(8))
        paginas[2].addView(botonFlotante)

        val filaTam = LinearLayout(this)
        val lblTam = texto("Tamaño mini", 16f)
        lblTam.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        txtTam = texto("56 dp", 16f, Color.GRAY)
        filaTam.addView(lblTam); filaTam.addView(txtTam)
        paginas[2].addView(filaTam)

        barraTam = SeekBar(this); barraTam.max = 60; barraTam.progress = 16
        barraTam.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, prog: Int, user: Boolean) { if (user) cambiarTam(prog + 40) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        paginas[2].addView(barraTam)

        val chkPos = check("Bloquear posición")
        chkPos.setOnCheckedChangeListener { _, v
