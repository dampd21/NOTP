package com.example.autoairplanemode

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // UI 없이 바로 처리

        android.util.Log.d("SplashActivity", "앱 시작 - 자동 로그인 체크")

        // 자동 로그인 체크 (0.5초 대기)
        Handler(Looper.getMainLooper()).postDelayed({
            UserManager.checkAutoLogin(this) { isLoggedIn ->
                if (isLoggedIn) {
                    // 자동 로그인 성공 → MainActivity
                    android.util.Log.d("SplashActivity", "자동 로그인 성공 → MainActivity")
                    val intent = Intent(this, MainActivity::class.java)
                    startActivity(intent)
                } else {
                    // 로그인 필요 → LoginActivity
                    android.util.Log.d("SplashActivity", "로그인 필요 → LoginActivity")
                    val intent = Intent(this, LoginActivity::class.java)
                    startActivity(intent)
                }
                finish()
            }
        }, 500)
    }
}