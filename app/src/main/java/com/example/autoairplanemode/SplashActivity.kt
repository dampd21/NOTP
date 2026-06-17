package com.example.autoairplanemode

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity

/**
 * 🔥 SplashActivity.kt v30.0 (Firebase Auth 버전)
 * - Firebase Auth 세션 자동 확인
 */
class SplashActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        // 1초 후 자동 로그인 체크
        Handler(Looper.getMainLooper()).postDelayed({
            checkAutoLogin()
        }, 1000)
    }

    private fun checkAutoLogin() {
        UserManager.checkAutoLogin(this) { success ->
            if (success) {
                android.util.Log.d("SplashActivity", "✅ 자동 로그인 성공")

                // MainActivity로 이동
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            } else {
                android.util.Log.d("SplashActivity", "❌ 자동 로그인 실패 → LoginActivity")

                // LoginActivity로 이동
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
        }
    }
}