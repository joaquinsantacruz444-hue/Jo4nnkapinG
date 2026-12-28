package com.joaquin.joannkaping

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class BubbleService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var bubble: TextView
    private lateinit var params: WindowManager.LayoutParams
    private var panel: LinearLayout? = null
    private val handler = Handler(Looper.getMainLooper())
    private var durationMs = 2000L
    private var ejecutarHastaDetener = false
    private var bloqueado = false
    private var pausadoFijo = false
    private var finConteo = 0L
    private var girando = false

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

    private fun aplicarEstilo(progreso: Float = -1f) {
        val forma = prefs.getString("btn_forma", "circulo")
        val efecto = prefs.getString("cuenta_efecto", "relleno")
        val acento = prefs.getString("acento_color", "#2196F3")!!
        var colorFondo = conAlpha(prefs.getString("fondo_color", "#111111")!!,
            prefs.getInt("fondo_opacidad", 100))
        var grosor = (prefs.getInt("borde_grosor", 3) * resources.displayMetrics.density).toInt()
        var colorBorde = conAlpha(prefs.getString("borde_color", "#2196F3")!!,
            prefs.getInt("borde_opacidad", 100))
        if (progreso >= 0f) {
            when (efecto) {
                "relleno", "pastel" -> colorFondo = conAlpha(acento, (progreso * 100).toInt().coerceIn(10, 100))
                "anillo" -> {
                    colorBorde = Color.parseColor(acento)
                    grosor = ((2 + progreso * 8) * resources.displayMetrics.density).toInt()
                }
            }
        }
        bubble.background = GradientDrawable().apply {
            shape = if (forma == "circulo" || forma == "estrella") GradientDrawable.OVAL else GradientDrawable.RECTANGLE
            cornerRadius = when (forma) {
                "redondeado" -> 18 * resources.displayMetrics.density
                "cuadrado" -> 4 * resources.displayMetrics.density
                else -> 0f
            }
            setColor(colorFondo)
            if (prefs.getBoolean("borde_on", true) || efecto == "anillo") setStroke(grosor, colorBorde)
        }
        bubble.alpha = prefs.getInt("bubble_alpha", 100) / 100f
    }

    private fun mostrarPlay() {
        bubble.text = prefs.getString("icono_play", "🚀")
        bubble.textSize = prefs.getInt("icono_play_tam", 24).toFloat()
        bubble.setTextColor(Color.parseColor(prefs.getString("icono_play_color", "#FFFFFF")))
        bubble.typeface = Typeface.DEFAULT
        bubble.rotation = 0f; girando = false
        aplicarEstilo()
    }
    private fun mostrarPausa() {
        bubble.text = prefs.getString("icono_pausa", "❚❚")
        bubble.textSize = prefs.getInt("icono_pausa_tam", 24).toFloat()
        bubble.setTextColor(Color.parseColor(prefs.getString("icono_pausa_color", "#FFFFFF")))
        aplicarEstilo()
        val efecto = prefs.getString("continuo_efecto", "giro")
        if (efecto == "giro" || efecto == "anillo") {
            girando = true
            handler.post(object : Runnable {
                override fun run() {
                    if (girando && pausadoFijo) {
                        bubble.rotation = (bubble.rotation + 12f) % 360f
                        handler.postDelayed(this, 50)
                    }
                }
            })
        }
    }
    private fun sonido() {
        val nombre = prefs.getString("sonido_inicio", "Ninguno") ?: "Ninguno"
        if (nombre == "Ninguno") return
        try {
            val tono = when {
                nombre.startsWith("Confirm") -> ToneGenerator.TONE_PROP_ACK
                nombre.startsWith("Drop") -> ToneGenerator.TONE_PROP_BEEP
                else -> ToneGenerator.TONE_PROP_BEEP2
            }
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tg.startTone(tono, 180)
            handler.postDelayed({ tg.release() }, 300)
        } catch (e: Exception) {}
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        bubble = TextView(this).apply { gravity = Gravity.CENTER }
        val tamPx = (prefs.getInt("btn_tamano", 56) * resources.displayMetrics.density).toInt()
        params = WindowManager.LayoutParams(
            tamPx, tamPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 50; y = 300 }
        mostrarPlay()

        var dx = 0; var dy = 0; var tx = 0f; var ty = 0f; var downAt = 0L
        bubble.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = params.x; dy = params.y; tx = e.rawX; ty = e.rawY
                    downAt = System.currentTimeMillis()
                }
                MotionEvent.ACTION_MOVE -> if (!bloqueado) {
                    params.x = dx + (e.rawX - tx).toInt()
                    params.y = dy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(bubble, params)
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(e.rawX - tx) < 15 && abs(e.rawY - ty) < 15) {
                        if (System.currentTimeMillis() - downAt > 500) togglePanel()
                        else ejecutar()
                    }
                }
            }
            true
        }
        wm.addView(bubble, params)
    }

    private fun enviarPausa(ms: Long) {
        startService(Intent(this, PingService::class.java)
            .setAction("PAUSE").putExtra("duration", ms))
    }

    private fun ejecutar() {
        if (ejecutarHastaDetener) {
            pausadoFijo = !pausadoFijo
            enviarPausa(if (pausadoFijo) 86400000L else 0L)
            if (pausadoFijo) { sonido(); mostrarPausa() } else mostrarPlay()
            return
        }
        if (System.currentTimeMillis() < finConteo) {
            finConteo = 0L
            handler.removeCallbacksAndMessages(null)
            enviarPausa(0L); mostrarPlay()
            return
        }
        sonido()
        enviarPausa(durationMs)
        finConteo = System.currentTimeMillis() + durationMs
        val fin = finConteo
        handler.removeCallbacksAndMessages(null)
        handler.post(object : Runnable {
            override fun run() {
                val falta = fin - System.currentTimeMillis()
                if (falta > 0 && finConteo == fin) {
                    val progreso = if (durationMs > 0) falta.toFloat() / durationMs else 0f
                    aplicarEstilo(progreso)
                    if (prefs.getBoolean("digitos_on", true)) {
                        bubble.textSize = prefs.getInt("digitos_tam", 20).toFloat()
                        bubble.setTextColor(Color.parseColor(prefs.getString("acento_color", "#2196F3")))
                        bubble.typeface = when (prefs.getString("digitos_grosor", "normal")) {
                            "fina" -> Typeface.create("sans-serif-light", Typeface.NORMAL)
                            "negrita", "extra" -> Typeface.DEFAULT_BOLD
                            else -> Typeface.DEFAULT
                        }
                        bubble.text = when (prefs.getString("digitos_formato", "1")) {
                            "0" -> ((falta + 999) / 1000).toString()
                            "2" -> String.format("%.2f", falta / 1000.0).replace(".", ",")
                            else -> String.format("%.1f", falta / 1000.0).replace(".", ",")
                        }
                    } else {
                        bubble.text = prefs.getString("icono_pausa", "❚❚")
                    }
                    handler.postDelayed(this, 50)
                } else if (finConteo == fin) {
                    finConteo = 0L; mostrarPlay()
                }
            }
        })
    }

    private fun togglePanel() {
        if (panel != null) { closePanel(); return }
        val vistaPrincipal = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val vistaAjustes = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
        }
        val checkEjecutar = CheckBox(this).apply {
            text = "Ejecutar hasta detener"; setTextColor(Color.WHITE); textSize = 17f
            isChecked = ejecutarHastaDetener
            setOnCheckedChangeListener { _, v -> ejecutarHastaDetener = v }
        }
        val labelDetener = texto("", 18f)
        fun refrescar() {
            labelDetener.text = "Detener: " +
                String.format("%.1f", durationMs / 1000.0).replace(".", ",") + "s"
        }
        refrescar()
        val slider = SeekBar(this).apply {
            max = 100; progress = (durationMs / 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    if (u) { durationMs = p * 100L; refrescar() }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        fun cambiar(delta: Long) {
            durationMs = (durationMs + delta).coerceIn(0L, 10000L)
            slider.progress = (durationMs / 100).toInt(); refrescar()
        }
        val filaDetener = fila().apply {
            addView(labelDetener, LinearLayout.LayoutParams(0, -2, 1f))
            addView(Button(this@BubbleService).apply { text = "-"; setOnClickListener { cambiar(-100) } })
            addView(Button(this@BubbleService).apply { text = "+"; setOnClickListener { cambiar(100) } })
        }
        val listaImpair = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var mostrarTodo = true
        fun refrescarLista() {
            listaImpair.removeAllViews()
            var activa = prefs.getString("escena_activa", "") ?: ""
            if (activa.isEmpty()) activa = "__bajada"
            val nombre = prefs.getString("escena_nombre", "") ?: ""
            fun opcion(clave: String, titulo: String, desc: String, fuente: String) {
                val t = titulo + if (activa == clave) "  ✓" else ""
                listaImpair.addView(texto(t + "\n" + desc + "\n☁ " + fuente, 17f,
                    if (activa == clave) "#2196F3" else "#FFFFFF").apply {
                    background = fondo("#222222", 30f); setPadding(30, 25, 30, 25)
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20 }
                    isClickable = true
                    setOnClickListener {
                        prefs.edit().putString("escena_activa", clave).commit()
                        Toast.makeText(this@BubbleService, "Seleccionado: $titulo", Toast.LENGTH_SHORT).show()
                        refrescarLista()
                    }
                })
            }
            if (mostrarTodo) {
                opcion("__subida", "Bloqueo subida", "Congela solo tu subida...", "Joannka Ping")
                opcion("__bajada", "Bloqueo bajada", "Congela solo tu bajada...", "Joannka Ping")
                opcion("__ambos", "Bloqueo ambos", "Congela subida y bajada...", "Joannka Ping")
            }
            if (nombre.isNotEmpty()) opcion(nombre, nombre, prefs.getString("escena_desc", "") ?: "", "Creados por ti")
        }
        val btnTodo = Button(this).apply { text = "Todo" }
        val btnCreados = Button(this).apply { text = "Creados por ti" }
        fun pintarLista(todo: Boolean) {
            mostrarTodo = todo
            btnTodo.setBackgroundColor(Color.parseColor(if (todo) "#2196F3" else "#333333"))
            btnCreados.setBackgroundColor(Color.parseColor(if (todo) "#333333" else "#2196F3"))
            btnTodo.setTextColor(Color.WHITE); btnCreados.setTextColor(Color.WHITE)
            refrescarLista()
        }
        btnTodo.setOnClickListener { pintarLista(true) }
        btnCreados.setOnClickListener { pintarLista(false) }
        pintarLista(true)
        vistaPrincipal.addView(checkEjecutar)
        vistaPrincipal.addView(filaDetener)
        vistaPrincipal.addView(slider)
        vistaPrincipal.addView(texto("Lista de Impair", 18f))
        vistaPrincipal.addView(fila().apply { addView(btnTodo); addView(btnCreados) })
        vistaPrincipal.addView(listaImpair)

        val tamActual = prefs.getInt("btn_tamano", 56)
        val labelDp = texto("$tamActual dp", 16f, "#AAAAAA")
        val sliderTam = SeekBar(this).apply {
            max = 54; progress = (tamActual - 36).coerceIn(0, 54)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    val dp = 36 + p
                    labelDp.text = "$dp dp"
                    prefs.edit().putInt("btn_tamano", dp).apply()
                    val px = (dp * resources.displayMetrics.density).toInt()
                    params.width = px; params.height = px
                    wm.updateViewLayout(bubble, params)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        vistaAjustes.addView(fila().apply {
            addView(texto("Botón flotante", 18f), LinearLayout.LayoutParams(0, -2, 1f))
            addView(texto(">", 18f))
        })
        vistaAjustes.addView(fila().apply {
            addView(texto("Tamaño mini", 18f), LinearLayout.LayoutParams(0, -2, 1f))
            addView(labelDp)
        })
        vistaAjustes.addView(sliderTam)
        val alphaGuardado = prefs.getInt("bubble_alpha", 100)
        val labelAlpha = texto("$alphaGuardado%", 16f, "#AAAAAA")
        val sliderAlpha = SeekBar(this).apply {
            max = 90; progress = (alphaGuardado - 10).coerceIn(0, 90)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    val valor = p + 10
                    labelAlpha.text = "$valor%"
                    bubble.alpha = valor / 100f
                    prefs.edit().putInt("bubble_alpha", valor).apply()
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        vistaAjustes.addView(fila().apply {
            addView(texto("Transparencia del icono", 18f), LinearLayout.LayoutParams(0, -2, 1f))
            addView(labelAlpha)
        })
        vistaAjustes.addView(sliderAlpha)
        vistaAjustes.addView(CheckBox(this).apply {
            text = "Bloquear posición"; setTextColor(Color.WHITE); textSize = 17f
            isChecked = bloqueado
            setOnCheckedChangeListener { _, v -> bloqueado = v }
        })
        val btnMenu = texto("≡", 26f).apply {
            setPadding(40, 0, 10, 0)
            setOnClickListener {
                val ajustes = vistaAjustes.visibility == View.GONE
                vistaAjustes.visibility = if (ajustes) View.VISIBLE else View.GONE
                vistaPrincipal.visibility = if (ajustes) View.GONE else View.VISIBLE
                setTextColor(Color.parseColor(if (ajustes) "#2196F3" else "#FFFFFF"))
            }
        }
        val contenido = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(vistaPrincipal); addView(vistaAjustes)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true; addView(contenido)
            layoutParams = LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.62).toInt())
        }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fondo("#1C1C1E", 45f); setPadding(45, 35, 45, 40)
            addView(fila().apply {
                addView(texto("Joannka Ping", 22f), LinearLayout.LayoutParams(0, -2, 1f))
                addView(texto("—", 22f).apply { setOnClickListener { closePanel() } })
            })
            addView(fila().apply {
                gravity = Gravity.CENTER
                addView(texto("◆", 20f, "#2196F3").apply { setPadding(40, 10, 40, 10) })
                addView(texto("((•))", 20f).apply { setPadding(40, 10, 40, 10) })
                addView(btnMenu)
            })
            addView(scroll)
        }
        val p = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.82).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 60; y = params.y + 180 }
        wm.addView(panel, p)
    }

    private fun closePanel() { panel?.let { wm.removeView(it) }; panel = null }
    override fun onDestroy() {
        closePanel()
        if (::bubble.isInitialized) wm.removeView(bubble)
        super.onDestroy()
    }
}
