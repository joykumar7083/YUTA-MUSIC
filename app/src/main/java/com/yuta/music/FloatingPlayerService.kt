package com.yuta.music

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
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
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs

class FloatingPlayerService : Service() {
    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var expanded = false
    private var youtubeMode = false
    private var youtubeView: WebView? = null
    private var titleView: TextView? = null
    private var artistView: TextView? = null
    private var playButton: TextView? = null
    private var seek: SeekBar? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var dragged = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { playButton?.text = if (isPlaying) "Ⅱ" else "▶" }
        override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
            titleView?.text = mediaMetadata.title ?: "YUTA MUSIC"
            artistView?.text = mediaMetadata.artist ?: "Ready to play"
        }
        override fun onPlaybackStateChanged(playbackState: Int) { refreshMetadata() }
    }

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val token = SessionToken(this, ComponentName(this, MusicPlaybackService::class.java))
        future = MediaController.Builder(this, token).buildAsync()
        future?.addListener({
            try {
                controller = future?.get()
                controller?.addListener(playerListener)
                refreshMetadata()
                playButton?.text = if (controller?.isPlaying == true) "Ⅱ" else "▶"
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        expanded = intent?.getBooleanExtra("compact", false) ?: false
        renderOverlay()
        return START_NOT_STICKY
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun renderOverlay() {
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        youtubeView?.destroy()
        youtubeView = null
        titleView = null
        artistView = null
        playButton = null

        if (!expanded) {
            val bubble = TextView(this).apply {
                text = "♫"
                textSize = 23f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = rounded(0xFF246BFD.toInt(), dp(28))
                elevation = dp(10).toFloat()
                setOnClickListener { expanded = true; renderOverlay() }
            }
            val p = overlayParams(dp(50), dp(50), false).apply {
                x = resources.displayMetrics.widthPixels - dp(64)
                y = dp(190)
            }
            val bubbleRoot = LinearLayout(this).apply { addView(bubble, LinearLayout.LayoutParams(dp(50), dp(50))) }
            root = bubbleRoot
            wm.addView(bubbleRoot, p)
            windowParams = p
            attachDrag(bubble, p)
            return
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(0xFF101B31.toInt(), dp(24))
            elevation = dp(16).toFloat()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val artwork = TextView(this).apply {
            text = "♫"; textSize = 22f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3478F6.toInt(), 0xFF714FE3.toInt())).apply { cornerRadius = dp(14).toFloat() }
        }
        header.addView(artwork, LinearLayout.LayoutParams(dp(48), dp(48)))
        val meta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(5), 0)
        }
        titleView = TextView(this).apply {
            text = "YUTA MUSIC"; textSize = 13f
            setTextColor(Color.WHITE); setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
        }
        artistView = TextView(this).apply {
            text = "Your sound, your world"; textSize = 10f
            setTextColor(0xFF9EB0CE.toInt()); setSingleLine(true)
        }
        meta.addView(titleView); meta.addView(artistView)
        header.addView(meta, LinearLayout.LayoutParams(0, -2, 1f))
        smallAction(header, "YT") { youtubeMode = !youtubeMode; renderOverlay() }
        smallAction(header, "⌄") { youtubeMode = false; expanded = false; renderOverlay() }
        smallAction(header, "×") { stopSelf() }
        panel.addView(header)

        if (youtubeMode) {
            val web = WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.cacheMode = WebSettings.LOAD_DEFAULT
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                setBackgroundColor(Color.WHITE)
                loadUrl("https://m.youtube.com/")
            }
            youtubeView = web
            panel.addView(web, LinearLayout.LayoutParams(-1, dp(370)).apply { topMargin = dp(10) })
        } else {
            val progressRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(4))
            }
            seek = SeekBar(this).apply {
                max = 1000
                progressTintList = android.content.res.ColorStateList.valueOf(0xFF73A5FF.toInt())
                thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, value: Int, fromUser: Boolean) {
                        val c = controller
                        if (fromUser && c != null && c.duration > 0) c.seekTo((c.duration * value / 1000f).toLong())
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            progressRow.addView(seek, LinearLayout.LayoutParams(0, dp(26), 1f))
            panel.addView(progressRow)
            val controls = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            }
            control(controls, "|◀", 42) { controller?.seekToPreviousMediaItem() }
            playButton = control(controls, if (controller?.isPlaying == true) "Ⅱ" else "▶", 48) {
                controller?.let { if (it.isPlaying) it.pause() else it.play() }
                playButton?.text = if (controller?.isPlaying == true) "Ⅱ" else "▶"
            }
            control(controls, "▶|", 42) { controller?.seekToNextMediaItem() }
            panel.addView(controls)
            refreshMetadata()
        }

        val p = overlayParams(dp(318), if (youtubeMode) dp(450) else dp(174), youtubeMode).apply {
            x = (resources.displayMetrics.widthPixels - dp(334)).coerceAtLeast(dp(4))
            y = dp(170)
        }
        root = panel
        windowParams = p
        wm.addView(panel, p)
        attachDrag(header, p)
    }

    private fun refreshMetadata() {
        val c = controller ?: return
        titleView?.text = c.mediaMetadata.title ?: c.currentMediaItem?.mediaMetadata?.title ?: "YUTA MUSIC"
        artistView?.text = c.mediaMetadata.artist ?: c.currentMediaItem?.mediaMetadata?.artist ?: "Local music player"
        val duration = c.duration
        if (duration > 0) seek?.progress = (c.currentPosition * 1000 / duration).toInt().coerceIn(0, 1000)
    }

    private fun overlayParams(width: Int, height: Int, focusable: Boolean) =
        WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }

    private fun attachDrag(target: View, p: WindowManager.LayoutParams) {
        target.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = p.x; startY = p.y; dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX; val dy = event.rawY - downY
                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) dragged = true
                    if (dragged) {
                        p.x = (startX + dx).toInt(); p.y = (startY + dy).toInt()
                        try { root?.let { wm.updateViewLayout(it, p) } } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) v.performClick()
                    true
                }
                else -> true
            }
        }
    }

    private fun smallAction(parent: LinearLayout, label: String, action: () -> Unit) {
        val v = TextView(this).apply {
            text = label; textSize = if (label == "×") 22f else 12f
            gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = rounded(0xFF263956.toInt(), dp(12))
        }
        parent.addView(v, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(5) })
        v.setOnClickListener { action() }
    }

    private fun control(parent: LinearLayout, label: String, size: Int, action: () -> Unit): TextView {
        val v = TextView(this).apply {
            text = label; textSize = if (size == 48) 19f else 14f
            gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = rounded(if (size == 48) 0xFF246BFD.toInt() else 0xFF263956.toInt(), dp(16))
        }
        parent.addView(v, LinearLayout.LayoutParams(dp(size), dp(38)).apply {
            marginStart = dp(9); marginEnd = dp(9)
        })
        v.setOnClickListener { action() }
        return v
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius.toFloat()
    }

    override fun onDestroy() {
        root?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        youtubeView?.destroy()
        youtubeView = null
        controller?.removeListener(playerListener)
        future?.let { MediaController.releaseFuture(it) }
        controller = null
        root = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
