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
        val header = tx(titulo, 26f).apply { setPadding(0, 0, 0, dp(10)) }
        raiz.addView(header)
        val scroll = ScrollView(this); scroll.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        scroll.addView(col); raiz.addView(scroll); return Pair(raiz, col)
    }

    override fun onCreate(b: Bundle?) { super.onCreate(b); inicio() }
    override fun onResume() { super.onResume(); inicio() }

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
                stopService(Intent(this, PingService::class.java).setAction("STOP"))
                stopService(Intent(this, BubbleService::class.java))
                prefs.edit().putBoolean("vpn_activa", false).apply()
                Toast.makeText(this, "VPN y burbuja apagados", Toast.LENGTH_SHORT).show()
                inicio()
            } else {
                iniciar()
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
        fun personalizar(tab: Int) {
        val (raiz, col) = pantalla("←  Botón flotante")
        raiz.getChildAt(0).setOnClickListener { inicio() }
        val preview = TextView(this).apply { gravity = Gravity.CENTER }
        fun conAlpha(hex: String, op: Int): Int {
            val c = Color.parseColor(hex)
            return Color.argb(op * 255 / 100, Color.red(c), Color.green(c), Color.blue(c))
        }
        fun refrescarPreview() {
            val forma = prefs.getString("btn_forma", "circulo")
            preview.text = prefs.getString("icono_play", "🚀")
            preview.textSize = prefs.getInt("icono_play_tam", 24).toFloat()
            preview.setTextColor(Color.parseColor(prefs.getString("icono_play_color", "#FFFFFF")))
            val tam = dp(prefs.getInt("btn_tamano", 56) + 30)
            preview.layoutParams = LinearLayout.LayoutParams(tam, tam).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(14); bottomMargin = dp(6)
            }
            preview.background = GradientDrawable().apply {
                shape = if (forma == "circulo" || forma == "estrella") GradientDrawable.OVAL else GradientDrawable.RECTANGLE
                cornerRadius = when (forma) { "redondeado" -> dp(18).toFloat(); "cuadrado" -> dp(4).toFloat(); else -> 0f }
                setColor(conAlpha(prefs.getString("fondo_color", "#111111")!!, prefs.getInt("fondo_opacidad", 100)))
                if (prefs.getBoolean("borde_on", true)) setStroke(
                    dp(prefs.getInt("borde_grosor", 3)),
                    conAlpha(prefs.getString("borde_color", "#2196F3")!!, prefs.getInt("borde_opacidad", 100)))
            }
        }
        refrescarPreview(); col.addView(preview)
        val filaTabs = LinearLayout(this)
        val nombres = listOf("Estilo", "Cara del botón", "Efectos", "Interacción")
        for (i in nombres.indices) {
            val t = tx(nombres[i], 16f, if (i == tab) Color.parseColor("#2196F3") else Color.WHITE)
            t.gravity = Gravity.CENTER; t.setPadding(dp(6), dp(14), dp(6), dp(14))
            t.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            t.setOnClickListener { personalizar(i) }; filaTabs.addView(t)
        }
        col.addView(filaTabs)

        fun titulo(t: String) = col.addView(tx(t, 19f).apply { setPadding(0, dp(20), 0, dp(8)) })
        fun deslizador(etiqueta: String, clave: String, min: Int, max: Int, def: Int, unidad: String) {
            val fila = LinearLayout(this); fila.setPadding(0, dp(12), 0, 0)
            val lbl = tx(etiqueta, 16f, Color.GRAY); lbl.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            val valor = tx("${prefs.getInt(clave, def)} $unidad", 16f)
            fila.addView(lbl); fila.addView(valor); col.addView(fila)
            val s = SeekBar(this); s.max = max - min; s.progress = prefs.getInt(clave, def) - min
            s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) {
                    val v = p + min; valor.text = "$v $unidad"
                    prefs.edit().putInt(clave, v).apply(); refrescarPreview()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            col.addView(s)
        }
        fun paleta(clave: String, def: String, colores: List<String>) {
            var fila = LinearLayout(this); fila.setPadding(0, dp(6), 0, 0); col.addView(fila)
            for ((idx, c) in colores.withIndex()) {
                if (idx > 0 && idx % 6 == 0) { fila = LinearLayout(this); fila.setPadding(0, dp(10), 0, 0); col.addView(fila) }
                val circulo = TextView(this)
                circulo.layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(10) }
                circulo.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.parseColor(c))
                    setStroke(dp(if ((prefs.getString(clave, def)) == c) 4 else 1),
                        if ((prefs.getString(clave, def)) == c) Color.parseColor("#2196F3") else Color.GRAY)
                }
                circulo.setOnClickListener { prefs.edit().putString(clave, c).apply(); personalizar(tab) }
                fila.addView(circulo)
            }
        }
        fun opciones(clave: String, def: String, lista: List<Pair<String, String>>, porFila: Int = 4) {
            var fila = LinearLayout(this); fila.setPadding(0, dp(6), 0, 0); col.addView(fila)
            for ((idx, par) in lista.withIndex()) {
                if (idx > 0 && idx % porFila == 0) { fila = LinearLayout(this); fila.setPadding(0, dp(10), 0, 0); col.addView(fila) }
                val selOp = prefs.getString(clave, def) == par.first
                val c = tx(par.second, 20f, if (selOp) Color.parseColor("#2196F3") else Color.WHITE)
                c.gravity = Gravity.CENTER
                c.layoutParams = LinearLayout.LayoutParams(0, dp(64), 1f).apply { rightMargin = dp(8) }
                c.background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#1A1A1A"))
                    setStroke(dp(if (selOp) 3 else 1), if (selOp) Color.parseColor("#2196F3") else Color.DKGRAY)
                }
                c.setOnClickListener { prefs.edit().putString(clave, par.first).apply(); personalizar(tab) }
                fila.addView(c)
            }
        }
        fun interruptor(etiqueta: String, clave: String, def: Boolean) {
            val chk = CheckBox(this); chk.text = etiqueta; chk.textSize = 18f; chk.setTextColor(Color.WHITE)
            chk.isChecked = prefs.getBoolean(clave, def); chk.setPadding(0, dp(16), 0, dp(4))
            chk.setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(clave, v).apply(); refrescarPreview() }
            col.addView(chk)
        }
        val colores = listOf("#FFFFFF", "#37474F", "#2196F3", "#00C853", "#F44336", "#FF9800",
            "#AB47BC", "#4FC3F7", "#9E9E9E", "#FF1744", "#000000", "#FFEB3B")
        when (tab) {
            0 -> {
                titulo("Forma")
                opciones("btn_forma", "circulo", listOf(
                    "cuadrado" to "■\nCuadrado", "redondeado" to "▢\nRedondeado",
                    "circulo" to "●\nCírculo", "estrella" to "★\nEstrella"))
                deslizador("Tamaño del botón", "btn_tamano", 36, 90, 56, "dp")
                interruptor("Borde", "borde_on", true)
                deslizador("Grosor de borde", "borde_grosor", 0, 10, 3, "dp")
                titulo("Paleta de colores del borde"); paleta("borde_color", "#2196F3", colores)
                deslizador("Opacidad del borde", "borde_opacidad", 10, 100, 100, "%")
                titulo("Fondo")
                paleta("fondo_color", "#111111", listOf("#111111", "#000000", "#4FC3F7", "#5E35B1",
                    "#4DB6AC", "#FFEB3B", "#BCAAA4", "#424242", "#FFFFFF", "#F44336"))
                deslizador("Opacidad del fondo", "fondo_opacidad", 10, 100, 100, "%")
                deslizador("Transparencia del icono", "bubble_alpha", 10, 100, 100, "%")
            }
            1 -> {
                titulo("▶ Ícono de reproducción")
                val iconos = listOf("▶", "Aa", "★", "☆", "♥", "🚀", "🎮", "👻", "💀", "🎭", "😾", "🤖", "⚔", "👑")
                opciones("icono_play", "🚀", iconos.map { it to it })
                deslizador("Tamaño de ícono", "icono_play_tam", 12, 44, 24, "sp")
                titulo("Color de ícono"); paleta("icono_play_color", "#FFFFFF", colores)
                titulo("❚❚ Ícono de pausa")
                opciones("icono_pausa", "❚❚", listOf("❚❚" to "❚❚", "Aa" to "Aa", "■" to "■", "⊘" to "⊘"))
                deslizador("Tamaño de ícono", "icono_pausa_tam", 12, 44, 24, "sp")
                titulo("Color de ícono"); paleta("icono_pausa_color", "#FFFFFF", colores)
            }
            2 -> {
                titulo("★ Color de acento"); paleta("acento_color", "#2196F3", colores)
                titulo("⌛ Efecto de cuenta atrás")
                opciones("cuenta_efecto", "relleno", listOf("ninguno" to "⊘", "relleno" to "▭", "anillo" to "◌", "pastel" to "◐"))
                interruptor("Dígitos del contador", "digitos_on", true)
                deslizador("Tamaño de dígitos", "digitos_tam", 12, 40, 20, "sp")
                titulo("Grosor")
                opciones("digitos_grosor", "normal", listOf("fina" to "Fina", "normal" to "Normal", "negrita" to "Negrita", "extra" to "Extra"), 2)
                titulo("Formato de visualización")
                opciones("digitos_formato", "1", listOf("0" to "3", "1" to "3,4", "2" to "3,44"), 3)
                titulo("∞ Efecto en marcha continua")
                opciones("continuo_efecto", "giro", listOf("ninguno" to "⊘", "punto" to "◎", "giro" to "◠", "anillo" to "◉"))
            }
            else -> {
                titulo("🔊 Sonidos"); titulo("Sonido de inicio")
                val sonidos = listOf("Ninguno", "Confirm 1", "Confirm 2", "Confirm 3", "Confirm 4",
                    "Drop 1", "Drop 2", "Drop 3", "Drop 4", "Glass 1", "Glass 2", "Glass 3",
                    "Glass 4", "Glass 5", "Glass 6")
                opciones("sonido_inicio", "Ninguno", sonidos.map { it to it }, 2)
            }
        }
        col.addView(tx("Los cambios se aplican al volver a iniciar la burbuja.", 14f, Color.GRAY)
            .apply { setPadding(0, dp(24), 0, dp(24)) })
        setContentView(raiz)
    }
        fun apps() {
        val (raiz, col) = pantalla("←  Apps de destino")
        raiz.getChildAt(0).setOnClickListener { inicio() }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val lista = packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }.filter { it.first != packageName }.sortedBy { it.second.lowercase() }
        for ((pkg, nombre) in lista) {
            val chk = CheckBox(this); chk.text = "$nombre\n$pkg"; chk.textSize = 16f; chk.setTextColor(Color.WHITE)
            chk.isChecked = sel().contains(pkg); chk.setPadding(dp(8), dp(12), dp(8), dp(12))
            chk.setOnCheckedChangeListener { _, v ->
                val s = sel(); if (v) s.add(pkg) else s.remove(pkg); prefs.edit().putStringSet("apps", s).apply()
            }
            col.addView(chk)
        }
        setContentView(raiz)
    }

    fun impairs() {
        val (raiz, col) = pantalla("Lista de Impair")
        col.addView(tx("Todo     Creados por ti", 17f, Color.parseColor("#1E90FF")).apply { setPadding(0, dp(16), 0, dp(6)) })
        var activa = prefs.getString("escena_activa", "") ?: ""
        if (activa.isEmpty()) activa = "__bajada"
        fun opcion(clave: String, titulo: String, desc: String, fuente: String) {
            val card = tarjeta()
            card.addView(tx(titulo + if (activa == clave) "  ✓" else "", 19f,
                if (activa == clave) Color.parseColor("#1E90FF") else Color.WHITE))
            card.addView(tx(desc, 15f, Color.GRAY))
            card.addView(tx("☁ $fuente", 14f, Color.GRAY).apply { setPadding(0, dp(6), 0, 0) })
            card.setOnClickListener {
                prefs.edit().putString("escena_activa", clave).putString("escena_bolita_1", clave).apply()
                impairs()
            }
            col.addView(card)
        }
        opcion("__subida", "Bloqueo subida", "Congela solo tu subida...", "Joannka Ping")
        opcion("__bajada", "Bloqueo bajada", "Congela solo tu bajada...", "Joannka Ping")
        opcion("__ambos", "Bloqueo ambos", "Congela subida y bajada...", "Joannka Ping")
        opcion("__ghost", "Ghost Mode", "Desincroniza posición por pulsos...", "Joannka Ping")
        val nombreEsc = prefs.getString("escena_nombre", "") ?: ""
        if (nombreEsc.isNotEmpty()) opcion(nombreEsc, nombreEsc, prefs.getString("escena_desc", "") ?: "", "Creados por ti")
        val crear = Button(this); crear.text = "+  Crear Impair"; crear.textSize = 17f
        crear.setOnClickListener { crear() }; col.addView(crear)
        raiz.addView(barra(1)); setContentView(raiz)
    }

    fun seccion(col: LinearLayout, titulo: String): LinearLayout {
        val card = tarjeta(); val cab = tx("$titulo   ⌄", 19f)
        val cuerpo = LinearLayout(this); cuerpo.orientation = LinearLayout.VERTICAL; cuerpo.visibility = View.GONE
        cab.setOnClickListener { cuerpo.visibility = if (cuerpo.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        card.addView(cab); card.addView(cuerpo); col.addView(card); return cuerpo
    }
    fun deslizador(cuerpo: LinearLayout, dir: String, clave: String, etiqueta: String, max: Int, unidad: String) {
        val fila = LinearLayout(this); val lbl = tx(etiqueta, 16f, Color.GRAY)
        lbl.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        val k = "esc_${dir}_$clave"; val valor = tx("${prefs.getInt(k, 0)} $unidad", 16f)
        fila.addView(lbl); fila.addView(valor); fila.setPadding(0, dp(14), 0, 0); cuerpo.addView(fila)
        val barra = SeekBar(this); barra.max = max; barra.progress = prefs.getInt(k, 0)
        barra.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, prog: Int, user: Boolean) { valor.text = "$prog $unidad"; prefs.edit().putInt(k, prog).apply() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        cuerpo.addView(barra)
    }
    fun interruptor(cuerpo: LinearLayout, dir: String, clave: String, etiqueta: String) {
        val k = "esc_${dir}_$clave"; val chk = CheckBox(this)
        chk.text = etiqueta; chk.textSize = 16f; chk.setTextColor(Color.WHITE)
        chk.isChecked = prefs.getBoolean(k, false); chk.setPadding(0, dp(12), 0, dp(4))
        chk.setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(k, v).apply() }; cuerpo.addView(chk)
    }
    fun chips(cuerpo: LinearLayout, dir: String, clave: String, opciones: List<String>) {
        val fila = LinearLayout(this); fila.setPadding(0, dp(12), 0, dp(4)); val k = "esc_${dir}_$clave"
        for (op in opciones) {
            val c = tx(op, 14f)
            c.gravity = Gravity.CENTER
            c.layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) }
            fun pintar() {
                val selOp = (prefs.getString(k, "") ?: "").split(",").contains(op)
                c.background = fondoDe(if (selOp) "#00C853" else "#2A2A2A", 12, resources.displayMetrics.density)
            }
            pintar(); c.setPadding(dp(6), dp(9), dp(6), dp(9))
            c.setOnClickListener {
                val s = (prefs.getString(k, "") ?: "").split(",").filter { it.isNotEmpty() }.toMutableSet()
                if (s.contains(op)) s.remove(op) else s.add(op)
                prefs.edit().putString(k, s.joinToString(",")).apply(); pintar()
            }
            fila.addView(c)
        }
        cuerpo.addView(fila)
    }
    fun campo(cuerpo: LinearLayout, dir: String, clave: String, pista: String): EditText {
        val et = EditText(this); et.hint = pista; et.setTextColor(Color.WHITE); et.setHintTextColor(Color.GRAY)
        et.setText(prefs.getString("esc_${dir}_$clave", "") ?: ""); cuerpo.addView(et); return et
    }
        fun crear(dir: String = "subida") {
        val (raiz, col) = pantalla("←  Añadir Escena")
        raiz.getChildAt(0).setOnClickListener { impairs() }
        col.addView(tx("Nombre *", 16f).apply { setPadding(0, dp(16), 0, dp(6)) })
        val etNombre = EditText(this); etNombre.hint = "Red 3G, red muy mala..."
        etNombre.setTextColor(Color.WHITE); etNombre.setHintTextColor(Color.GRAY)
        etNombre.setText(prefs.getString("escena_nombre", "") ?: ""); col.addView(etNombre)
        col.addView(tx("Descripción", 16f).apply { setPadding(0, dp(14), 0, dp(6)) })
        val etDesc = EditText(this); etDesc.setTextColor(Color.WHITE)
        etDesc.setText(prefs.getString("escena_desc", "") ?: ""); col.addView(etDesc)
        val filaDir = LinearLayout(this); filaDir.setPadding(0, dp(18), 0, dp(4))
        for ((d, t) in listOf("subida" to "Subida", "bajada" to "Bajada")) {
            val b = tx("  $t  ", 17f)
            b.background = fondoDe(if (d == dir) "#00C853" else "#2A2A2A", 12, resources.displayMetrics.density)
            b.setPadding(dp(16), dp(9), dp(16), dp(9)); b.setOnClickListener { crear(d) }; filaDir.addView(b)
        }
        col.addView(filaDir)
        col.addView(tx("Parámetros", 20f).apply { setPadding(0, dp(16), 0, 0) })
        val secciones = listOf(
            "🕐  Retardo de red" to listOf(
                arrayOf("ret_base", "Retardo base", "2000", "ms"), arrayOf("ret_var", "Variación", "1000", "ms"),
                arrayOf("ret_pico_prob", "Probabilidad de pico", "100", "%"), arrayOf("ret_pico_dur", "Duración del pico", "5000", "ms")),
            "✕  Pérdida de paquetes" to listOf(
                arrayOf("per_aleatoria", "Pérdida aleatoria", "100", "%"), arrayOf("per_consecutiva", "Pérdida consecutiva", "100", "%"),
                arrayOf("per_duracion", "Duración", "5000", "ms"), arrayOf("per_paso", "Paso de paquetes", "100", "")),
            "⏸  Pausas de conexión" to listOf(
                arrayOf("pau_prob", "Probabilidad de pausa", "100", "%"), arrayOf("pau_duracion", "Duración de la pausa", "5000", "ms")),
            "◐  Velocidad y cola" to listOf(
                arrayOf("vel_limite", "Límite de velocidad", "10000", "kbps"), arrayOf("vel_cola", "Retardo en cola", "2000", "ms"),
                arrayOf("vel_congestion", "Pérdida por congestión", "100", "%")),
            "⇅  Reordenación y duplicación" to listOf(
                arrayOf("reo_prob", "Probabilidad de reordenación", "100", "%"), arrayOf("reo_ventana", "Ventana", "50", ""),
                arrayOf("reo_duplicacion", "Duplicación", "100", "%")),
            "◷  Ciclo actividad / descanso" to listOf(
                arrayOf("ciclo_activo", "Actividad", "60", "s"), arrayOf("ciclo_descanso", "Descanso", "60", "s"))
        )
        for ((titulo, campos) in secciones) {
            val s = seccion(col, titulo)
            for (c in campos) deslizador(s, dir, c[0], c[1], c[2].toInt(), c[3])
        }
        var s = seccion(col, "▦  Retención"); interruptor(s, dir, "retener_udp", "Retener paquetes UDP")
        s = seccion(col, "▤  Búfer"); chips(s, dir, "bufer", listOf("Pequeña", "Estándar", "Grande"))
        col.addView(tx("Aplicar a", 20f).apply { setPadding(0, dp(20), 0, 0) })
        s = seccion(col, "🛡  Protocolo")
        s.addView(tx("Si no seleccionas ninguno, se aplica a todos.", 15f, Color.GRAY).apply { setPadding(0, dp(10), 0, 0) })
        chips(s, dir, "protocolo", listOf("TCP", "UDP", "ICMP"))
        s = seccion(col, "▦  Dirección del servidor")
        val etIp = campo(s, dir, "ip", "Dirección IP o rango, ej. 198.51.100.0/24")
        s = seccion(col, "⚙  Puerto")
        val etPuerto = campo(s, dir, "puerto", "Puerto o rango, ej. 7000-8000")
        s = seccion(col, "▣  Tamaño (bytes)")
        deslizador(s, dir, "tam_min", "Mín.", 1500, "B"); deslizador(s, dir, "tam_max", "Máx.", 1500, "B")
        s = seccion(col, "⧉  Modo de coincidencia")
        interruptor(s, dir, "modo_excepto", "Aplicar a todo excepto lo que coincida")
        val btn = Button(this); btn.text = "Guardar"; btn.textSize = 18f; btn.setTextColor(Color.WHITE)
        btn.background = fondoDe("#00C853", 14, resources.displayMetrics.density)
        btn.layoutParams = LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(10) }
        btn.setOnClickListener {
            val nombre = etNombre.text.toString().trim()
            if (nombre.isEmpty()) { Toast.makeText(this, "Ponle un nombre", Toast.LENGTH_LONG).show(); return@setOnClickListener }
            prefs.edit().putString("escena_nombre", nombre).putString("escena_desc", etDesc.text.toString())
                .putString("escena_activa", nombre).putString("esc_${dir}_ip", etIp.text.toString())
                .putString("esc_${dir}_puerto", etPuerto.text.toString()).apply()
            Toast.makeText(this, "Escena guardada: $nombre", Toast.LENGTH_SHORT).show(); impairs()
        }
        raiz.addView(btn); setContentView(raiz)
    }

    fun ajustes() {
        val (raiz, col) = pantalla("Ajustes"); val card = tarjeta()
        card.addView(tx("Botón flotante", 17f))
        card.addView(tx("Tamaño y posición se ajustan dejando presionada la burbuja.", 15f, Color.GRAY).apply { setPadding(0, dp(8), 0, 0) })
        col.addView(card); raiz.addView(barra(2)); setContentView(raiz)
    }

    fun barra(activa: Int): LinearLayout {
        val fila = LinearLayout(this); fila.setPadding(0, dp(10), 0, dp(6))
        val nombres = listOf("⌂\nInicio", "▦\nImpairs", "⚙\nAjustes")
        for (i in 0..2) {
            var color = Color.GRAY; if (i == activa) color = Color.WHITE
            val t = tx(nombres[i], 15f, color); t.gravity = Gravity.CENTER
            t.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            t.setOnClickListener { when (i) { 0 -> inicio(); 1 -> impairs(); else -> ajustes() } }
            fila.addView(t)
        }
        return fila
    }

    fun iniciar() {
        if (sel().isEmpty()) {
            Toast.makeText(this, "Elige al menos una app primero", Toast.LENGTH_SHORT).show()
            apps()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Activa el permiso para mostrar encima de otras apps", Toast.LENGTH_LONG).show()
            startActivityForResult(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")), 101)
            return
        }
        val vpnIntent = VpnService.prepare(this)
        if (vpnIntent != null) {
            startActivityForResult(vpnIntent, 102)
            return
        }
        arrancarServicios()
    }

    private fun arrancarServicios() {
        startService(Intent(this, PingService::class.java))
        val cantidad = prefs.getInt("total_bolitas", 1)
        for (i in 1..cantidad) {
            startService(Intent(this, BubbleService::class.java).apply {
                action = "ADD_BUBBLE"; putExtra("BUBBLE_ID", i)
            })
        }
        prefs.edit().putBoolean("vpn_activa", true).apply()
        inicio()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 101 && Settings.canDrawOverlays(this)) {
            iniciar()
        } else if (requestCode == 102 && resultCode == RESULT_OK) {
            arrancarServicios()
        }
    }
}
