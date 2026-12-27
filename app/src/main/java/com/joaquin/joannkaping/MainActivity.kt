package com.joaquin.joannkaping
import android.app.*
import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.concurrent.thread
class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val ip = EditText(this); ip.setText("8.8.8.8"); ip.hint="IP o dominio"
        val start = Button(this); start.text="▶ VENTANA FLOTANTE"
        val stop = Button(this); stop.text="⏹ DETENER"
        val info = TextView(this); info.text="Como Play Ping: flota encima de tus juegos"
        val l = LinearLayout(this); l.orientation=LinearLayout.VERTICAL; l.setPadding(40,40,40,40)
        l.addView(ip); l.addView(start); l.addView(stop); l.addView(info); setContentView(l)
        start.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+packageName)))
                info.text="Activa el permiso y vuelve a tocar el boton"
            } else {
                val i=Intent(this,PingService::class.java); i.putExtra("host",ip.text.toString().trim()); startService(i)
                info.text="Flotando! Puedes abrir tu juego"
            }
        }
        stop.setOnClickListener { stopService(Intent(this,PingService::class.java)) }
    }
}
class PingService : Service() {
    var run=true; var paused=false; var view:LinearLayout?=null
    override fun onBind(i:Intent?)=null
    override fun onStartCommand(intent:Intent?,f:Int,s:Int):Int{
        val host=intent?.getStringExtra("host")?:"8.8.8.8"
        if(view!=null) return START_STICKY
        val wm=getSystemService(WINDOW_SERVICE) as WindowManager
        val txt=TextView(this); txt.setTextColor(Color.WHITE); txt.textSize=16f; txt.text="Ping..."
        val pause=Button(this); pause.text="⏸ Pausar"
        val close=Button(this); close.text="✕"
        val row=LinearLayout(this); row.addView(pause); row.addView(close)
        val box=LinearLayout(this); box.orientation=LinearLayout.VERTICAL
        box.setBackgroundColor(Color.argb(180,0,0,0)); box.setPadding(20,10,20,10)
        box.addView(txt); box.addView(row); view=box
        val p=WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT)
        p.gravity=Gravity.TOP or Gravity.START; p.x=20; p.y=120
        var dx=0; var dy=0
        box.setOnTouchListener{v,e-> when(e.action){MotionEvent.ACTION_DOWN->{dx=e.rawX.toInt()-p.x;dy=e.rawY.toInt()-p.y;true} MotionEvent.ACTION_MOVE->{p.x=e.rawX.toInt()-dx;p.y=e.rawY.toInt()-dy;wm.updateViewLayout(box,p);true} else->false}}
        wm.addView(box,p)
        pause.setOnClickListener{paused=!paused;pause.text=if(paused)"▶ Seguir" else "⏸ Pausar"}
        close.setOnClickListener{stopSelf()}
        thread{
            var total=0; var ok=0; var sum=0.0; var min=9999.0; var max=0.0
            while(run){
                if(paused){Thread.sleep(500);continue}
                total++
                var ms=-1.0
                try{val pr=Runtime.getRuntime().exec("/system/bin/ping -c 1 -W 2 "+host)
                    val out=pr.inputStream.bufferedReader().readText(); pr.waitFor()
                    val m=Regex("time=([0-9.]+)").find(out); if(m!=null) ms=m.groupValues[1].toDouble()}catch(e:Exception){}
                if(ms>=0){ok++;sum+=ms;if(ms<min)min=ms;if(ms>max)max=ms}
                val loss=if(total>0)(total-ok)*100/total else 0
                val avg=if(ok>0)sum/ok else 0.0
                val t=if(ms>=0)ms.toInt().toString()+" ms" else "SIN RESPUESTA"
                Handler(Looper.getMainLooper()).post{txt.text=host+"\n"+t+"\nMin "+min.toInt()+"  Prom "+avg.toInt()+"  Max "+max.toInt()+"\nPerdida "+loss+"%"}
                Thread.sleep(1000)
            }
        }
        return START_STICKY
    }
    override fun onDestroy(){run=false;view?.let{(getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)};super.onDestroy()}
}
