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
    lateinit var btnBloqueo: Button
    var seg = 2
    var bloqueando = false
    var tun: ParcelFileDescriptor? = null
    val handler = Handler(Looper.getMainLooper())

    fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    fun fondo(color: String, radio: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(radio).toFloat()
        setStroke(dp(1), Color.parseColor("#444444"))
    }
    fun texto(t: String, tam: Float, color: Int) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(color)
    }

    override fun onBind(i: Intent?) = super.onBind(i)

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        p = WindowManager.LayoutParams(dp(56), dp(56),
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
        burbuja = texto("▶", 22f, Color.WHITE)
        burbuja.gravity = Gravity.CENTER
        burbuja.background = fondo("#1A1A1A", 28)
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
                    val mx = (e.rawX - dx).toInt(); val my = (e.rawY - dy).toInt()
                    if (Math.abs(mx) > 10 || Math.abs(my) > 10) {
                        movio = true; handler.removeCallbacks(abrirLargo)
                    }
                    p.x = ix + mx; p.y = iy + my
                    wm.updateViewLayout(burbuja, p)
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
        panel.setPadding(dp(16), dp(12), dp(16), dp(16))
        panel.background = fondo("#141414", 18)

        val filaTitulo = LinearLayout(this)
        val titulo = texto("Joannka Ping", 20f, Color.WHITE)
        titulo.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val menos = texto("  —  ", 20f, Color.WHITE)
        menos.setOnClickListener { cerrarPanel() }
        filaTitulo.addView(titulo); filaTitulo.addView(menos)
        panel.addView(filaTitulo)
        arrastrar(filaTitulo)

        val sub = texto("Bloqueo total", 14f, Color.parseColor("#1E90FF"))
        sub.setPadding(0, dp(10), 0, dp(6))
        panel.addView(sub)

        val filaSeg = LinearLayout(this)
        filaSeg.gravity = Gravity.CENTER_VERTICAL
        txtSeg = texto("Detener de: 2s", 15f, Color.WHITE)
        txtSeg.setSingleLine(true)
        txtSeg.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val bMenos = Button(this); bMenos.text = "-"
        val bMas = Button(this); bMas.text = "+"
        bMenos.setOnClickListener { cambiarSeg(seg - 1) }
        bMas.setOnClickListener { cambiarSeg(seg + 1) }
        filaSeg.addView(txtSeg); filaSeg.addView(bMenos); filaSeg.addView(bMas)
        panel.addView(filaSeg)

        barra = SeekBar(this); barra.max = 9; barra.progress = 1
        barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, prog: Int, user: Boolean) { if (user) cambiarSeg(prog + 1) }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        panel.addView(barra)

        btnBloqueo = Button(this)
        btnBloqueo.text = "▶  BLOQUEAR 2s"
        btnBloqueo.setTextColor(Color.WHITE)
        btnBloqueo.background = fondo("#1E90FF", 24)
        btnBloqueo.setOnClickListener { cerrarPanel(); bloquear() }
        panel.addView(btnBloqueo)
    }

    fun cambiarSeg(nuevo: Int) {
        seg = nuevo.coerceIn(1, 10)
        txtSeg.text = "Detener de: ${seg}s"
        barra.progress = seg - 1
        if (!bloqueando) btnBloqueo.text = "▶  BLOQUEAR ${seg}s"
    }

    fun bloquear() {
        if (bloqueando) return
        bloqueando = true
        cortarInternet()
        var quedan = seg
        burbuja.background = fondo("#B00020", 28)
        burbuja.text = "$quedan"
        val cuenta = object : Runnable {
            override fun run() {
                quedan--
                if (quedan > 0) {
                    burbuja.text = "$quedan"
                    handler.postDelayed(this, 1000)
                } else {
                    volverInternet()
                    bloqueando = false
                    burbuja.text = "▶"
                    burbuja.background = fondo("#1A1A1A", 28)
                }
            }
        }
        handler.postDelayed(cuenta, 1000)
    }

    fun abrirPanel() {
        if (bloqueando) return
        wm.removeView(burbuja)
        p.width = dp(300); p.height = -2
        wm.addView(panel, p)
    }

    fun cerrarPanel() {
        wm.removeView(panel)
        p.width = dp(56); p.height = dp(56)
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
        volverInternet()
        handler.removeCallbacksAndMessages(null)
        try { wm.removeView(burbuja) } catch (e: Exception) {}
        try { wm.removeView(panel) } catch (e: Exception) {}
    }
}
