package com.example.autoairplanemode

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.database.*

object UserManager {

    private const val PREFS_NAME = "NOTP_USER_PREFS"
    private const val KEY_USER_ID = "userId"
    private const val KEY_NICKNAME = "nickname"

    private val database = FirebaseDatabase.getInstance(
        "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
    )
    private val usersRef = database.getReference("users")
    private val nicknamesRef = database.getReference("nicknames")

    // 현재 로그인된 사용자 정보
    var currentUser: User? = null
        private set

    // SharedPreferences
    private fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    // ========== 자동 로그인 체크 ==========
    fun checkAutoLogin(context: Context, onResult: (Boolean) -> Unit) {
        val prefs = getPrefs(context)
        val userId = prefs.getString(KEY_USER_ID, null)
        val nickname = prefs.getString(KEY_NICKNAME, null)

        if (userId.isNullOrEmpty() || nickname.isNullOrEmpty()) {
            android.util.Log.d("UserManager", "자동 로그인 정보 없음")
            onResult(false)
            return
        }

        android.util.Log.d("UserManager", "자동 로그인 시도: $nickname")

        // Firebase에서 사용자 정보 로드
        loadUser(userId, nickname,
            onSuccess = { user ->
                currentUser = user
                android.util.Log.d("UserManager", "자동 로그인 성공: ${user.nickname}")
                onResult(true)
            },
            onError = {
                android.util.Log.e("UserManager", "자동 로그인 실패")
                onResult(false)
            }
        )
    }

    // ========== 로그인 ==========
    fun login(
        nickname: String,
        onSuccess: (User) -> Unit,
        onError: (String) -> Unit,
        context: Context
    ) {
        android.util.Log.d("UserManager", "로그인 시도: $nickname")

        // 닉네임으로 userId 찾기
        nicknamesRef.child(nickname).get()
            .addOnSuccessListener { snapshot ->
                val userId = snapshot.getValue(String::class.java)

                if (userId == null) {
                    android.util.Log.e("UserManager", "존재하지 않는 닉네임: $nickname")
                    onError("존재하지 않는 닉네임입니다")
                    return@addOnSuccessListener
                }

                // 사용자 정보 로드
                loadUser(userId, nickname,
                    onSuccess = { user ->
                        currentUser = user

                        // SharedPreferences에 저장 (자동 로그인)
                        saveLoginInfo(context, userId, nickname)

                        android.util.Log.d("UserManager", "로그인 성공: ${user.nickname}")
                        onSuccess(user)
                    },
                    onError = onError
                )
            }
            .addOnFailureListener { e ->
                android.util.Log.e("UserManager", "로그인 실패: ${e.message}")
                onError(e.message ?: "로그인 실패")
            }
    }

    // ========== 회원가입 ==========
    fun signUp(
        nickname: String,
        name: String,
        phone: String,
        email: String,
        businessName: String,
        keywords: List<String>,
        onSuccess: (User) -> Unit,
        onError: (String) -> Unit,
        context: Context
    ) {
        android.util.Log.d("UserManager", "회원가입 시도: $nickname")

        // 닉네임 중복 확인
        checkNicknameDuplicate(nickname) { isAvailable ->
            if (!isAvailable) {
                onError("이미 사용 중인 닉네임입니다")
                return@checkNicknameDuplicate
            }

            val userId = generateUserId()

            val user = User(
                userId = userId,
                nickname = nickname,
                name = name,
                phone = phone,
                email = email,
                businessName = businessName,
                keywords = keywords,
                createdAt = System.currentTimeMillis()
            )

            // Firebase에 저장
            usersRef.child(userId).setValue(user.toMap())
                .addOnSuccessListener {
                    // 닉네임 등록
                    nicknamesRef.child(nickname).setValue(userId)
                        .addOnSuccessListener {
                            currentUser = user

                            // SharedPreferences에 저장
                            saveLoginInfo(context, userId, nickname)

                            android.util.Log.d("UserManager", "회원가입 성공: $nickname")
                            onSuccess(user)
                        }
                        .addOnFailureListener { e ->
                            android.util.Log.e("UserManager", "닉네임 등록 실패: ${e.message}")
                            onError(e.message ?: "회원가입 실패")
                        }
                }
                .addOnFailureListener { e ->
                    android.util.Log.e("UserManager", "회원가입 실패: ${e.message}")
                    onError(e.message ?: "회원가입 실패")
                }
        }
    }

    // ========== 닉네임 중복 확인 ==========
    fun checkNicknameDuplicate(nickname: String, onResult: (Boolean) -> Unit) {
        nicknamesRef.child(nickname).get()
            .addOnSuccessListener { snapshot ->
                val isAvailable = !snapshot.exists()
                android.util.Log.d("UserManager", "닉네임 중복 확인: $nickname → ${if (isAvailable) "사용 가능" else "중복"}")
                onResult(isAvailable)
            }
            .addOnFailureListener {
                onResult(false)
            }
    }

    // ========== 로그아웃 ==========
    fun logout(context: Context) {
        currentUser = null

        val prefs = getPrefs(context)
        prefs.edit().clear().apply()

        android.util.Log.d("UserManager", "로그아웃 완료")
    }

    // ========== UserId 생성 ==========
    private fun generateUserId(): String {
        val timestamp = System.currentTimeMillis()
        val random = (1000..9999).random()
        return "USER_${timestamp}_${random}"
    }

    // ========== 내부 함수 ==========

    private fun loadUser(
        userId: String,
        nickname: String,
        onSuccess: (User) -> Unit,
        onError: (String) -> Unit
    ) {
        usersRef.child(userId).get()
            .addOnSuccessListener { snapshot ->
                val map = snapshot.value as? Map<*, *>

                if (map == null) {
                    onError("사용자 정보를 찾을 수 없습니다")
                    return@addOnSuccessListener
                }

                val keywordsRaw = map["keywords"]
                val keywords = when (keywordsRaw) {
                    is List<*> -> keywordsRaw.mapNotNull { it as? String }
                    else -> emptyList()
                }

                val user = User(
                    userId = map["userId"] as? String ?: userId,
                    nickname = map["nickname"] as? String ?: nickname,
                    name = map["name"] as? String ?: "",
                    phone = map["phone"] as? String ?: "",
                    email = map["email"] as? String ?: "",
                    businessName = map["businessName"] as? String ?: "",
                    keywords = keywords,
                    createdAt = map["createdAt"] as? Long ?: 0L
                )

                onSuccess(user)
            }
            .addOnFailureListener { e ->
                onError(e.message ?: "사용자 정보 로드 실패")
            }
    }

    private fun saveLoginInfo(context: Context, userId: String, nickname: String) {
        val prefs = getPrefs(context)
        prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_NICKNAME, nickname)
            .apply()

        android.util.Log.d("UserManager", "로그인 정보 저장: $nickname")
    }

    // ========== 추가 함수 (단독 실행용) ========== ⭐

    /**
     * 현재 로그인된 사용자의 ID 반환
     * @return userId or null
     */
    fun getCurrentUserId(context: Context): String? {
        return currentUser?.userId
    }

    /**
     * Firebase에서 사용자 정보 가져오기
     * @param userId 사용자 ID
     * @param callback 콜백 (Map<String, Any>?)
     */
    fun getUserInfo(userId: String, callback: (Map<String, Any>?) -> Unit) {
        usersRef.child(userId).get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    val userInfo = snapshot.value as? Map<String, Any>
                    android.util.Log.d("UserManager", "사용자 정보 로드 성공: $userId")
                    callback(userInfo)
                } else {
                    android.util.Log.e("UserManager", "사용자 정보 없음: $userId")
                    callback(null)
                }
            }
            .addOnFailureListener { e ->
                android.util.Log.e("UserManager", "사용자 정보 로드 실패: ${e.message}")
                callback(null)
            }
    }
}

// ========== 데이터 클래스 ==========

data class User(
    val userId: String = "",
    val nickname: String = "",
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val businessName: String = "",
    val keywords: List<String> = emptyList(),
    val createdAt: Long = 0
) {
    fun toMap(): Map<String, Any> {
        return mapOf(
            "userId" to userId,
            "nickname" to nickname,
            "name" to name,
            "phone" to phone,
            "email" to email,
            "businessName" to businessName,
            "keywords" to keywords,
            "createdAt" to createdAt
        )
    }
}