package com.joaquin.joannkaping

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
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

    override fun onBind(intent: Intent?): IBinder? = null

    private fun fondo(color: String, radio: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radio
        setColor(Color.parseColor(color))
        setStroke(2, Color.parseColor("#444444"))
    }
    private fun texto(t: String, size: Float, color: String = "#FFFFFF") =
        TextView(this).apply { text = t; textSize = size; setTextColor(Color.parseColor(color)) }
    private fun fila() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
        bubble = TextView(this).apply {
            text = "🚀"; textSize = 24f; gravity = Gravity.CENTER
            alpha = prefs.getInt("bubble_alpha", 100) / 100f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#111111"))
                setStroke(3, Color.parseColor("#2196F3"))
            }
        }
        params = WindowManager.LayoutParams(
            160, 160,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 50; y = 300 }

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
            bubble.text = if (pausadoFijo) "■" else "🚀"
            return
        }
        if (System.currentTimeMillis() < finConteo) {
            finConteo = 0L
            handler.removeCallbacksAndMessages(null)
            enviarPausa(0L)
            bubble.text = "🚀"
            return
        }
        enviarPausa(durationMs)
        finConteo = System.currentTimeMillis() + durationMs
        val fin = finConteo
        handler.removeCallbacksAndMessages(null)
        handler.post(object : Runnable {
            override fun run() {
                val falta = fin - System.currentTimeMillis()
                if (falta > 0 && finConteo == fin) {
                    bubble.text = String.format("%.1f", falta / 1000.0).replace(".", ",")
                    handler.postDelayed(this, 100)
                } else if (finConteo == fin) {
                    finConteo = 0L
                    bubble.text = "🚀"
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
            addView(Button(this@BubbleService).apply {
                text = "-"; setOnClickListener { cambiar(-100) }
            })
            addView(Button(this@BubbleService).apply {
                text = "+"; setOnClickListener { cambiar(100) }
            })
        }

        val prefs = getSharedPreferences("joannka", MODE_PRIVATE)
        val listaImpair = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var mostrarTodo = true
        fun refrescarLista() {
            listaImpair.removeAllViews()
            var activa = prefs.getString("escena_activa", "") ?: ""
            if (activa.isEmpty()) activa = "__bajada"
            val nombre = prefs.getString("escena_nombre", "") ?: ""
            fun opcion(clave: String, titulo: String, desc: String, fuente: String) {
                val t = titulo + if (activa == clave) "  ✓" else ""
                listaImpair.addView(texto(
                    t + "\n" + desc + "\n☁ " + fuente, 17f,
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
            if (nombre.isNotEmpty()) {
                opcion(nombre, nombre, prefs.getString("escena_desc", "") ?: "", "Creados por ti")
            }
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

        val labelDp = texto("56 dp", 16f, "#AAAAAA")
        val sliderTam = SeekBar(this).apply {
            max = 40; progress = 16
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    val dp = 40 + p
                    labelDp.text = "$dp dp"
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
            addView(vistaPrincipal)
            addView(vistaAjustes)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(contenido)
            layoutParams = LinearLayout.LayoutParams(
                -1, (resources.displayMetrics.heightPixels * 0.62).toInt())
        }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fondo("#1C1C1E", 45f)
            setPadding(45, 35, 45, 40)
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
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 60; y = params.y + 180
        }
        wm.addView(panel, p)
    }

    private fun closePanel() {
        panel?.let { wm.removeView(it) }
        panel = null
    }

    override fun onDestroy() {
        closePanel()
        if (::bubble.isInitialized) wm.removeView(bubble)
        super.onDestroy()
    }
}
