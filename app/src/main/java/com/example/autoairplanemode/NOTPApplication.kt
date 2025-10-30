package com.example.autoairplanemode

import android.app.Application
import com.google.firebase.database.FirebaseDatabase

class NOTPApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        // Firebase 초기화 (앱 전체에서 한 번만)
        try {
            val database = FirebaseDatabase.getInstance(
                "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
            )
            database.setPersistenceEnabled(false)
            android.util.Log.d("NOTPApplication", "✅ Firebase 초기화 완료")
        } catch (e: Exception) {
            android.util.Log.e("NOTPApplication", "❌ Firebase 초기화 실패: ${e.message}")
        }
    }
}