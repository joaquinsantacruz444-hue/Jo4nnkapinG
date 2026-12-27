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
import java.io.FileInputStream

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
            tun = Builder()
                .setSession("Joannka Ping")
                .addAddress("10.0.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("8.8.8.8")
                .establish()
            val t = tun
            if (t != null) Thread {
                try {
                    val input = FileInputStream(t.fileDescriptor)
                    val buf = ByteArray(32767)
                    while (input.read(buf) > 0) { }
                } catch (e: Exception) { }
            }.start()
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
        paginas[0].
