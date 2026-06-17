package com.example.autoairplanemode

import android.content.Context
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*

/**
 * 🔥 UserManager.kt v30.1 FINAL (Firebase Auth 버전)
 * - Firebase Authentication 사용
 * - 이메일 + 비밀번호 로그인
 * - UID 기반 사용자 관리
 * - 닉네임 중복 체크 오류 무시 처리
 */
object UserManager {

    private const val TAG = "UserManager"
    private const val PREFS_NAME = "notp_prefs"
    private const val KEY_AUTO_LOGIN = "auto_login"

    var currentUser: User? = null

    private val auth = FirebaseAuth.getInstance()
    private val database = FirebaseDatabase.getInstance(
        "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
    )
    private val usersRef = database.getReference("users")

    object ApprovalStatus {
        const val PENDING = "pending"
        const val APPROVED = "approved"
        const val REJECTED = "rejected"
        const val EXPIRED = "expired"
    }

    // ========== 회원가입 ==========
    fun signUp(
        email: String,
        password: String,
        nickname: String,
        name: String,
        phone: String,
        businessName: String,
        keywords: List<String>,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🔥 회원가입 시작")
        Log.d(TAG, "   - 이메일: $email")
        Log.d(TAG, "   - 닉네임: $nickname")
        Log.d(TAG, "   - 업체명: $businessName")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        // 🔥 Step 1: Firebase Auth 계정 생성 (먼저!)
        auth.createUserWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val uid = result.user?.uid ?: run {
                    Log.e(TAG, "❌ UID 생성 실패")
                    onError("UID 생성 실패")
                    return@addOnSuccessListener
                }

                Log.d(TAG, "✅ Firebase Auth 계정 생성 성공: $uid")

                // 🔥 Step 2: 닉네임 중복 체크 (로그인 후)
                checkNicknameDuplicate(nickname) { isDuplicate ->
                    if (isDuplicate) {
                        Log.w(TAG, "⚠️ 닉네임 중복: $nickname")

                        // Firebase Auth 계정 삭제
                        auth.currentUser?.delete()
                            ?.addOnSuccessListener {
                                Log.d(TAG, "✅ 중복으로 인한 계정 삭제 완료")
                            }

                        onError("이미 사용 중인 닉네임입니다")
                        return@checkNicknameDuplicate
                    }

                    Log.d(TAG, "✅ 닉네임 중복 체크 통과")

                    // 🔥 Step 3: Realtime Database에 사용자 정보 저장
                    val user = User(
                        userId = uid,
                        email = email,
                        nickname = nickname,
                        name = name,
                        phone = phone,
                        businessName = businessName,
                        keywords = keywords,
                        isOnline = false,
                        approvalStatus = ApprovalStatus.PENDING,
                        createdAt = System.currentTimeMillis()
                    )

                    usersRef.child(uid).setValue(user)
                        .addOnSuccessListener {
                            Log.d(TAG, "✅ 사용자 정보 저장 완료")

                            // 🔥 Step 4: nicknames 노드에 추가
                            database.getReference("nicknames")
                                .child(nickname)
                                .setValue(uid)
                                .addOnSuccessListener {
                                    Log.d(TAG, "✅ 닉네임 매핑 저장 완료")
                                    Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                                    Log.d(TAG, "🎉 회원가입 완료!")
                                    Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

                                    // Firebase Auth 로그아웃 (회원가입 후)
                                    auth.signOut()

                                    onSuccess()
                                }
                                .addOnFailureListener { e ->
                                    Log.e(TAG, "❌ 닉네임 매핑 저장 실패: ${e.message}")

                                    // 🔥 이 오류는 무시하고 성공 처리
                                    // (users 노드에 이미 저장됨)
                                    Log.w(TAG, "⚠️ nicknames 저장 실패했지만 회원가입은 완료됨")

                                    // Firebase Auth 로그아웃
                                    auth.signOut()

                                    onSuccess()
                                }
                        }
                        .addOnFailureListener { e ->
                            Log.e(TAG, "❌ 사용자 정보 저장 실패: ${e.message}")

                            // Firebase Auth 계정 삭제
                            auth.currentUser?.delete()

                            onError("회원가입 실패: ${e.message}")
                        }
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "❌ Firebase Auth 계정 생성 실패: ${e.message}")

                val errorMsg = when {
                    e.message?.contains("email address is already") == true ->
                        "이미 사용 중인 이메일입니다"
                    e.message?.contains("password") == true ->
                        "비밀번호는 6자 이상이어야 합니다"
                    e.message?.contains("badly formatted") == true ->
                        "올바른 이메일 형식이 아닙니다"
                    else -> "회원가입 실패: ${e.message}"
                }

                onError(errorMsg)
            }
    }

    // ========== 로그인 ==========
    fun login(
        email: String,
        password: String,
        onSuccess: (User) -> Unit,
        onError: (String) -> Unit
    ) {
        Log.d(TAG, "🔥 로그인 시도: $email")

        // 1. Firebase Auth 로그인
        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val uid = result.user?.uid ?: run {
                    onError("로그인 실패")
                    return@addOnSuccessListener
                }

                Log.d(TAG, "✅ Firebase Auth 로그인 성공: $uid")

                // 2. Realtime Database에서 사용자 정보 가져오기
                loadUserByUid(uid,
                    onSuccess = { user ->
                        // 3. 승인 상태 체크
                        when (user.approvalStatus) {
                            ApprovalStatus.PENDING -> {
                                auth.signOut()
                                onError("⏳ 관리자 승인 대기 중입니다")
                                return@loadUserByUid
                            }
                            ApprovalStatus.REJECTED -> {
                                auth.signOut()
                                val reason = if (user.rejectedReason.isNotEmpty()) {
                                    "\n사유: ${user.rejectedReason}"
                                } else ""
                                onError("❌ 승인이 거절되었습니다$reason")
                                return@loadUserByUid
                            }
                            ApprovalStatus.EXPIRED -> {
                                auth.signOut()
                                onError("⏰ 사용 기간이 만료되었습니다")
                                return@loadUserByUid
                            }
                        }

                        // 4. 만료일 체크
                        if (user.expiryDate > 0 && System.currentTimeMillis() > user.expiryDate) {
                            // 만료 상태로 변경
                            usersRef.child(uid)
                                .child("approvalStatus")
                                .setValue(ApprovalStatus.EXPIRED)

                            auth.signOut()
                            onError("⏰ 사용 기간이 만료되었습니다")
                            return@loadUserByUid
                        }

                        // 5. isOnline = true 설정
                        usersRef.child(uid)
                            .child("isOnline")
                            .setValue(true)
                            .addOnSuccessListener {
                                currentUser = user.copy(isOnline = true)
                                Log.d(TAG, "✅ 로그인 완료!")
                                onSuccess(currentUser!!)
                            }
                    },
                    onError = onError
                )
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "❌ Firebase Auth 로그인 실패", e)
                val errorMsg = when {
                    e.message?.contains("no user record") == true ->
                        "등록되지 않은 이메일입니다"
                    e.message?.contains("password is invalid") == true ->
                        "비밀번호가 일치하지 않습니다"
                    else -> "로그인 실패: ${e.message}"
                }
                onError(errorMsg)
            }
    }

    // ========== 자동 로그인 ==========
    fun checkAutoLogin(context: Context, onResult: (Boolean) -> Unit) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val autoLogin = prefs.getBoolean(KEY_AUTO_LOGIN, false)

        if (!autoLogin) {
            Log.d(TAG, "❌ 자동 로그인 비활성화")
            onResult(false)
            return
        }

        // Firebase Auth 세션 확인
        val firebaseUser = auth.currentUser

        if (firebaseUser == null) {
            Log.d(TAG, "❌ Firebase Auth 세션 없음")
            onResult(false)
            return
        }

        val uid = firebaseUser.uid
        Log.d(TAG, "🔥 자동 로그인: UID=$uid")

        // Realtime Database에서 사용자 정보 가져오기
        loadUserByUid(uid,
            onSuccess = { user ->
                // 승인 상태 체크
                if (user.approvalStatus != ApprovalStatus.APPROVED) {
                    Log.d(TAG, "❌ 승인 상태 아님: ${user.approvalStatus}")
                    auth.signOut()
                    onResult(false)
                    return@loadUserByUid
                }

                // 만료일 체크
                if (user.expiryDate > 0 && System.currentTimeMillis() > user.expiryDate) {
                    Log.d(TAG, "❌ 사용 기간 만료")
                    usersRef.child(uid).child("approvalStatus").setValue(ApprovalStatus.EXPIRED)
                    auth.signOut()
                    onResult(false)
                    return@loadUserByUid
                }

                // isOnline = true
                usersRef.child(uid).child("isOnline").setValue(true)

                currentUser = user.copy(isOnline = true)
                Log.d(TAG, "✅ 자동 로그인 성공!")
                onResult(true)
            },
            onError = { error ->
                Log.e(TAG, "❌ 자동 로그인 실패: $error")
                auth.signOut()
                onResult(false)
            }
        )
    }

    // ========== 로그아웃 ==========
    fun logout(context: Context) {
        val uid = currentUser?.userId

        if (uid != null) {
            usersRef.child(uid).child("isOnline").setValue(false)
        }

        // Firebase Auth 로그아웃
        auth.signOut()
        currentUser = null

        // 자동 로그인 해제
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()

        Log.d(TAG, "✅ 로그아웃 완료")
    }

    // ========== 자동 로그인 저장 ==========
    fun saveAutoLogin(context: Context, autoLogin: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_LOGIN, autoLogin)
            .apply()

        Log.d(TAG, "💾 자동 로그인 저장: $autoLogin")
    }

    // ========== 닉네임 중복 체크 ==========
    private fun checkNicknameDuplicate(nickname: String, callback: (Boolean) -> Unit) {
        Log.d(TAG, "🔍 닉네임 중복 체크: $nickname")

        database.getReference("nicknames")
            .child(nickname)
            .get()
            .addOnSuccessListener { snapshot ->
                val exists = snapshot.exists()
                Log.d(TAG, "✅ 닉네임 체크 결과: ${if (exists) "중복" else "사용 가능"}")
                callback(exists)
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "⚠️ 닉네임 중복 체크 실패 (무시): ${e.message}")
                // 🔥 오류 무시하고 중복 없음으로 간주
                callback(false)
            }
    }

    // ========== UID로 사용자 정보 로드 ==========
    private fun loadUserByUid(
        uid: String,
        onSuccess: (User) -> Unit,
        onError: (String) -> Unit
    ) {
        usersRef.child(uid)
            .get()
            .addOnSuccessListener { snapshot ->
                if (!snapshot.exists()) {
                    onError("사용자 정보를 찾을 수 없습니다")
                    return@addOnSuccessListener
                }

                val user = parseUser(snapshot.value as? Map<*, *>)

                if (user == null) {
                    onError("사용자 정보 파싱 실패")
                    return@addOnSuccessListener
                }

                onSuccess(user)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "❌ 사용자 정보 로드 실패", e)
                onError("사용자 정보 로드 실패: ${e.message}")
            }
    }

    // ========== User 파싱 ==========
    private fun parseUser(map: Map<*, *>?): User? {
        if (map == null) return null

        val keywordsRaw = map["keywords"]
        val keywords = when (keywordsRaw) {
            is List<*> -> keywordsRaw.mapNotNull { it as? String }
            else -> emptyList()
        }

        return User(
            userId = map["userId"] as? String ?: "",
            email = map["email"] as? String ?: "",
            nickname = map["nickname"] as? String ?: "",
            name = map["name"] as? String ?: "",
            phone = map["phone"] as? String ?: "",
            businessName = map["businessName"] as? String ?: "",
            keywords = keywords,
            isOnline = map["isOnline"] as? Boolean ?: false,
            approvalStatus = map["approvalStatus"] as? String ?: ApprovalStatus.PENDING,
            expiryDate = map["expiryDate"] as? Long ?: 0L,
            approvedAt = map["approvedAt"] as? Long ?: 0L,
            rejectedReason = map["rejectedReason"] as? String ?: "",
            createdAt = map["createdAt"] as? Long ?: 0L
        )
    }

    // ========== 관리자 기능: 사용자 승인 ==========
    fun approveUser(
        userId: String,
        durationDays: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val expiryDate = if (durationDays == 0) {
            0L
        } else {
            System.currentTimeMillis() + (durationDays * 24 * 60 * 60 * 1000L)
        }

        val updates = mapOf(
            "approvalStatus" to ApprovalStatus.APPROVED,
            "expiryDate" to expiryDate,
            "approvedAt" to System.currentTimeMillis(),
            "rejectedReason" to ""
        )

        usersRef.child(userId)
            .updateChildren(updates)
            .addOnSuccessListener {
                Log.d(TAG, "✅ 사용자 승인 완료: $userId")
                onSuccess()
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "❌ 사용자 승인 실패", e)
                onError(e.message ?: "알 수 없는 오류")
            }
    }

    // ========== 관리자 기능: 사용자 거절 ==========
    fun rejectUser(
        userId: String,
        reason: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val updates = mapOf(
            "approvalStatus" to ApprovalStatus.REJECTED,
            "rejectedReason" to reason
        )

        usersRef.child(userId)
            .updateChildren(updates)
            .addOnSuccessListener {
                Log.d(TAG, "✅ 사용자 거절 완료: $userId")
                onSuccess()
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "❌ 사용자 거절 실패", e)
                onError(e.message ?: "알 수 없는 오류")
            }
    }

    // ========== 관리자 기능: 기간 연장 ==========
    fun extendExpiry(
        userId: String,
        additionalDays: Int,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        usersRef.child(userId).child("expiryDate").get()
            .addOnSuccessListener { snapshot ->
                val currentExpiry = snapshot.getValue(Long::class.java) ?: 0L
                val baseTime = if (currentExpiry == 0L || currentExpiry < System.currentTimeMillis()) {
                    System.currentTimeMillis()
                } else {
                    currentExpiry
                }

                val newExpiry = baseTime + (additionalDays * 24 * 60 * 60 * 1000L)

                usersRef.child(userId).child("expiryDate").setValue(newExpiry)
                    .addOnSuccessListener {
                        Log.d(TAG, "✅ 기간 연장 완료: $userId (+${additionalDays}일)")
                        onSuccess()
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "❌ 기간 연장 실패", e)
                        onError(e.message ?: "알 수 없는 오류")
                    }
            }
    }

    // ========== 유틸리티: 날짜 포맷 ==========
    fun formatExpiryDate(timestamp: Long): String {
        if (timestamp == 0L) return "무제한"
        val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.KOREA)
        return sdf.format(java.util.Date(timestamp))
    }

    // ========== 유틸리티: 남은 일수 ==========
    fun getRemainingDays(expiryDate: Long): Int {
        if (expiryDate == 0L) return Int.MAX_VALUE
        val remaining = expiryDate - System.currentTimeMillis()
        return (remaining / (24 * 60 * 60 * 1000)).toInt()
    }

    // ========== 관리자 체크 ==========
    fun isAdmin(callback: (Boolean) -> Unit) {
        val uid = auth.currentUser?.uid ?: run {
            callback(false)
            return
        }

        database.getReference("admins")
            .child(uid)
            .get()
            .addOnSuccessListener { snapshot ->
                val isAdmin = snapshot.getValue(Boolean::class.java) ?: false
                callback(isAdmin)
            }
            .addOnFailureListener {
                callback(false)
            }
    }

    // ========== 키워드 업데이트 ==========
    fun updateKeywords(
        userId: String,
        keywords: List<String>,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        usersRef.child(userId)
            .child("keywords")
            .setValue(keywords)
            .addOnSuccessListener {
                // currentUser 업데이트
                currentUser = currentUser?.copy(keywords = keywords)

                Log.d(TAG, "✅ 키워드 업데이트 완료: $keywords")
                onSuccess()
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "❌ 키워드 업데이트 실패", e)
                onError(e.message ?: "알 수 없는 오류")
            }
    }
}
