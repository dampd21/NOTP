package com.example.autoairplanemode

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.database.FirebaseDatabase

/**
 * 🔥 NOTPApplication v4.0 FINAL
 *
 * 기능:
 * 1. Firebase 초기화 (앱 시작 시 1회)
 * 2. 앱 백그라운드 → isOnline = false
 * 3. 앱 포그라운드 → isOnline = true (자동 로그인 복원)
 * 4. 앱 종료 → isOnline = false
 *
 * 해결:
 * ✅ Multiple supertypes 오류 해결 (super<Application>.onCreate())
 * ✅ DefaultLifecycleObserver 사용
 * ✅ 앱 종료 후 재접속 시 "이미 로그인" 방지
 */
class NOTPApplication : Application(), DefaultLifecycleObserver {

    private lateinit var database: FirebaseDatabase

    override fun onCreate() {
        super<Application>.onCreate()  // 🔥 명시적으로 Application.onCreate() 호출

        // 1️⃣ Firebase 초기화 (앱 전체에서 한 번만)
        try {
            database = FirebaseDatabase.getInstance(
                "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
            )
            database.setPersistenceEnabled(false) // 오프라인 캐시 비활성화
            android.util.Log.d("NOTPApplication", "✅ Firebase 초기화 완료")
        } catch (e: Exception) {
            android.util.Log.e("NOTPApplication", "❌ Firebase 초기화 실패: ${e.message}")
        }

        // 2️⃣ 앱 라이프사이클 관찰 시작
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        android.util.Log.d("NOTPApplication", "✅ Application 시작 - 라이프사이클 관찰 활성화")
    }

    /**
     * 📱 앱이 포그라운드로 진입할 때
     * - 앱 다시 열기
     * - 화면 켜짐
     */
    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)  // 🔥 DefaultLifecycleObserver.onStart() 호출

        val userId = UserManager.currentUser?.userId
        val nickname = UserManager.currentUser?.nickname

        if (userId != null) {
            // 🔥 중요: 다른 기기에서 로그인했는지 체크
            database.getReference("users")
                .child(userId)
                .child("isOnline")
                .get()
                .addOnSuccessListener { snapshot ->
                    val isOnline = snapshot.getValue(Boolean::class.java) ?: false

                    if (isOnline) {
                        // 이미 다른 기기에서 로그인 중
                        android.util.Log.w("NOTPApplication", "⚠️ 다른 기기에서 로그인 중: ${nickname}")
                        // 필요시: UserManager.currentUser = null
                    } else {
                        // 정상 복귀 → isOnline = true
                        database.getReference("users")
                            .child(userId)
                            .child("isOnline")
                            .setValue(true)
                            .addOnSuccessListener {
                                android.util.Log.d("NOTPApplication", "📱 포그라운드: isOnline = true (${nickname})")
                            }
                    }
                }
                .addOnFailureListener { e ->
                    android.util.Log.e("NOTPApplication", "❌ isOnline 체크 실패: ${e.message}")
                }
        } else {
            android.util.Log.d("NOTPApplication", "⚠️ 포그라운드: 로그인 정보 없음")
        }
    }

    /**
     * 📱 앱이 백그라운드로 이동할 때
     * - 홈 버튼 누름
     * - 다른 앱으로 전환
     * - 화면 꺼짐
     */
    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)  // 🔥 DefaultLifecycleObserver.onStop() 호출

        val userId = UserManager.currentUser?.userId
        val nickname = UserManager.currentUser?.nickname

        if (userId != null) {
            database.getReference("users")
                .child(userId)
                .child("isOnline")
                .setValue(false)
                .addOnSuccessListener {
                    android.util.Log.d("NOTPApplication", "📱 백그라운드: isOnline = false (${nickname})")
                }
                .addOnFailureListener { e ->
                    android.util.Log.e("NOTPApplication", "❌ isOnline 업데이트 실패: ${e.message}")
                }
        } else {
            android.util.Log.d("NOTPApplication", "⚠️ 백그라운드: 로그인 정보 없음")
        }
    }

    /**
     * 📱 앱이 완전히 종료될 때 (프로세스 종료)
     * - "최근 앱"에서 스와이프로 제거
     * - 시스템에 의한 강제 종료
     *
     * ⚠️ 주의: 실제 기기에서는 거의 호출 안 됨!
     */
    override fun onTerminate() {
        super.onTerminate()

        val userId = UserManager.currentUser?.userId
        val nickname = UserManager.currentUser?.nickname

        if (userId != null) {
            database.getReference("users")
                .child(userId)
                .child("isOnline")
                .setValue(false)
                .addOnSuccessListener {
                    android.util.Log.d("NOTPApplication", "🛑 앱 종료: isOnline = false (${nickname})")
                }
        }

        android.util.Log.d("NOTPApplication", "🛑 Application 종료")
    }
}