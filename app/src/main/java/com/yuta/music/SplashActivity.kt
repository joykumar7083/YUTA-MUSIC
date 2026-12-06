package com.yuta.music

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.animation.DecelerateInterpolator
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class SplashActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(13, 24, 46)
        window.navigationBarColor = android.graphics.Color.rgb(13, 24, 46)
        window.decorView.systemUiVisibility = 0
        setContentView(R.layout.activity_splash)
        val progress = findViewById<ProgressBar>(R.id.splashProgress)
        val status = findViewById<TextView>(R.id.splashStatus)
        ValueAnimator.ofInt(0, 100).apply {
            duration = 1250
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val value = it.animatedValue as Int
                progress.progress = value
                status.text = when {
                    value < 35 -> "Preparing your music space"
                    value < 75 -> "Loading your library"
                    else -> "Almost ready"
                }
            }
            start()
        }
        handler.postDelayed({
            startActivity(Intent(this, MainActivity::class.java))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }, 1320)
    }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}