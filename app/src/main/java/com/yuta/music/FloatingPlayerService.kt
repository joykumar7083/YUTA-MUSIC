package com.yuta.music
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

class FloatingPlayerService : Service() {
    private lateinit var wm: WindowManager
    private var view: LinearLayout? = null
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val token = SessionToken(this, ComponentName(this, MusicPlaybackService::class.java))
        future = MediaController.Builder(this, token).buildAsync()
        future?.addListener({ try { controller = future?.get() } catch (_: Exception) {} },
            ContextCompat.getMainExecutor(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        val compact = intent?.getBooleanExtra("compact", false) ?: false
        showOverlay(compact)
        return START_NOT_STICKY
    }

    private fun showOverlay(compact: Boolean) {
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 5, 8, 5)
            setBackgroundColor(0xF0182E55.toInt())
        }
        val title = TextView(this).apply {
            text = if (compact) "YUTA MUSIC" else "YUTA ♪"
            textSize = 12f; setTextColor(-1)
        }
        root.addView(title)
        fun addControl(label: String, action: () -> Unit) {
            root.addView(Button(this).apply {
                text = label; textSize = 12f; isAllCaps = false
                setOnClickListener { action() }
            })
        }
        addControl("▶") { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
        if (compact) {
            addControl("◀") { controller?.seekToPreviousMediaItem() }
            addControl("▶|") { controller?.seekToNextMediaItem() }
        }
        addControl("×") { stopSelf() }
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = 12; y = 170 }
        view = root
        wm.addView(root, params)
    }

    override fun onDestroy() {
        view?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        future?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
