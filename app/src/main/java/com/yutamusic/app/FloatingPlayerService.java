package com.yutamusic.app;
import android.app.Service; import android.content.Intent; import android.os.IBinder; import android.provider.Settings; import android.graphics.PixelFormat; import android.view.Gravity; import android.view.WindowManager; import android.widget.TextView;
public class FloatingPlayerService extends Service {
 private WindowManager manager; private TextView bubble;
 @Override public int onStartCommand(Intent intent,int flags,int startId){if(!Settings.canDrawOverlays(this)){stopSelf();return START_NOT_STICKY;}if(bubble==null){manager=(WindowManager)getSystemService(WINDOW_SERVICE);bubble=new TextView(this);bubble.setText("▶  YUTA");bubble.setTextColor(0xffffffff);bubble.setTextSize(13);bubble.setPadding(24,16,24,16);bubble.setBackgroundColor(0xff202b45);WindowManager.LayoutParams p=new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,android.os.Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);p.gravity=Gravity.TOP|Gravity.END;p.x=16;p.y=180;manager.addView(bubble,p);bubble.setOnClickListener(v->bubble.setText(bubble.getText().toString().startsWith("▶")?"Ⅱ  YUTA":"▶  YUTA"));}return START_STICKY;}
 @Override public void onDestroy(){if(manager!=null&&bubble!=null){try{manager.removeView(bubble);}catch(Exception ignored){}bubble=null;}super.onDestroy();}
 @Override public IBinder onBind(Intent i){return null;}
}
