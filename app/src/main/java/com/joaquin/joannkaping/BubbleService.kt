package com.joaquin.joannkaping

import android.app.Service
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.*
import android.os.*
import android.view.*
import android.widget.*
import kotlin.math.abs

class BubbleService : Service() {
    private lateinit var wm: WindowManager
    private val bubbles = mutableListOf<BubbleItem>()
    private var panel: LinearLayout? = null
    private val handler = Handler(Looper.getMainLooper())

    inner class BubbleItem(
        val id: Int, val view: TextView, val params: WindowManager.LayoutParams,
        var escena: String = when (id) { 1 -> "__bajada"; 2 -> "__subida"; else -> "__ambos" },
        var durationMs: Long = 2000L, var ejecutarHastaDetener: Boolean = false,
        var bloqueado: Boolean = false, var pausadoFijo: Boolean = false,
        var finConteo: Long = 0L, var girando: Boolean = false,
        var countRunnable: Runnable? = null, var spinRunnable: Runnable? = null
    )

    override fun onBind(intent: Intent?): IBinder? = null
    private val prefs get() = getSharedPreferences("joannka", MODE_PRIVATE)

    private fun fondo(color: String, radio: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE; cornerRadius = radio
        setColor(Color.parseColor(color)); setStroke(2, Color.parseColor("#444444"))
    }
    private fun texto(t: String, size: Float, color: String = "#FFFFFF") =
        TextView(this).apply { text = t; textSize = size; setTextColor(Color.parseColor(color)) }
    private fun fila() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    }
    private fun conAlpha(hex: String, op: Int): Int {
        val c = Color.parseColor(hex)
        return Color.argb(op * 255 / 100, Color.red(c), Color.green(c), Color.blue(c))
    }

    private fun aplicarEstilo(item: BubbleItem, progreso: Float = -1f) {
        val forma = prefs.getString("btn_forma", "circulo")
        val efecto = prefs.getString("cuenta_efecto", "relleno")
        val acento = prefs.getString("acento_color", "#2196F3")!!
        var colorFondo = conAlpha(prefs.getString("fondo_color", "#111111")!!, prefs.getInt("fondo_opacidad", 100))
        var grosor = (prefs.getInt("borde_grosor", 3) * resources.displayMetrics.density).toInt()
        var colorBorde = conAlpha(prefs.getString("borde_color", "#2196F3")!!, prefs.getInt("borde_opacidad", 100))
        if (progreso >= 0f) {
            when (efecto) {
                "relleno", "pastel" -> colorFondo = conAlpha(acento, (progreso * 100).toInt().coerceIn(10, 100))
                "anillo" -> { colorBorde = Color.parseColor(acento); grosor = ((2 + progreso * 8) * resources.displayMetrics.density).toInt() }
            }
        }
        item.view.background = GradientDrawable().apply {
            shape = if (forma == "circulo" || forma == "estrella") GradientDrawable.OVAL else GradientDrawable.RECTANGLE
            cornerRadius = when (forma) { "redondeado" -> 18 * resources.displayMetrics.density; "cuadrado" -> 4 * resources.displayMetrics.density; else -> 0f }
            setColor(colorFondo)
            if (prefs.getBoolean("borde_on", true) || efecto == "anillo") setStroke(grosor, colorBorde)
        }
        item.view.alpha = prefs.getInt("bubble_alpha", 100) / 100f
    }

    private fun mostrarPlay(item: BubbleItem) {
        item.girando = false
        item.spinRunnable?.let { handler.removeCallbacks(it) }
        item.view.text = prefs.getString("icono_play", "🚀")
        item.view.textSize = prefs.getInt("icono_play_tam", 24).toFloat()
        item.view.setTextColor(Color.parseColor(prefs.getString("icono_play_color", "#FFFFFF")))
        item.view.typeface = Typeface.DEFAULT; item.view.rotation = 0f
        aplicarEstilo(item)
    }

    private fun mostrarPausa(item: BubbleItem) {
        item.view.text = prefs.getString("icono_pausa", "❚❚")
        item.view.textSize = prefs.getInt("icono_pausa_tam", 24).toFloat()
        item.view.setTextColor(Color.parseColor(prefs.getString("icono_pausa_color", "#FFFFFF")))
        aplicarEstilo(item, 1f)
        val efecto = prefs.getString("continuo_efecto", "giro")
        if (efecto == "giro" || efecto == "anillo") {
            item.spinRunnable?.let { handler.removeCallbacks(it) }
            item.girando = true
            val spin = object : Runnable {
                override fun run() {
                    if (item.girando && item.pausadoFijo) {
                        item.view.rotation = (item.view.rotation + 12f) % 360f
                        handler.postDelayed(this, 50)
                    }
                }
            }
            item.spinRunnable = spin
            handler.post(spin)
        }
    }

    private fun sonido() {
        val nombre = prefs.getString("sonido_inicio", "Ninguno") ?: "Ninguno"
        if (nombre == "Ninguno") return
        try {
            val tono = when { nombre.startsWith("Confirm") -> ToneGenerator.TONE_PROP_ACK; nombre.startsWith("Drop") -> ToneGenerator.TONE_PROP_BEEP; else -> ToneGenerator.TONE_PROP_BEEP2 }
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tg.startTone(tono, 180); handler.postDelayed({ tg.release() }, 300)
        } catch (e: Exception) {}
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        crearBolita(1)
    }
        override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "ADD_BUBBLE" -> { val id = intent.getIntExtra("BUBBLE_ID", bubbles.size + 1); if (bubbles.none { it.id == id }) crearBolita(id) }
            "REMOVE_BUBBLE" -> { val id = intent.getIntExtra("BUBBLE_ID", -1); bubbles.find { it.id == id }?.let { eliminarBolita(it) } }
        }
        return START_STICKY
    }

    private fun crearBolita(id: Int) {
        val view = TextView(this).apply { gravity = Gravity.CENTER }
        val tamPx = (prefs.getInt("btn_tamano", 56) * resources.displayMetrics.density).toInt()
        val offset = bubbles.size * 70
        val params = WindowManager.LayoutParams(tamPx, tamPx, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = 50 + offset; y = 300 + offset
        }
        val escenaGuardada = prefs.getString("escena_bolita_$id", when (id) { 1 -> "__bajada"; 2 -> "__subida"; else -> "__ambos" })!!
        val duracionGuardada = prefs.getLong("duracion_bolita_$id", 2000L)
        val continuoGuardado = prefs.getBoolean("continuo_bolita_$id", false)
        val bloqueadoGuardado = prefs.getBoolean("bloqueado_bolita_$id", false)
        val item = BubbleItem(
            id, view, params,
            escena = escenaGuardada,
            durationMs = duracionGuardada,
            ejecutarHastaDetener = continuoGuardado,
            bloqueado = bloqueadoGuardado
        )
        mostrarPlay(item)

        var dx = 0; var dy = 0; var tx = 0f; var ty = 0f; var downAt = 0L
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = item.params.x; dy = item.params.y; tx = e.rawX; ty = e.rawY; downAt = System.currentTimeMillis() }
                MotionEvent.ACTION_MOVE -> if (!item.bloqueado) { item.params.x = dx + (e.rawX - tx).toInt(); item.params.y = dy + (e.rawY - ty).toInt(); wm.updateViewLayout(item.view, item.params) }
                MotionEvent.ACTION_UP -> if (abs(e.rawX - tx) < 15 && abs(e.rawY - ty) < 15) { if (System.currentTimeMillis() - downAt > 500) togglePanel(item) else ejecutar(item) }
            }
            true
        }
        wm.addView(view, params); bubbles.add(item)
        if (bubbles.size > prefs.getInt("total_bolitas", 1)) {
            prefs.edit().putInt("total_bolitas", bubbles.size).apply()
        }
    }

    private fun eliminarBolita(item: BubbleItem) {
        item.girando = false
        item.countRunnable?.let { handler.removeCallbacks(it) }
        item.spinRunnable?.let { handler.removeCallbacks(it) }
        if (item.pausadoFijo || System.currentTimeMillis() < item.finConteo) {
            item.pausadoFijo = false
            item.finConteo = 0L
            enviarPausa(item, 0L)
        }
        try { wm.removeView(item.view) } catch (e: Exception) {}
        bubbles.remove(item)
        if (bubbles.isEmpty()) stopSelf()
    }

    private fun enviarPausa(item: BubbleItem, ms: Long) {
        if (ms <= 0L) {
            val otraActivaMismaEscena = bubbles.any {
                it.id != item.id && it.escena == item.escena &&
                (it.pausadoFijo || System.currentTimeMillis() < it.finConteo)
            }
            if (otraActivaMismaEscena) return
        }
        prefs.edit().putString("escena_activa", item.escena).apply()
        startService(Intent(this, PingService::class.java)
            .setAction("PAUSE")
            .putExtra("duration", ms)
            .putExtra("escena", item.escena))
    }

    private fun ejecutar(item: BubbleItem) {
        if (item.ejecutarHastaDetener) {
            item.pausadoFijo = !item.pausadoFijo
            enviarPausa(item, if (item.pausadoFijo) 86400000L else 0L)
            if (item.pausadoFijo) { sonido(); mostrarPausa(item) } else mostrarPlay(item)
            return
        }
        if (System.currentTimeMillis() < item.finConteo) {
            item.finConteo = 0L; item.countRunnable?.let { handler.removeCallbacks(it) }; enviarPausa(item, 0L); mostrarPlay(item); return
        }
        sonido(); enviarPausa(item, item.durationMs); item.finConteo = System.currentTimeMillis() + item.durationMs
        val fin = item.finConteo; item.countRunnable?.let { handler.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                val falta = fin - System.currentTimeMillis()
                if (falta > 0 && item.finConteo == fin) {
                    aplicarEstilo(item, if (item.durationMs > 0) falta.toFloat() / item.durationMs else 0f)
                    if (prefs.getBoolean("digitos_on", true)) {
                        item.view.textSize = prefs.getInt("digitos_tam", 20).toFloat()
                        item.view.setTextColor(Color.parseColor(prefs.getString("acento_color", "#2196F3")))
                        item.view.typeface = when (prefs.getString("digitos_grosor", "normal")) { "fina" -> Typeface.create("sans-serif-light", Typeface.NORMAL); "negrita", "extra" -> Typeface.DEFAULT_BOLD; else -> Typeface.DEFAULT }
                        item.view.text = when (prefs.getString("digitos_formato", "1")) { "0" -> ((falta + 999) / 1000).toString(); "2" -> String.format("%.2f", falta / 1000.0).replace(".", ","); else -> String.format("%.1f", falta / 1000.0).replace(".", ",") }
                    } else item.view.text = prefs.getString("icono_pausa", "❚❚")
                    handler.postDelayed(this, 50)
                } else if (item.finConteo == fin) {
                    item.finConteo = 0L
                    mostrarPlay(item)
                }
            }
        }
        item.countRunnable = runnable; handler.post(runnable)
    }
        private fun togglePanel(item: BubbleItem) {
        if (panel != null) { closePanel(); return }
        val vistaPrincipal = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val vistaAjustes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val checkEjecutar = CheckBox(this).apply {
            text = "Ejecutar hasta detener"; setTextColor(Color.WHITE); textSize = 17f
            isChecked = item.ejecutarHastaDetener
            setOnCheckedChangeListener { _, v ->
                item.ejecutarHastaDetener = v
                prefs.edit().putBoolean("continuo_bolita_${item.id}", v).apply()
            }
        }
        val labelDetener = texto("", 18f)
        fun refrescar() { labelDetener.text = "Detener: " + String.format("%.1f", item.durationMs / 1000.0).replace(".", ",") + "s" }
        refrescar()
        val slider = SeekBar(this).apply {
            max = 100; progress = (item.durationMs / 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    if (u) {
                        item.durationMs = p * 100L
                        prefs.edit().putLong("duracion_bolita_${item.id}", item.durationMs).apply()
                        refrescar()
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        fun cambiar(delta: Long) {
            item.durationMs = (item.durationMs + delta).coerceIn(0L, 10000L)
            slider.progress = (item.durationMs / 100).toInt()
            prefs.edit().putLong("duracion_bolita_${item.id}", item.durationMs).apply()
            refrescar()
        }
        val filaDetener = fila().apply { addView(labelDetener, LinearLayout.LayoutParams(0, -2, 1f)); addView(Button(this@BubbleService).apply { text = "-"; setOnClickListener { cambiar(-100) } }); addView(Button(this@BubbleService).apply { text = "+"; setOnClickListener { cambiar(100) } }) }
        val listaImpair = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var mostrarTodo = true
        fun refrescarLista() {
            listaImpair.removeAllViews()
            val activa = item.escena
            val nombre = prefs.getString("escena_nombre", "") ?: ""
            fun opcion(clave: String, titulo: String, desc: String, fuente: String) {
                val t = titulo + if (activa == clave) "  ✓" else ""
                listaImpair.addView(texto("$t\n$desc\n☁ $fuente", 17f, if (activa == clave) "#2196F3" else "#FFFFFF").apply {
                    background = fondo("#222222", 30f); setPadding(30, 25, 30, 25); layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }; isClickable = true
                    setOnClickListener {
                        item.escena = clave
                        prefs.edit().putString("escena_bolita_${item.id}", clave).putString("escena_activa", clave).apply()
                        Toast.makeText(this@BubbleService, "Bolita #${item.id}: $titulo", Toast.LENGTH_SHORT).show()
                        refrescarLista()
                    }
                })
            }
            if (mostrarTodo) {
                opcion("__subida", "Bloqueo subida", "Congela solo tu subida...", "Joannka Ping")
                opcion("__bajada", "Bloqueo bajada", "Congela solo tu bajada...", "Joannka Ping")
                opcion("__ambos", "Bloqueo ambos", "Congela subida y bajada...", "Joannka Ping")
                opcion("__ghost", "Ghost Mode", "Retiene posición y libera en saltitos...", "Joannka Ping")
            }
            if (nombre.isNotEmpty()) opcion(nombre, nombre, prefs.getString("escena_desc", "") ?: "", "Creados por ti")
        }
        val btnTodo = Button(this).apply { text = "Todo" }; val btnCreados = Button(this).apply { text = "Creados por ti" }
        fun pintarLista(todo: Boolean) { mostrarTodo = todo; btnTodo.setBackgroundColor(Color.parseColor(if (todo) "#2196F3" else "#333333")); btnCreados.setBackgroundColor(Color.parseColor(if (todo) "#333333" else "#2196F3")); btnTodo.setTextColor(Color.WHITE); btnCreados.setTextColor(Color.WHITE); refrescarLista() }
        btnTodo.setOnClickListener { pintarLista(true) }; btnCreados.setOnClickListener { pintarLista(false) }; pintarLista(true)
        vistaPrincipal.apply { addView(checkEjecutar); addView(filaDetener); addView(slider); addView(texto("Acción de Bolita #${item.id}", 18f)); addView(fila().apply { addView(btnTodo); addView(btnCreados) }); addView(listaImpair) }
                val tamActual = (item.params.width / resources.displayMetrics.density).toInt()
        val labelDp = texto("$tamActual dp", 16f, "#AAAAAA")
        val sliderTam = SeekBar(this).apply { max = 54; progress = (tamActual - 36).coerceIn(0, 54); setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { val dp = 36 + p; labelDp.text = "$dp dp"; prefs.edit().putInt("btn_tamano", dp).apply(); val px = (dp * resources.displayMetrics.density).toInt(); item.params.width = px; item.params.height = px; wm.updateViewLayout(item.view, item.params) }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) }
        val alphaGuardado = (item.view.alpha * 100).toInt()
        val labelAlpha = texto("$alphaGuardado%", 16f, "#AAAAAA")
        val sliderAlpha = SeekBar(this).apply { max = 90; progress = (alphaGuardado - 10).coerceIn(0, 90); setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { val valor = p + 10; labelAlpha.text = "$valor%"; item.view.alpha = valor / 100f; prefs.edit().putInt("bubble_alpha", valor).apply() }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} }) }
        vistaAjustes.apply {
            addView(fila().apply { addView(texto("Botón flotante #${item.id}", 18f), LinearLayout.LayoutParams(0, -2, 1f)); addView(texto(">", 18f)) })
            addView(fila().apply { addView(texto("Tamaño mini", 18f), LinearLayout.LayoutParams(0, -2, 1f)); addView(labelDp) }); addView(sliderTam)
            addView(fila().apply { addView(texto("Transparencia del icono", 18f), LinearLayout.LayoutParams(0, -2, 1f)); addView(labelAlpha) }); addView(sliderAlpha)
            addView(CheckBox(this@BubbleService).apply {
                text = "Bloquear posición"; setTextColor(Color.WHITE); textSize = 17f; isChecked = item.bloqueado
                setOnCheckedChangeListener { _, v ->
                    item.bloqueado = v
                    prefs.edit().putBoolean("bloqueado_bolita_${item.id}", v).apply()
                }
            })
            addView(Button(this@BubbleService).apply { text = "+ Crear nueva bolita"; setOnClickListener { val sigId = (bubbles.maxOfOrNull { it.id } ?: 0) + 1; crearBolita(sigId); Toast.makeText(this@BubbleService, "Bolita #$sigId creada", Toast.LENGTH_SHORT).show() } })
            if (bubbles.size > 1) addView(Button(this@BubbleService).apply { text = "Eliminar esta bolita (#${item.id})"; setTextColor(Color.parseColor("#FF5252")); setOnClickListener { closePanel(); eliminarBolita(item) } })
        }
        val btnMenu = texto("≡", 26f).apply { setPadding(40, 0, 10, 0); setOnClickListener { val aj = vistaAjustes.visibility == View.GONE; vistaAjustes.visibility = if (aj) View.VISIBLE else View.GONE; vistaPrincipal.visibility = if (aj) View.GONE else View.VISIBLE; setTextColor(Color.parseColor(if (aj) "#2196F3" else "#FFFFFF")) } }
        val contenido = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(vistaPrincipal); addView(vistaAjustes) }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(contenido); layoutParams = LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.62).toInt()) }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = fondo("#1C1C1E", 45f); setPadding(45, 35, 45, 40)
            addView(fila().apply { addView(texto("Joannka Ping (#${item.id})", 22f), LinearLayout.LayoutParams(0, -2, 1f)); addView(texto("—", 22f).apply { setOnClickListener { closePanel() } }) })
            addView(fila().apply { gravity = Gravity.CENTER; addView(texto("◆", 20f, "#2196F3").apply { setPadding(40, 10, 40, 10) }); addView(texto("((•))", 20f).apply { setPadding(40, 10, 40, 10) }); addView(btnMenu) })
            addView(scroll)
        }
        val p = WindowManager.LayoutParams((resources.displayMetrics.widthPixels * 0.82).toInt(), WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START; x = 60; y = item.params.y + 180
        }
        wm.addView(panel, p)
    }

    private fun closePanel() { panel?.let { wm.removeView(it) }; panel = null }

    override fun onDestroy() {
        closePanel()
        bubbles.forEach {
            it.girando = false
            it.countRunnable?.let { r -> handler.removeCallbacks(r) }
            it.spinRunnable?.let { r -> handler.removeCallbacks(r) }
            try { wm.removeView(it.view) } catch (e: Exception) {}
        }
        bubbles.clear()
        super.onDestroy()
    }
}
