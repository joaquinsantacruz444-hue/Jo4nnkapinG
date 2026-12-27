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

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val titulo = TextView(this); titulo.text = "Joannka Ping"; titulo.textSize = 28f
        val btn = Button(this); btn.text = "▶ VENTANA FLOTANTE"
        val stop = Button(this); stop.text = "DETENER"
        val l = LinearLayout(this); l.orientation = LinearLayout.VERTICAL
        l.setPadding(60, 80, 60, 60)
        l.addView(titulo); l.addView(btn); l.addView(stop)
        setContentView(l)
        btn.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                Toast.makeText(this, "Activa el permiso y regresa", Toast.LENGTH_LONG).show()
            } else {
                val vpn = VpnService.prepare(this)
                if (vpn != null) startActivityForResult(vpn, 1)
                else flotar()
            }
        }
        stop.setOnClickListener { stopService(Intent(this, PingService::class.java)) }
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
    fun fondo(color: String, radio: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(radio).toFloat()
        setStroke(dp(1), Color.parseColor("#333333"))
    }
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
            val juegos = listOf(
                "com.dts.freefireth", "com.dts.freefiremax",
                "com.roblox.client", "com.tencent.ig",
                "com.mobile.legends", "com.activision.callofduty.shooter",
                "com.supercell.brawlstars", "com.supercell.clashroyale",
                "com.mojang.minecraftpe", "com.innersloth.spacemafia",
                "jp.konami.pesam", "com.ea.gp.fifamobile"
            )
            var alguno = false
            for (j in juegos) {
                try { b.addAllowedApplication(j); alguno = true } catch (e: Exception) { }
            }
            if (!alguno) {
                Toast.makeText(this, "No tienes ninguno de la lista", Toast.LENGTH_LONG).show()
                return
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
        chkPos.setOnCheckedChangeListener { _, v -> bloquearPos = v }
        paginas[2].addView(chkPos)

        for (pag in paginas) panel.addView(pag)
        mostrar(0)
    }

    fun cambiarSeg(nuevo: Int) {
        decimas = nuevo.coerceIn(1, 100)
        txtSeg.text = "Detener: ${fmt(decimas)}s"
        barra.progress = decimas - 1
    }

    fun cambiarTam(nuevo: Int) {
        tam = nuevo.coerceIn(40, 100)
        txtTam.text = "$tam dp"
        barraTam.progress = tam - 40
        burbuja.textSize = tam * 0.4f
    }

    fun pararBloqueo() {
        volverInternet()
        bloqueando = false
        handler.removeCallbacksAndMessages(null)
        burbuja.text = "▶"
        burbuja.textSize = tam * 0.4f
        burbuja.background = fondo("#1A1A1A", 50)
    }

    fun bloquear() {
        if (bloqueando) { pararBloqueo(); return }
        bloqueando = true
        cortarInternet()
        burbuja.background = fondo("#1E90FF", 50)
        if (ejecutarHasta) {
            burbuja.text = "■"
            return
        }
        var quedan = decimas
        burbuja.textSize = tam * 0.32f
        burbuja.text = fmt(quedan)
        val cuenta = object : Runnable {
            override fun run() {
                quedan--
                if (quedan > 0) {
                    burbuja.text = fmt(quedan)
                    handler.postDelayed(this, 100)
                } else pararBloqueo()
            }
        }
        handler.postDelayed(cuenta, 100)
    }

    fun abrirPanel() {
        if (bloqueando) return
        wm.removeView(burbuja)
        p.width = dp(320); p.height = -2
        wm.addView(panel, p)
    }

    fun cerrarPanel() {
        wm.removeView(panel)
        p.width = dp(tam); p.height = dp(tam)
        wm.addView(burbuja, p)
    }

    fun arrastrar(v: View) {
        var dx = 0f; var dy = 0f; var ix = 0; var iy = 0
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; ix = p.x; iy = p.y }
                MotionEvent.ACTION_MOVE -> {
                    p.x = ix + (e.rawX - dx).toInt()
                    p.y = iy + (e.rawY - dy).toInt()
                    wm.updateViewLayout(panel, p)
                }
            }
            true
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        pararBloqueo()
        try { wm.removeView(burbuja) } catch (e: Exception) {}
        try { wm.removeView(panel) } catch (e: Exception) {}
    }
}
