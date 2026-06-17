package com.example.autoairplanemode

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.FirebaseDatabase
import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.view.GestureDetector
import android.view.MotionEvent

/**
 * 🔥 MainActivity.kt v32.1 FINAL (일시정지 기능 제거)
 * - 이메일 표시
 * - Firebase Auth 로그아웃
 * - 관리자 모드 (Firebase Auth UID 기반)
 * - isOnline = false (onDestroy)
 * - FloatingPauseService 제거
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val REQUEST_BATTERY_OPTIMIZATION = 1001
    }

    private lateinit var btnCreateRoom: Button
    private lateinit var btnJoinRoom: Button
    private lateinit var btnSoloMode: Button

    private lateinit var tvUserInfo: TextView
    private lateinit var tvBusinessName: TextView
    private lateinit var tvKeywords: TextView
    private lateinit var tvExpiryInfo: TextView
    private lateinit var btnLogout: Button
    private lateinit var btnEditInfo: Button

    private val database = FirebaseDatabase.getInstance(
        "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
    )

    private var currentUserId: String = ""
    private var currentNickname: String = ""
    private var isProcessing = false

    // 🔥 관리자 모드용 GestureDetector
    private lateinit var gestureDetector: GestureDetector

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 🔥 로그인 체크
        if (UserManager.currentUser == null) {
            android.util.Log.d("MainActivity", "로그인 필요 → LoginActivity로 이동")
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
            return
        }

        val user = UserManager.currentUser!!
        currentUserId = user.userId
        currentNickname = user.nickname

        android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        android.util.Log.d("MainActivity", "MainActivity 시작")
        android.util.Log.d("MainActivity", "   - 이메일: ${user.email}")
        android.util.Log.d("MainActivity", "   - 닉네임: $currentNickname")
        android.util.Log.d("MainActivity", "   - UID: $currentUserId")
        android.util.Log.d("MainActivity", "   - 업체명: ${user.businessName}")
        android.util.Log.d("MainActivity", "   - 키워드: ${user.keywords}")
        android.util.Log.d("MainActivity", "   - 만료일: ${UserManager.formatExpiryDate(user.expiryDate)}")
        android.util.Log.d("MainActivity", "   - 남은 일수: ${UserManager.getRemainingDays(user.expiryDate)}일")
        android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        setContentView(R.layout.activity_main)

        requestBatteryOptimizationExemption()

        // UI 초기화
        btnCreateRoom = findViewById(R.id.btnCreateRoom)
        btnJoinRoom = findViewById(R.id.btnJoinRoom)
        btnSoloMode = findViewById(R.id.btnSoloMode)

        tvUserInfo = findViewById(R.id.tvUserInfo)
        tvBusinessName = findViewById(R.id.tvBusinessName)
        tvKeywords = findViewById(R.id.tvKeywords)
        tvExpiryInfo = findViewById(R.id.tvExpiryInfo)
        btnLogout = findViewById(R.id.btnLogout)
        btnEditInfo = findViewById(R.id.btnEditInfo)

        displayUserInfo()
        setupAdminMode()

        // 버튼 클릭
        btnCreateRoom.setOnClickListener {
            onCreateRoomClick()
        }

        btnJoinRoom.setOnClickListener {
            onJoinRoomClick()
        }

        btnSoloMode.setOnClickListener {
            onSoloModeClick()
        }

        btnLogout.setOnClickListener {
            showLogoutConfirmDialog()
        }

        btnEditInfo.setOnClickListener {
            showEditInfoDialog()
        }
    }

    // 🔥 앱 종료 시 isOnline = false (필수!)
    override fun onDestroy() {
        super.onDestroy()

        if (isFinishing) {
            val userId = UserManager.currentUser?.userId

            if (userId != null) {
                database.getReference("users")
                    .child(userId)
                    .child("isOnline")
                    .setValue(false)
                    .addOnSuccessListener {
                        android.util.Log.d("MainActivity", "MainActivity 종료: isOnline = false")
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("MainActivity", "isOnline 업데이트 실패: ${e.message}")
                    }
            }
        }
    }

    private fun displayUserInfo() {
        val user = UserManager.currentUser ?: return

        // 🔥 이메일 표시 추가
        tvUserInfo.text = "👤 ${user.nickname}님 환영합니다!\n📧 ${user.email}"
        tvBusinessName.text = "🏢 업체명: ${user.businessName}"
        tvKeywords.text = "🔑 키워드: ${user.keywords.joinToString(", ")}"

        // 🔥 만료일 표시
        val expiryText = UserManager.formatExpiryDate(user.expiryDate)
        val remainingDays = UserManager.getRemainingDays(user.expiryDate)

        tvExpiryInfo.text = if (user.expiryDate == 0L) {
            "⏰ 사용 기간: 무제한 ✅"
        } else if (remainingDays <= 3) {
            "⚠️ 사용 기간: ${remainingDays}일 남음 (만료 임박!)"
        } else if (remainingDays <= 7) {
            "⏰ 사용 기간: ${remainingDays}일 남음"
        } else {
            "📅 만료일: $expiryText (${remainingDays}일 남음)"
        }

        // 🔥 색상 변경
        tvExpiryInfo.setTextColor(
            when {
                user.expiryDate == 0L -> android.graphics.Color.parseColor("#4CAF50")  // 초록
                remainingDays <= 3 -> android.graphics.Color.parseColor("#F44336")  // 빨강
                remainingDays <= 7 -> android.graphics.Color.parseColor("#FF9800")  // 주황
                else -> android.graphics.Color.parseColor("#2196F3")  // 파랑
            }
        )

        android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        android.util.Log.d("MainActivity", "📊 사용자 정보 표시:")
        android.util.Log.d("MainActivity", "   - 이메일: ${user.email}")
        android.util.Log.d("MainActivity", "   - 닉네임: ${user.nickname}")
        android.util.Log.d("MainActivity", "   - 업체명: ${user.businessName}")
        android.util.Log.d("MainActivity", "   - 키워드: ${user.keywords}")
        android.util.Log.d("MainActivity", "   - 만료일: $expiryText")
        android.util.Log.d("MainActivity", "   - 남은 일수: ${remainingDays}일")
        android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
    }

    // 🔥 관리자 모드 (로그아웃 버튼 3초 길게 누르기)
    private fun setupAdminMode() {
        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent) {
                super.onLongPress(e)
                openAdminMode()
            }
        })

        btnLogout.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            false
        }
    }

    private fun openAdminMode() {
        android.util.Log.d("MainActivity", "🔐 관리자 모드 시도")

        UserManager.isAdmin { isAdmin ->
            if (isAdmin) {
                Toast.makeText(this, "🔐 관리자 모드 진입", Toast.LENGTH_SHORT).show()
                startActivity(Intent(this, AdminActivity::class.java))
            } else {
                Toast.makeText(this, "⚠️ 관리자 권한이 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showLogoutConfirmDialog() {
        AlertDialog.Builder(this)
            .setTitle("🚪 로그아웃")
            .setMessage("정말 로그아웃 하시겠습니까?")
            .setPositiveButton("로그아웃") { dialog, _ ->
                performLogout()
                dialog.dismiss()
            }
            .setNegativeButton("취소") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    private fun performLogout() {
        android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        android.util.Log.d("MainActivity", "🚪 로그아웃 실행 시작...")
        android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        // 🔥 UserManager.logout() 사용 (Firebase Auth 로그아웃 포함)
        UserManager.logout(this)

        Toast.makeText(this, "✅ 로그아웃되었습니다", Toast.LENGTH_SHORT).show()

        // LoginActivity로 이동
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()

        android.util.Log.d("MainActivity", "✅ 로그아웃 완료! LoginActivity로 이동")
        android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
    }

    private fun showEditInfoDialog() {
        val user = UserManager.currentUser ?: return

        val dialogView = layoutInflater.inflate(R.layout.dialog_edit_keywords, null)
        val tvUserInfo = dialogView.findViewById<TextView>(R.id.tvUserInfo)
        val etKeyword1 = dialogView.findViewById<EditText>(R.id.etKeyword1)
        val etKeyword2 = dialogView.findViewById<EditText>(R.id.etKeyword2)
        val etKeyword3 = dialogView.findViewById<EditText>(R.id.etKeyword3)
        val etKeyword4 = dialogView.findViewById<EditText>(R.id.etKeyword4)
        val etKeyword5 = dialogView.findViewById<EditText>(R.id.etKeyword5)

        // 🔥 현재 사용자 정보 표시 (읽기 전용)
        tvUserInfo.text = """
        📧 이메일: ${user.email}
        👤 닉네임: ${user.nickname}
        👤 이름: ${user.name}
        📞 전화번호: ${user.phone}
        🏢 업체명: ${user.businessName}
    """.trimIndent()

        // 🔥 현재 키워드 표시
        if (user.keywords.isNotEmpty()) etKeyword1.setText(user.keywords.getOrNull(0) ?: "")
        if (user.keywords.size > 1) etKeyword2.setText(user.keywords.getOrNull(1) ?: "")
        if (user.keywords.size > 2) etKeyword3.setText(user.keywords.getOrNull(2) ?: "")
        if (user.keywords.size > 3) etKeyword4.setText(user.keywords.getOrNull(3) ?: "")
        if (user.keywords.size > 4) etKeyword5.setText(user.keywords.getOrNull(4) ?: "")

        AlertDialog.Builder(this)
            .setTitle("✏️ 키워드 수정")
            .setView(dialogView)
            .setPositiveButton("수정") { dialog, _ ->
                val keyword1 = etKeyword1.text.toString().trim()
                val keyword2 = etKeyword2.text.toString().trim()
                val keyword3 = etKeyword3.text.toString().trim()
                val keyword4 = etKeyword4.text.toString().trim()
                val keyword5 = etKeyword5.text.toString().trim()

                // 🔥 키워드 1 필수 체크
                if (keyword1.isEmpty()) {
                    Toast.makeText(this, "❌ 키워드 1은 필수입니다", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                // 🔥 키워드 리스트 생성
                val newKeywords = mutableListOf<String>()
                if (keyword1.isNotEmpty()) newKeywords.add(keyword1)
                if (keyword2.isNotEmpty()) newKeywords.add(keyword2)
                if (keyword3.isNotEmpty()) newKeywords.add(keyword3)
                if (keyword4.isNotEmpty()) newKeywords.add(keyword4)
                if (keyword5.isNotEmpty()) newKeywords.add(keyword5)

                android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                android.util.Log.d("MainActivity", "✏️ 키워드 수정 요청:")
                android.util.Log.d("MainActivity", "   - 기존: ${user.keywords}")
                android.util.Log.d("MainActivity", "   - 수정: $newKeywords")
                android.util.Log.d("MainActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

                updateKeywords(newKeywords)
                dialog.dismiss()
            }
            .setNegativeButton("취소") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }

    // 🔥 키워드 업데이트 함수
    private fun updateKeywords(newKeywords: List<String>) {
        val userId = UserManager.currentUser?.userId ?: return

        UserManager.updateKeywords(
            userId = userId,
            keywords = newKeywords,
            onSuccess = {
                displayUserInfo()
                Toast.makeText(this, "✅ 키워드가 수정되었습니다", Toast.LENGTH_SHORT).show()
            },
            onError = { error ->
                Toast.makeText(this, "❌ 수정 실패: $error", Toast.LENGTH_LONG).show()
            }
        )
    }

    override fun onResume() {
        super.onResume()
        displayUserInfo()
    }

    private fun requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            val packageName = packageName

            if (!powerManager.isIgnoringBatteryOptimizations(packageName)) {
                android.util.Log.d("MainActivity", "========================================")
                android.util.Log.d("MainActivity", "⚠️ 배터리 최적화 제외 필요")
                android.util.Log.d("MainActivity", "========================================")

                try {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    intent.data = Uri.parse("package:$packageName")
                    startActivityForResult(intent, REQUEST_BATTERY_OPTIMIZATION)

                    android.util.Log.d("MainActivity", "✅ 배터리 최적화 제외 요청 화면 열림")

                } catch (e: Exception) {
                    android.util.Log.e("MainActivity", "❌ 배터리 최적화 제외 요청 실패: ${e.message}")

                    try {
                        val settingsIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        startActivity(settingsIntent)

                        Toast.makeText(
                            this,
                            "⚠️ NOTP 앱을 찾아서 '허용'으로 설정해주세요",
                            Toast.LENGTH_LONG
                        ).show()
                    } catch (e2: Exception) {
                        android.util.Log.e("MainActivity", "❌ 설정 화면 열기 실패: ${e2.message}")
                    }
                }
            } else {
                android.util.Log.d("MainActivity", "✅ 이미 배터리 최적화 제외됨")
            }
        }
    }

    private fun onCreateRoomClick() {
        if (!checkAccessibilityService()) return
        if (!checkNotificationPermission()) return

        showCreateRoomDialog()
    }

    private fun showCreateRoomDialog() {
        val user = UserManager.currentUser ?: return

        val dialogView = layoutInflater.inflate(R.layout.dialog_create_room, null)
        val etRoomName = dialogView.findViewById<EditText>(R.id.etRoomName)
        val spinnerMaxParticipants = dialogView.findViewById<Spinner>(R.id.spinnerMaxParticipants)
        val tvBusinessName = dialogView.findViewById<TextView>(R.id.tvBusinessName)

        // 🔥 최대 인원 Spinner 스타일 개선
        val participantCounts = (5..15).map { "${it}명" }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, participantCounts)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerMaxParticipants.adapter = adapter

        tvBusinessName.text = user.businessName

        // 🔥 다이얼로그 스타일 개선
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("만들기") { _, _ ->
                val roomName = etRoomName.text.toString().trim()
                val maxParticipants = spinnerMaxParticipants.selectedItemPosition + 5

                if (roomName.isEmpty()) {
                    Toast.makeText(this, "방 이름을 입력해주세요", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                createRoom(roomName, maxParticipants)
            }
            .setNegativeButton("취소", null)
            .create()

        // 🔥 다이얼로그 배경 투명하게
        dialog.window?.setBackgroundDrawableResource(android.R.drawable.dialog_holo_light_frame)

        dialog.show()
    }

    private fun createRoom(roomName: String, maxParticipants: Int) {
        if (isProcessing) {
            Toast.makeText(this, "처리 중입니다...", Toast.LENGTH_SHORT).show()
            return
        }

        isProcessing = true
        Toast.makeText(this, "방 만드는 중...", Toast.LENGTH_SHORT).show()

        FirebaseManager.createRoom(
            roomName = roomName,
            hostId = currentUserId,
            hostName = currentNickname,
            maxParticipants = maxParticipants
        ) { roomCode ->
            isProcessing = false

            if (roomCode != null) {
                Toast.makeText(this, "✅ 방 생성 완료!", Toast.LENGTH_SHORT).show()
                android.util.Log.d("MainActivity", "방 생성 성공: $roomCode (${maxParticipants}명)")

                val intent = Intent(this, RoomActivity::class.java)
                intent.putExtra("ROOM_CODE", roomCode)
                intent.putExtra("USER_ID", currentUserId)
                intent.putExtra("NICKNAME", currentNickname)
                intent.putExtra("IS_HOST", true)
                startActivity(intent)
            } else {
                Toast.makeText(this, "❌ 방 생성 실패", Toast.LENGTH_LONG).show()
                android.util.Log.e("MainActivity", "방 생성 실패")
            }
        }
    }

    private fun onJoinRoomClick() {
        if (!checkAccessibilityService()) return
        if (!checkNotificationPermission()) return

        val intent = Intent(this, RoomListActivity::class.java)
        startActivity(intent)
    }

    private fun onSoloModeClick() {
        if (!checkAccessibilityService()) return
        if (!checkNotificationPermission()) return
        showSoloModeDialog()
    }

    private fun showSoloModeDialog() {
        val user = UserManager.currentUser
        if (user == null) {
            Toast.makeText(this, "로그인 정보가 없습니다", Toast.LENGTH_SHORT).show()
            return
        }

        if (user.keywords.isEmpty()) {
            Toast.makeText(this, "등록된 키워드가 없습니다\n정보 수정에서 키워드를 등록하세요", Toast.LENGTH_LONG).show()
            return
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_solo_mode, null)
        val spinnerKeyword = dialogView.findViewById<Spinner>(R.id.spinnerKeyword)
        val tvBusinessName = dialogView.findViewById<TextView>(R.id.tvBusinessName)
        val btnDecrease = dialogView.findViewById<Button>(R.id.btnDecrease)
        val btnIncrease = dialogView.findViewById<Button>(R.id.btnIncrease)
        val tvRepeatCount = dialogView.findViewById<TextView>(R.id.tvRepeatCount)
        val btnStartSolo = dialogView.findViewById<Button>(R.id.btnStartSolo)

        // 🔥 키워드 Spinner 스타일 개선
        val keywordAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            user.keywords
        )
        keywordAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerKeyword.adapter = keywordAdapter

        tvBusinessName.text = user.businessName

        var repeatCount = 1

        btnDecrease.setOnClickListener {
            if (repeatCount > 1) {
                repeatCount--
                tvRepeatCount.text = repeatCount.toString()
            }
        }

        btnIncrease.setOnClickListener {
            if (repeatCount < 10) {
                repeatCount++
                tvRepeatCount.text = repeatCount.toString()
            }
        }

        // 🔥 다이얼로그 스타일 개선
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        // 🔥 다이얼로그 배경 투명하게 (모서리 둥글게)
        dialog.window?.setBackgroundDrawableResource(android.R.drawable.dialog_holo_light_frame)

        btnStartSolo.setOnClickListener {
            val selectedKeyword = spinnerKeyword.selectedItem?.toString() ?: ""

            if (selectedKeyword.isEmpty()) {
                Toast.makeText(this, "키워드를 선택하세요", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialog.dismiss()

            android.util.Log.d("MainActivity", "단독 실행: $selectedKeyword / ${user.businessName} (${repeatCount}회)")

            startSoloMode(selectedKeyword, user.businessName, repeatCount)
        }

        dialog.show()
    }

    private fun startSoloMode(keyword: String, businessName: String, repeatCount: Int = 1) {
        val service = AutoClickService.instance
        if (service == null) {
            Toast.makeText(this, "접근성 서비스를 먼저 활성화해주세요", Toast.LENGTH_LONG).show()
            openAccessibilitySettings()
            return
        }

        android.util.Log.d("MainActivity", "========================================")
        android.util.Log.d("MainActivity", "🎯 솔로 모드 시작!")
        android.util.Log.d("MainActivity", "키워드: $keyword")
        android.util.Log.d("MainActivity", "업체명: $businessName")
        android.util.Log.d("MainActivity", "반복: ${repeatCount}회")
        android.util.Log.d("MainActivity", "========================================")

        // ❌ FloatingPauseService 시작 코드 완전 제거

        Handler(Looper.getMainLooper()).postDelayed({
            service.setSoloInfo(keyword, businessName, repeatCount)
            service.startPlaceTest()

            val message = if (repeatCount > 1) {
                "✅ 솔로 모드 시작! (${repeatCount}회 반복, 각 10분 텀)\n🛑 강제 중지만 가능"
            } else {
                "✅ 솔로 모드 시작!\n🛑 강제 중지만 가능"
            }
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()

            android.util.Log.d("MainActivity", "✅ 매크로 시작 완료")
        }, 500)
    }

    private fun checkAccessibilityService(): Boolean {
        val service = AutoClickService.instance
        if (service == null) {
            Toast.makeText(this, "접근성 서비스를 먼저 활성화해주세요", Toast.LENGTH_LONG).show()
            openAccessibilitySettings()
            return false
        }
        return true
    }

    private fun checkNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                    100
                )
                return false
            }
        }
        return true
    }

    private fun openAccessibilitySettings() {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "설정을 열 수 없습니다", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) {
            if (grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            ) {
                Toast.makeText(this, "✅ 알림 권한 허용됨", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "⚠️ 알림 권한이 필요합니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQUEST_BATTERY_OPTIMIZATION) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager

                if (powerManager.isIgnoringBatteryOptimizations(packageName)) {
                    Toast.makeText(
                        this,
                        "✅ 배터리 최적화 제외 완료!\n매크로가 안정적으로 실행됩니다",
                        Toast.LENGTH_LONG
                    ).show()

                    android.util.Log.d("MainActivity", "✅ 배터리 최적화 제외 성공")
                } else {
                    Toast.makeText(
                        this,
                        "⚠️ 배터리 최적화 제외가 거부되었습니다\n매크로가 중간에 멈출 수 있습니다",
                        Toast.LENGTH_LONG
                    ).show()

                    android.util.Log.e("MainActivity", "❌ 배터리 최적화 제외 거부됨")
                }
            }
        }
    }
}