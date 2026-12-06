package com.yuta.music

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs

class FloatingPlayerService : Service() {
    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var expanded = false
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragged = false
    private var youtubeMode = false
    private var youtubeView: WebView? = null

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
        expanded = intent?.getBooleanExtra("compact", false) ?: false
        renderOverlay()
        return START_NOT_STICKY
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun renderOverlay() {
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        val container = LinearLayout(this).apply {
            orientation = if (expanded) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(if (expanded) 12 else 0), dp(if (expanded) 7 else 0),
                dp(if (expanded) 12 else 0), dp(if (expanded) 7 else 0))
            background = if (expanded) rounded(0xF5111D32.toInt(), dp(28))
                else rounded(0xFF246BFD.toInt(), dp(40))
            elevation = dp(12).toFloat()
        }

        if (!expanded) {
            val bubble = TextView(this).apply {
                text = "♫"
                textSize = 27f
                gravity = Gravity.CENTER
                setTextColor(0xFFFFFFFF.toInt())
                background = rounded(0xFF246BFD.toInt(), dp(40))
                elevation = dp(12).toFloat()
            }
            container.addView(bubble, LinearLayout.LayoutParams(dp(60), dp(60)))
            bubble.setOnClickListener { expanded = true; renderOverlay() }
        } else {
            val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val art = TextView(this).apply {
                text = "♫"; textSize = 20f; gravity = Gravity.CENTER
                setTextColor(0xFFFFFFFF.toInt())
                background = rounded(0xFF3979F6.toInt(), dp(14))
            }
            header.addView(art, LinearLayout.LayoutParams(dp(42), dp(42)))
            val name = TextView(this).apply {
                text = "YUTA"; textSize = 10f; setTextColor(0xFF9CB9EE.toInt())
                setPadding(dp(9), 0, dp(5), 0)
            }
            header.addView(name)
            control(header, "YT") { youtubeMode = !youtubeMode; renderOverlay() }
            control(header, "⌄") { expanded = false; youtubeMode = false; renderOverlay() }
            control(header, "×") { stopSelf() }
            container.addView(header)
            if (youtubeMode) {
                val web = WebView(this).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    setBackgroundColor(0xFF101828.toInt())
                    loadUrl("https://m.youtube.com/")
                }
                youtubeView?.destroy()
                youtubeView = web
                container.addView(web, LinearLayout.LayoutParams(dp(320), dp(390)).apply { topMargin = dp(8) })
            } else {
                control(container, "‹") { controller?.seekToPreviousMediaItem() }
            control(container, if (controller?.isPlaying == true) "Ⅱ" else "▶") {
                controller?.let { if (it.isPlaying) it.pause() else it.play() }
                renderOverlay()
            }
            control(container, "›") { controller?.seekToNextMediaItem() }
            }
        }

        val windowParams = WindowManager.LayoutParams(
            if (expanded) dp(344) else dp(64),
            if (expanded) dp(if (youtubeMode) 470 else 90) else dp(64),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            (if (youtubeMode) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - dp(if (youtubeMode) 356 else if (expanded) 270 else 76)
            y = dp(180)
        }
        if (!youtubeMode) container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = windowParams.x; startY = windowParams.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) dragged = true
                    if (dragged) {
                        windowParams.x = (startX + dx).toInt()
                        windowParams.y = (startY + dy).toInt()
                        try { wm.updateViewLayout(container, windowParams) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged && !expanded) { expanded = true; renderOverlay() }
                    true
                }
                else -> true
            }
        }
        root = container
        params = windowParams
        wm.addView(container, windowParams)
    }

    private fun control(parent: LinearLayout, label: String, action: () -> Unit) {
        val button = TextView(this).apply {
            text = label; textSize = 20f; gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            background = rounded(0xFF293B5C.toInt(), dp(18))
        }
        parent.addView(button, LinearLayout.LayoutParams(dp(38), dp(38)).apply {
            marginStart = dp(4); marginEnd = dp(2)
        })
        button.setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    override fun onDestroy() {
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        youtubeView?.destroy()
        youtubeView = null
        future?.let { MediaController.releaseFuture(it) }
        controller = null
        root = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
