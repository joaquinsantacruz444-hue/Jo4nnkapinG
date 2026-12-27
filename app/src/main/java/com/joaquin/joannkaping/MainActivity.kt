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
        card.addView(tx("⊕  Seleccionar apps", 20f).apply { gravity = Gravity.CENTER })
        var sub = "Simula las condiciones de red de las apps que elijas"
        if (sel().isNotEmpty()) sub = sel().joinToString(", ") { nombreDe(it) }
        card.addView(tx(sub, 15f, Color.GRAY).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(14))
        })
        card.setOnClickListener { apps() }
        val btn = Button(this); btn.text = "🚀  Iniciar"; btn.textSize = 18f
        btn.setTextColor(Color.WHITE)
        btn.background = fondoDe("#1E90FF", 14, resources.displayMetrics.density)
        btn.layoutParams = LinearLayout.LayoutParams(-1, dp(56))
        btn.setOnClickListener { iniciar() }
        card.addView(btn); col.addView(card)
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
        val stop = Button(this); stop.text = "DETENER"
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
    lateinit var barraSeg: SeekBar
    lateinit var txtTam: TextView
    lateinit var barraTam: SeekBar
    var decimas = 20; var tam = 56
    var bloqueando = false; var ejecutarHasta = false; var bloquearPos = false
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
       
