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
    fun tx(t: String, s: Float, c: Int = Color.WHITE) = TextView(this).apply { text = t; textSize = s; setTextColor(c) }
    fun tarjeta() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16))
        background = fondoDe("#141414", 18, resources.displayMetrics.density)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }
    }
    fun pantalla(titulo: String): Pair<LinearLayout, LinearLayout> {
        val raiz = LinearLayout(this); raiz.orientation = LinearLayout.VERTICAL
        raiz.setBackgroundColor(Color.parseColor("#0A0A0A")); raiz.setPadding(dp(18), dp(20), dp(18), dp(10))
        raiz.addView(tx(titulo, 26f))
        val scroll = ScrollView(this); scroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        scroll.addView(col); raiz.addView(scroll); return Pair(raiz, col)
    }
    override fun onCreate(b: Bundle?) { super.onCreate(b); inicio() }
    fun sel(): MutableSet<String> = HashSet(prefs.getStringSet("apps", emptySet()) ?: emptySet())
    fun nombreDe(p: String) = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(p, 0)).toString() } catch (e: Exception) { p }
    fun encendido() = prefs.getBoolean("vpn_activa", false)

    fun inicio() {
        val (raiz, col) = pantalla("Joannka Ping"); val card = tarjeta()
        card.addView(tx("⚡  Conexión básica", 17f, Color.GRAY))
        card.addView(tx("Apps seleccionadas", 19f).apply { setPadding(0, dp(10), 0, 0) })
        var sub = "Ninguna, toca para elegir"
        if (sel().isNotEmpty()) sub = sel().joinToString("\n") { "▦  " + nombreDe(it) }
        card.addView(tx(sub, 16f, Color.GRAY).apply { setPadding(0, dp(8), 0, dp(14)) })
        card.setOnClickListener { apps() }
        val btn = Button(this)
        btn.text = if (encendido()) "■  DETENER" else "🚀  INICIAR"
        btn.textSize = 18f; btn.setTextColor(Color.WHITE)
        btn.background = fondoDe(if (encendido()) "#D32F2F" else "#1E90FF", 14, resources.displayMetrics.density)
        btn.layoutParams = LinearLayout.LayoutParams(-1, dp(56))
        btn.setOnClickListener {
            if (encendido()) {
                stopService(Intent(this, PingService::class.java))
                stopService(Intent(this, BubbleService::class.java))
                prefs.edit().putBoolean("vpn_activa", false).apply()
                Toast.makeText(this, "VPN y burbuja apagados", Toast.LENGTH_SHORT).show()
                inicio()
            } else {
                iniciar()
                if (sel().isNotEmpty() && Settings.canDrawOverlays(this)) {
                    val cantidad = prefs.getInt("total_bolitas", 1)
                    for (i in 1..cantidad) {
                        startService(Intent(this, BubbleService::class.java).apply {
                            action = "ADD_BUBBLE"; putExtra("BUBBLE_ID", i)
                        })
                    }
                    prefs.edit().putBoolean("vpn_activa", true).apply()
                    inicio()
                }
            }
        }
        card.addView(btn); col.addView(card)

        col.addView(tx("Panel flotante", 17f).apply { setPadding(0, dp(18), 0, dp(8)) })
        val totalBolitas = prefs.getInt("total_bolitas", 1)
        val filaBolitas = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 1..totalBolitas) {
            val chip = tx("  Botón flotante $i  ", 15f).apply {
                background = fondoDe("#1E90FF", 20, resources.displayMetrics.density)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
                setOnClickListener {
                    if (encendido()) {
                        startService(Intent(this@MainActivity, BubbleService::class.java).apply {
                            action = "ADD_BUBBLE"; putExtra("BUBBLE_ID", i)
                        })
                    }
                    personalizar(0)
                }
            }
            filaBolitas.addView(chip)
        }
        filaBolitas.addView(tx("  +  ", 16f).apply {
            background = fondoDe("#2A2A2A", 20, resources.displayMetrics.density)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
            setOnClickListener {
                val nuevo = totalBolitas + 1
                prefs.edit().putInt("total_bolitas", nuevo).apply()
                if (encendido()) {
                    startService(Intent(this@MainActivity, BubbleService::class.java).apply {
                        action = "ADD_BUBBLE"; putExtra("BUBBLE_ID", nuevo)
                    })
                }
                Toast.makeText(this@MainActivity, "Botón flotante $nuevo agregado", Toast.LENGTH_SHORT).show()
                inicio()
            }
        })
        if (totalBolitas > 1) {
            filaBolitas.addView(tx("  −  ", 16f, Color.parseColor("#FF5252")).apply {
                background = fondoDe("#2A2A2A", 20, resources.displayMetrics.density)
                setPadding(dp(14), dp(6), dp(14), dp(6))
                setOnClickListener {
                    if (encendido()) {
                        startService(Intent(this@MainActivity, BubbleService::class.java).apply {
                            action = "REMOVE_BUBBLE"; putExtra("BUBBLE_ID", totalBolitas)
                        })
                    }
                    prefs.edit().putInt("total_bolitas", totalBolitas - 1).apply()
                    inicio()
                }
            })
        }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filaBolitas) })

        col.addView(tx("Utilidades", 22f).apply { setPadding(0, dp(22), 0, 0) })
        val util = tarjeta()
        util.addView(tx("Personalización avanzada", 17f))
        util.addView(tx("◎  Botón flotante", 16f, Color.GRAY).apply {
            setPadding(0, dp(16), 0, 0); setOnClickListener { personalizar(0) }
        })
        util.addView(tx("Activación rápida", 17f).apply { setPadding(0, dp(20), 0, 0) })
        util.addView(tx("📳 Agitar teléfono    🔊 Botón de volumen", 15f, Color.GRAY).apply { setPadding(0, dp(12), 0, 0) })
        util.addView(tx("Utilidades de pantalla", 17f).apply { setPadding(0, dp(20), 0, 0) })
        util.addView(tx("◎  Mira", 16f, Color.GRAY).apply { setPadding(0, dp(12), 0, 0) })
        col.addView(util)
        raiz.addView(barra(0)); setContentView(raiz)
    }

    
