package com.joaquin.joannkaping

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class BubbleService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var bubble: TextView
    private lateinit var params: WindowManager.LayoutParams
    private var panel: LinearLayout? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        bubble = TextView(this).apply {
            text = "●"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#7C3AED"))
            }
        }
        params = WindowManager.LayoutParams(
            140, 140,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 50; y = 300
        }
        var dx = 0; var dy = 0; var tx = 0f; var ty = 0f
        bubble.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dx = params.x; dy = params.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    params.x = dx + (e.rawX - tx).toInt()
                    params.y = dy + (e.rawY - ty).toInt()
                    wm.updateViewLayout(bubble, params)
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(e.rawX - tx) < 15 && abs(e.rawY - ty) < 15) togglePanel()
                }
            }
            true
        }
        wm.addView(bubble, params)
    }

    private fun togglePanel() {
        if (panel != null) { closePanel(); return }
        val sec = EditText(this).apply {
            hint = "Segundos"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        val ms = EditText(this).apply {
            hint = "Milisegundos"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
        }
        val btnPause = Button(this).apply { text = "Pausar" }
        val btnClose = Button(this).apply { text = "Cerrar" }
        btnPause.setOnClickListener {
            val total = (sec.text.toString().toLongOrNull() ?: 0L) * 1000L +
                (ms.text.toString().toLongOrNull() ?: 0L)
            if (total > 0) {
                startService(Intent(this, PingService::class.java).setAction("STOP"))
                handler.postDelayed({
                    startService(Intent(this, PingService::class.java))
                }, total)
            }
            closePanel()
        }
        btnClose.setOnClickListener { closePanel() }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1F1F1F"))
            setPadding(40, 40, 40, 40)
            addView(TextView(this@BubbleService).apply {
                text = "Pausa"; setTextColor(Color.WHITE); textSize = 18f
            })
            addView(sec); addView(ms); addView(btnPause); addView(btnClose)
        }
        val p = WindowManager.LayoutParams(
            700, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            0,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = params.x + 150; y = params.y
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
