package com.example.autoairplanemode

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.firebase.database.FirebaseDatabase

class MainActivity : AppCompatActivity() {

    private lateinit var btnCreateRoom: Button
    private lateinit var btnJoinRoom: Button
    private lateinit var btnSoloMode: Button

    private var currentUserId: String = ""
    private var currentNickname: String = ""

    private var isProcessing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (UserManager.currentUser == null) {
            android.util.Log.d("MainActivity", "로그인 필요 → LoginActivity로 이동")
            val intent = Intent(this, LoginActivity::class.java)
            startActivity(intent)
            finish()
            return
        }

        val user = UserManager.currentUser!!
        currentUserId = user.userId
        currentNickname = user.nickname

        android.util.Log.d("MainActivity", "로그인 사용자: $currentNickname ($currentUserId)")

        setContentView(R.layout.activity_main)

        btnCreateRoom = findViewById(R.id.btnCreateRoom)
        btnJoinRoom = findViewById(R.id.btnJoinRoom)
        btnSoloMode = findViewById(R.id.btnSoloMode)

        btnCreateRoom.setOnClickListener {
            onCreateRoomClick()
        }

        btnJoinRoom.setOnClickListener {
            onJoinRoomClick()
        }

        btnSoloMode.setOnClickListener {
            onSoloModeClick()
        }

        btnSoloMode.setOnLongClickListener {
            testFirebaseConnection()
            true
        }
    }

    private fun onCreateRoomClick() {
        if (!checkAccessibilityService()) return
        if (!checkNotificationPermission()) return

        showCreateRoomDialog()
    }

    private fun showCreateRoomDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_create_room, null)
        val etRoomName = dialogView.findViewById<EditText>(R.id.etRoomName)
        val spinnerMaxParticipants = dialogView.findViewById<Spinner>(R.id.spinnerMaxParticipants)

        etRoomName.setText("${currentNickname}의 방")

        val participantCounts = (5..10).map { "${it}명" }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, participantCounts)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerMaxParticipants.adapter = adapter

        AlertDialog.Builder(this)
            .setTitle("🏠 방 만들기")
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
            .show()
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
                Toast.makeText(this, "✅ 방 생성 완료!\n방 코드: $roomCode", Toast.LENGTH_LONG).show()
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
        // 현재 사용자 정보 확인
        val user = UserManager.currentUser
        if (user == null) {
            Toast.makeText(this, "로그인 정보가 없습니다", Toast.LENGTH_SHORT).show()
            return
        }

        // 키워드가 없으면 경고
        if (user.keywords.isEmpty()) {
            Toast.makeText(this, "등록된 키워드가 없습니다\n회원가입 시 키워드를 등록하세요", Toast.LENGTH_LONG).show()
            return
        }

        val dialogView = layoutInflater.inflate(R.layout.dialog_solo_mode, null)
        val spinnerKeyword = dialogView.findViewById<Spinner>(R.id.spinnerKeyword)
        val etBusinessName = dialogView.findViewById<EditText>(R.id.etBusinessName)
        val btnDecrease = dialogView.findViewById<Button>(R.id.btnDecrease)
        val btnIncrease = dialogView.findViewById<Button>(R.id.btnIncrease)
        val tvRepeatCount = dialogView.findViewById<android.widget.TextView>(R.id.tvRepeatCount)
        val btnStartSolo = dialogView.findViewById<Button>(R.id.btnStartSolo)

        // 키워드 Spinner 설정
        val keywordAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            user.keywords
        )
        keywordAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerKeyword.adapter = keywordAdapter

        // 업체명 자동 기입
        etBusinessName.setText(user.businessName)

        // 반복 횟수 기능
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

        // Dialog 생성
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        // 시작 버튼
        btnStartSolo.setOnClickListener {
            val selectedKeyword = spinnerKeyword.selectedItem?.toString() ?: ""
            val businessNameInput = etBusinessName.text.toString().trim()

            if (selectedKeyword.isEmpty()) {
                Toast.makeText(this, "키워드를 선택하세요", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (businessNameInput.isEmpty()) {
                Toast.makeText(this, "업체명을 입력하세요", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            dialog.dismiss()

            android.util.Log.d("MainActivity", "단독 실행: $selectedKeyword / $businessNameInput (${repeatCount}회)")

            // 매크로 시작
            startSoloMode(selectedKeyword, businessNameInput)
        }

        dialog.show()
    }

    // ✅ 수정: startSoloMode() - FloatingProgressService 추가
    private fun startSoloMode(keyword: String, businessName: String) {
        val service = AutoClickService.instance
        if (service == null) {
            Toast.makeText(this, "서비스를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val serviceIntent = Intent(this, FloatingPauseService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "서비스 시작 실패: ${e.message}", Toast.LENGTH_SHORT).show()
        }

        service.setSearchInfo(keyword, businessName)
        service.startPlaceTest()

        Toast.makeText(this, "✅ 단독 실행 시작!", Toast.LENGTH_LONG).show()
    }

    private fun testFirebaseConnection() {
        android.util.Log.d("MainActivity", "=== Firebase 연결 테스트 시작 ===")

        try {
            val database = FirebaseDatabase.getInstance(
                "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
            )
            android.util.Log.d("MainActivity", "Firebase 인스턴스 가져오기 성공")

            val testRef = database.getReference("test")
            val testData = mapOf(
                "message" to "Hello Firebase!",
                "timestamp" to System.currentTimeMillis()
            )

            android.util.Log.d("MainActivity", "데이터 쓰기 시도: $testData")

            testRef.setValue(testData)
                .addOnSuccessListener {
                    Toast.makeText(this, "✅ Firebase 연결 성공!", Toast.LENGTH_LONG).show()
                    android.util.Log.d("MainActivity", "✅ Firebase 쓰기 성공!")
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "❌ Firebase 연결 실패: ${e.message}", Toast.LENGTH_LONG).show()
                    android.util.Log.e("MainActivity", "❌ Firebase 쓰기 실패: ${e.message}", e)
                }
        } catch (e: Exception) {
            Toast.makeText(this, "❌ Firebase 초기화 실패: ${e.message}", Toast.LENGTH_LONG).show()
            android.util.Log.e("MainActivity", "❌ Firebase 초기화 실패", e)
        }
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
                Toast.makeText(this, "알림 권한 허용됨", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "알림 권한이 필요합니다", Toast.LENGTH_SHORT).show()
            }
        }
    }
}