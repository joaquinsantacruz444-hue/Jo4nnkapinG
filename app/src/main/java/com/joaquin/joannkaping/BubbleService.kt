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
    private val bubbles = mutableListOf<BubbleItem>()
    private var panel: LinearLayout? = null
    private val handler = Handler(Looper.getMainLooper())

    inner class BubbleItem(
        val id: Int,
        val view: TextView,
        val params: WindowManager.LayoutParams,
        var durationMs: Long = 2000L,
        var ejecutarHastaDetener: Boolean = false,
        var bloqueado: Boolean = false,
        var pausadoFijo: Boolean = false,
        var finConteo: Long = 0L,
        var girando: Boolean = false,
        var countRunnable: Runnable? = null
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
        item.view.background = GradientDrawable().apply {
            shape = if (forma == "circulo" || forma == "estrella") GradientDrawable.OVAL else GradientDrawable.RECTANGLE
            cornerRadius = when (forma) {
                "redondeado" -> 18 * resources.displayMetrics.density
                "cuadrado" -> 4 * resources.displayMetrics.density
                else -> 0f
            }
            setColor(colorFondo)
            if (prefs.getBoolean("borde_on", true) || efecto == "anillo") setStroke(grosor, colorBorde)
        }
        item.view.alpha = prefs.getInt("bubble_alpha", 100) / 100f
    }

    private fun mostrarPlay(item: BubbleItem) {
        item.view.text = prefs.getString("icono_play", "🚀")
        item.view.textSize = prefs.getInt("icono_play_tam", 24).toFloat()
        item.view.setTextColor(Color.parseColor(prefs.getString("icono_play_color", "#FFFFFF")))
        item.view.typeface = Typeface.DEFAULT
        item.view.rotation = 0f; item.girando = false
        aplicarEstilo(item)
    }

    private fun mostrarPausa(item: BubbleItem) {
        item.view.text = prefs.getString("icono_pausa", "❚❚")
        item.view.textSize = prefs.getInt("icono_pausa_tam", 24).toFloat()
        item.view.setTextColor(Color.parseColor(prefs.getString("icono_pausa_color", "#FFFFFF")))
        aplicarEstilo(item)
        val efecto = prefs.getString("continuo_efecto", "giro")
        if (efecto == "giro" || efecto == "anillo") {
            item.girando = true
            handler.post(object : Runnable {
                override fun run() {
                    if (item.girando && item.pausadoFijo) {
                        item.view.rotation = (item.view.rotation + 12f) % 360f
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
        // Crea automáticamente la bolita #1 al iniciar el servicio
        crearBolita(1)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "ADD_BUBBLE" -> {
                val nuevoId = intent.getIntExtra("BUBBLE_ID", bubbles.size + 1)
                if (bubbles.none { it.id == nuevoId }) {
                    crearBolita(nuevoId)
                }
            }
            "REMOVE_BUBBLE" -> {
                val idEliminar = intent.getIntExtra("BUBBLE_ID", -1)
                bubbles.find { it.id == idEliminar }?.let { eliminarBolita(it) }
            }
        }
        return START_STICKY
    }

    private fun crearBolita(id: Int) {
        val view = TextView(this).apply { gravity = Gravity.CENTER }
        val tamPx = (prefs.getInt("btn_tamano", 56) * resources.displayMetrics.density).toInt()
        val offset = (bubbles.size * 70)
        val params = WindowManager.LayoutParams(
            tamPx, tamPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 50 + offset; y = 300 + offset }

        val item = BubbleItem(id, view, params)
        mostrarPlay(item)

        var dx = 0; var dy = 0; var tx = 0f; var ty = 0f; var downAt = 0L
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dx = item.params.x; dy = item.params.y; tx = e.rawX; ty = e.rawY
                    downAt = System.currentTimeMillis()
                }
                MotionEvent.ACTION_MOVE -> if (!item.bloqueado) {
                    item.params.x = dx + (e.rawX - tx).toInt()
                    item.params.y = dy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(item.view, item.params)
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(e.rawX - tx) < 15 && abs(e.rawY - ty) < 15) {
                        if (System.currentTimeMillis() - downAt > 500) togglePanel(item)
                        else ejecutar(item)
                    }
                }
            }
            true
        }
        wm.addView(view, params)
        bubbles.add(item)
    }

    private fun eliminarBolita(item: BubbleItem) {
        item.countRunnable?.let { handler.removeCallbacks(it) }
        try { wm.removeView(item.view) } catch (e: Exception) {}
        bubbles.remove(item)
        if (bubbles.isEmpty()) stopSelf()
    }

    private fun enviarPausa(ms: Long) {
        startService(Intent(this, PingService::class.java)
            .setAction("PAUSE").putExtra("duration", ms))
    }

    private fun ejecutar(item: BubbleItem) {
        if (item.ejecutarHastaDetener) {
            item.pausadoFijo = !item.pausadoFijo
            enviarPausa(if (item.pausadoFijo) 86400000L else 0L)
            if (item.pausadoFijo) { sonido(); mostrarPausa(item) } else mostrarPlay(item)
            return
        }
        if (System.currentTimeMillis() < item.finConteo) {
            item.finConteo = 0L
            item.countRunnable?.let { handler.removeCallbacks(it) }
            enviarPausa(0L); mostrarPlay(item)
            return
        }
        sonido()
        enviarPausa(item.durationMs)
        item.finConteo = System.currentTimeMillis() + item.durationMs
        val fin = item.finConteo
        item.countRunnable?.let { handler.removeCallbacks(it) }

        val runnable = object : Runnable {
            override fun run() {
                val falta = fin - System.currentTimeMillis()
                if (falta > 0 && item.finConteo == fin) {
                    val progreso = if (item.durationMs > 0) falta.toFloat() / item.durationMs else 0f
                    aplicarEstilo(item, progreso)
                    if (prefs.getBoolean("digitos_on", true)) {
                        item.view.textSize = prefs.getInt("digitos_tam", 20).toFloat()
                        
