package com.joaquin.joannkaping
import android.app.Activity
import android.os.Bundle
import android.widget.*
import kotlin.concurrent.thread
class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val ip = EditText(this); ip.setText("8.8.8.8"); ip.hint = "IP o dominio"
        val btn = Button(this); btn.text = "HACER PING"
        val out = TextView(this); out.text = "Listo"
        val layout = LinearLayout(this); layout.orientation = LinearLayout.VERTICAL
        layout.setPadding(40,40,40,40); layout.addView(ip); layout.addView(btn); layout.addView(out)
        setContentView(layout)
        btn.setOnClickListener {
            out.text = "Haciendo ping..."
            thread {
                val r = try {
                    val p = Runtime.getRuntime().exec("/system/bin/ping -c 4 " + ip.text.toString().trim())
                    p.inputStream.bufferedReader().readText() + p.errorStream.bufferedReader().readText()
                } catch (e: Exception) { "Error: " + e.message }
                runOnUiThread { out.text = r }
            }
        }
    }
}
