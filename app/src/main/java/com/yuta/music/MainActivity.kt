package com.yuta.music

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : AppCompatActivity() {
    private lateinit var songsBox: LinearLayout
    private lateinit var currentTitle: TextView
    private lateinit var currentArtist: TextView
    private lateinit var youtubeWebView: WebView
    private val songs = mutableListOf<Song>()
    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val audioPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadSongs() else findViewById<TextView>(R.id.permissionInfo).text =
            "Audio permission is needed to read your local music."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        songsBox = findViewById(R.id.songList)
        currentTitle = findViewById(R.id.nowPlaying)
        currentArtist = findViewById(R.id.artistPlaying)
        youtubeWebView = findViewById(R.id.youtubeWebView)
        youtubeWebView.webViewClient = WebViewClient()
        youtubeWebView.webChromeClient = WebChromeClient()
        youtubeWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        val token = SessionToken(this, ComponentName(this, MusicPlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            try { controller = controllerFuture?.get() } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(this))
        findViewById<Button>(R.id.tabLocal).setOnClickListener { showLocal() }
        findViewById<Button>(R.id.tabYoutube).setOnClickListener { showYoutube() }
        findViewById<Button>(R.id.searchYoutube).setOnClickListener { searchYoutube() }
        findViewById<Button>(R.id.playPause).setOnClickListener {
            controller?.let { if (it.isPlaying) it.pause() else it.play() }
        }
        findViewById<Button>(R.id.previous).setOnClickListener { controller?.seekToPreviousMediaItem() }
        findViewById<Button>(R.id.next).setOnClickListener { controller?.seekToNextMediaItem() }
        findViewById<Button>(R.id.overlayPill).setOnClickListener { launchOverlay(false) }
        findViewById<Button>(R.id.overlayPanel).setOnClickListener { launchOverlay(true) }
        requestAudioAccess()
    }

    private fun requestAudioAccess() {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) loadSongs()
        else audioPermission.launch(permission)
    }

    private fun loadSongs() {
        songs.clear()
        songsBox.removeAllViews()
        val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val columns = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST)
        contentResolver.query(uri, columns, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
            "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                songs.add(Song(id, c.getString(titleCol) ?: "Unknown track",
                    c.getString(artistCol) ?: "Unknown artist", Uri.withAppendedPath(uri, id.toString())))
            }
        }
        findViewById<TextView>(R.id.permissionInfo).text =
            if (songs.isEmpty()) "No music found on this device yet." else "${songs.size} tracks available on this device"
        songs.forEachIndexed { index, song ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(12, 12, 12, 12)
                setBackgroundResource(R.drawable.bg_soft_card)
                addView(TextView(context).apply {
                    text = "♫"; textSize = 23f; setTextColor(0xFF2563EB.toInt())
                    gravity = android.view.Gravity.CENTER
                }, LinearLayout.LayoutParams(42, 48))
                val textBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(12, 0, 0, 0) }
                textBox.addView(TextView(context).apply {
                    text = song.title; textSize = 14f; setTextColor(0xFF17243B.toInt())
                    maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                })
                textBox.addView(TextView(context).apply {
                    text = song.artist; textSize = 11f; setTextColor(0xFF7B8AA5.toInt())
                })
                addView(textBox, LinearLayout.LayoutParams(0, -2, 1f))
                setOnClickListener { playFrom(index) }
            }
            songsBox.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        }
    }

    private fun playFrom(index: Int) {
        val c = controller ?: run {
            Toast.makeText(this, "Player is connecting. Tap the song again.", Toast.LENGTH_SHORT).show()
            return
        }
        c.setMediaItems(songs.map { MediaItem.fromUri(it.uri) }, index, 0L)
        c.prepare(); c.play()
        currentTitle.text = songs[index].title
        currentArtist.text = songs[index].artist
        findViewById<Button>(R.id.playPause).text = "Ⅱ"
    }

    private fun showLocal() {
        findViewById<LinearLayout>(R.id.youtubeSearchBox).visibility = View.GONE
        findViewById<LinearLayout>(R.id.libraryContent).visibility = View.VISIBLE
        if (songs.isEmpty()) loadSongs()
    }
    private fun showYoutube() {
        findViewById<LinearLayout>(R.id.youtubeSearchBox).visibility = View.VISIBLE
        findViewById<LinearLayout>(R.id.libraryContent).visibility = View.GONE
        if (youtubeWebView.url == null) youtubeWebView.loadUrl("https://m.youtube.com/")
    }
    private fun searchYoutube() {
        val query = findViewById<EditText>(R.id.searchInput).text.toString().trim()
        if (query.isBlank()) {
            Toast.makeText(this, "Enter a song or artist name.", Toast.LENGTH_SHORT).show(); return
        }
        youtubeWebView.loadUrl("https://m.youtube.com/results?search_query=" + Uri.encode(query))
    }
    private fun launchOverlay(compact: Boolean) {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Allow Display over other apps, then tap the overlay button again.", Toast.LENGTH_LONG).show()
            return
        }
        startService(Intent(this, FloatingPlayerService::class.java).putExtra("compact", compact))
    }
    override fun onDestroy() {
        if (::youtubeWebView.isInitialized) youtubeWebView.destroy()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        super.onDestroy()
    }
}
