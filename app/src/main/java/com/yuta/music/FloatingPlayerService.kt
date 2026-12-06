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
    private var panel: LinearLayout? = null
    private var bubble: TextView? = null
    private var web: WebView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var youtubeMode = false
    private var trackSection: LinearLayout? = null
    private var titleView: TextView? = null
    private var artistView: TextView? = null
    private var playButton: TextView? = null
    private var seek: SeekBar? = null
    private var dragX = 0f
    private var dragY = 0f
    private var originX = 0
    private var originY = 0
    private var moved = false

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) { playButton?.text = if (isPlaying) "Ⅱ" else "▶" }
        override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) { updateMeta() }
        override fun onPlaybackStateChanged(playbackState: Int) { updateMeta() }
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
                controller?.addListener(listener)
                updateMeta()
                playButton?.text = if (controller?.isPlaying == true) "Ⅱ" else "▶"
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(this))
        buildPanel()
        buildBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (intent?.getBooleanExtra("compact", false) == true) showPanel() else showBubble()
        return START_NOT_STICKY
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
            if (bold) typeface = android.graphics.Typeface.create("sans-serif-medium", 0)
        }
    private fun overlayParams(width: Int, height: Int, focusable: Boolean) =
        WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                (if (focusable) 0 else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE),
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }

    private fun buildBubble() {
        if (bubble != null) return
        val b = label("Y", 19f, Color.WHITE, true).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3478F6.toInt(), 0xFF704CE5.toInt())).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), 0xFFB7D5FF.toInt())
            }
            elevation = dp(10).toFloat()
            contentDescription = "Open YUTA MUSIC"
        }
        bubble = b
        val p = overlayParams(dp(48), dp(48), false).apply {
            x = resources.displayMetrics.widthPixels - dp(62)
            y = dp(210)
        }
        wm.addView(b, p)
        dragBubble(b, p)
    }

    private fun buildPanel() {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF17243D.toInt(), 0xFF0B1325.toInt())).apply {
                cornerRadius = dp(25).toFloat()
                setStroke(dp(1), 0xFF344968.toInt())
            }
            elevation = dp(18).toFloat()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = label("Y", 19f, Color.WHITE, true).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3478F6.toInt(), 0xFF704CE5.toInt())).apply { cornerRadius = dp(13).toFloat() }
            contentDescription = "Drag player"
        }
        header.addView(brand, LinearLayout.LayoutParams(dp(42), dp(42)))
        val meta = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, dp(4), 0) }
        titleView = label("YUTA MUSIC", 13f, Color.WHITE, true).apply {
            gravity = Gravity.START; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        artistView = label("Your sound, your world", 10f, 0xFFA8B8D1.toInt()).apply { gravity = Gravity.START; maxLines = 1 }
        meta.addView(titleView); meta.addView(artistView)
        header.addView(meta, LinearLayout.LayoutParams(0, -2, 1f))
        addAction(header, "YT", 11f) { toggleYoutube() }
        addAction(header, "⌄", 18f) { showBubble() }
        addAction(header, "×", 22f) { stopSelf() }
        card.addView(header)

        trackSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        val cover = label("Y", 30f, Color.WHITE, true).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3478F6.toInt(), 0xFF8057E8.toInt())).apply { cornerRadius = dp(17).toFloat() }
        }
        trackSection?.addView(cover, LinearLayout.LayoutParams(dp(62), dp(62)))
        seek = SeekBar(this).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(0xFF79A9FF.toInt())
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    val c = controller
                    if (fromUser && c != null && c.duration > 0) c.seekTo(c.duration * p / 1000L)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        trackSection?.addView(seek, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(6) })
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        addControl(controls, "PREV", 42) { controller?.seekToPreviousMediaItem() }
        playButton = addControl(controls, "▶", 48) {
            controller?.let { if (it.isPlaying) it.pause() else it.play() }
            playButton?.text = if (controller?.isPlaying == true) "Ⅱ" else "▶"
        }
        addControl(controls, "NEXT", 42) { controller?.seekToNextMediaItem() }
        trackSection?.addView(controls)
        card.addView(trackSection)

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            setBackgroundColor(Color.WHITE)
            loadUrl("https://m.youtube.com/")
            visibility = View.GONE
        }
        card.addView(web, LinearLayout.LayoutParams(-1, dp(310)).apply { topMargin = dp(10) })
        panel = card
        val p = overlayParams(dp(326), dp(225), false).apply {
            x = (resources.displayMetrics.widthPixels - dp(342)).coerceAtLeast(dp(3))
            y = dp(130)
            alpha = 0f
            flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        panelParams = p
        wm.addView(card, p)
        dragHeader(brand, p)
    }

    private fun addAction(parent: LinearLayout, value: String, size: Float, click: () -> Unit) {
        val b = label(value, size, Color.WHITE, true).apply {
            background = rounded(0xFF2A3B59.toInt(), 11)
            setOnClickListener { click() }
        }
        parent.addView(b, LinearLayout.LayoutParams(dp(32), dp(34)).apply { marginStart = dp(5) })
    }
    private fun addControl(parent: LinearLayout, value: String, size: Int, click: () -> Unit): TextView {
        val b = label(value, if (size == 48) 18f else 10f, Color.WHITE, true).apply {
            background = rounded(if (size == 48) 0xFF3478F6.toInt() else 0xFF2A3B59.toInt(), 14)
            setOnClickListener { click() }
        }
        parent.addView(b, LinearLayout.LayoutParams(dp(size), dp(39)).apply { marginStart = dp(8); marginEnd = dp(8) })
        return b
    }

    private fun toggleYoutube() {
        youtubeMode = !youtubeMode
        trackSection?.visibility = if (youtubeMode) View.GONE else View.VISIBLE
        web?.visibility = if (youtubeMode) View.VISIBLE else View.GONE
        panelParams?.let {
            it.height = dp(if (youtubeMode) 440 else 225)
            try { panel?.let { view -> wm.updateViewLayout(view, it) } } catch (_: Exception) {}
        }
    }

    private fun showPanel() {
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble = null
        panelParams?.let {
            it.alpha = 1f
            it.flags = it.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            it.flags = it.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            try { panel?.let { view -> wm.updateViewLayout(view, it) } } catch (_: Exception) {}
        }
    }

    private fun showBubble() {
        panelParams?.let {
            // Do not remove, detach, recreate, pause or destroy the WebView here.
            // The transparent overlay window keeps YouTube's playback session alive.
            it.alpha = 0f
            it.flags = it.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            try { panel?.let { view -> wm.updateViewLayout(view, it) } } catch (_: Exception) {}
        }
        buildBubble()
    }

    private fun updateMeta() {
        val c = controller ?: return
        titleView?.text = c.mediaMetadata.title ?: c.currentMediaItem?.mediaMetadata?.title ?: "YUTA MUSIC"
        artistView?.text = c.mediaMetadata.artist ?: c.currentMediaItem?.mediaMetadata?.artist ?: "Local music"
        if (c.duration > 0) seek?.progress = (c.currentPosition * 1000 / c.duration).toInt().coerceIn(0, 1000)
    }

    private fun dragBubble(view: View, p: WindowManager.LayoutParams) {
        view.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dragX = e.rawX; dragY = e.rawY; originX = p.x; originY = p.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - dragX; val dy = e.rawY - dragY
                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) moved = true
                    if (moved) { p.x = originX + dx.toInt(); p.y = originY + dy.toInt(); try { wm.updateViewLayout(view, p) } catch (_: Exception) {} }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) showPanel(); true }
                else -> true
            }
        }
    }

    private fun dragHeader(view: View, p: WindowManager.LayoutParams) {
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dragX = e.rawX; dragY = e.rawY; originX = p.x; originY = p.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - dragX; val dy = e.rawY - dragY
                    if (abs(dx) > dp(5) || abs(dy) > dp(5)) moved = true
                    if (moved) { p.x = originX + dx.toInt(); p.y = originY + dy.toInt(); try { panel?.let { wm.updateViewLayout(it, p) } } catch (_: Exception) {} }
                    true
                }
                MotionEvent.ACTION_UP -> true
                else -> true
            }
        }
    }

    override fun onDestroy() {
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        web?.stopLoading()
        web?.destroy()
        web = null
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}