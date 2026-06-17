package com.example.autoairplanemode

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.database.*

/**
 * 🔥 RoomActivity.kt v32.1 FINAL (일시정지 기능 제거)
 * - 방장 위임 기능 (방장 나가면 자동 위임)
 * - 업체명 수정 불가 (표시만)
 * - FloatingPauseService 제거
 */
class RoomActivity : AppCompatActivity() {

    private lateinit var tvRoomCode: TextView
    private lateinit var tvParticipantCount: TextView
    private lateinit var rvParticipants: RecyclerView
    private lateinit var spinnerKeyword: Spinner
    private lateinit var tvBusinessName: TextView  // 🔥 EditText → TextView
    private lateinit var btnReady: Button
    private lateinit var btnStartAll: Button
    private lateinit var btnLeave: Button

    private var roomCode: String = ""
    private var userId: String = ""
    private var nickname: String = ""
    private var isHost: Boolean = false
    private var isReady: Boolean = false

    private lateinit var roomRef: DatabaseReference
    private lateinit var participantsRef: DatabaseReference

    private val participantsList = mutableListOf<Participant>()
    private lateinit var participantsAdapter: ParticipantsAdapter

    private var participantsListener: ChildEventListener? = null
    private var startCommandListener: ValueEventListener? = null
    private var roomDeletionListener: ValueEventListener? = null
    private var hostChangeListener: ValueEventListener? = null  // 🔥 추가

    private var maxParticipants: Int = 5

    private var myKeywords: List<String> = emptyList()
    private var selectedKeyword: String = ""
    private var myBusinessName: String = ""

    private lateinit var onBackPressedCallback: OnBackPressedCallback
    private var hasLeftRoom = false

    private var isPumasiRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_room)

        roomCode = intent.getStringExtra("ROOM_CODE") ?: ""
        userId = intent.getStringExtra("USER_ID") ?: ""
        nickname = intent.getStringExtra("NICKNAME") ?: ""
        isHost = intent.getBooleanExtra("IS_HOST", false)

        if (roomCode.isEmpty() || userId.isEmpty()) {
            Toast.makeText(this, "잘못된 접근입니다", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val database = FirebaseDatabase.getInstance(
            "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
        )
        roomRef = database.getReference("rooms/$roomCode")
        participantsRef = roomRef.child("participants")

        initViews()
        setupRecyclerView()
        loadRoomInfo()
        loadUserInfo()
        setupListeners()
        setupBackPressedHandler()

        listenToParticipants()
        listenToStartCommand()
        listenToRoomDeletion()
        listenToHostChange()  // 🔥 추가

        val pumasiCompleteFilter = IntentFilter("PUMASI_COMPLETE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pumasiCompleteReceiver, pumasiCompleteFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(pumasiCompleteReceiver, pumasiCompleteFilter)
        }

        android.util.Log.d("RoomActivity", "✅ 품앗이 완료 리시버 등록")
        android.util.Log.d("RoomActivity", "방 입장: $roomCode, 사용자: $nickname, 방장: $isHost")
    }

    private val pumasiCompleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            android.util.Log.d("RoomActivity", "========================================")
            android.util.Log.d("RoomActivity", "🎉 품앗이 완료 브로드캐스트 수신!")
            android.util.Log.d("RoomActivity", "========================================")

            runOnUiThread {
                Toast.makeText(
                    this@RoomActivity,
                    "🎉 품앗이 완료!\n잠시 후 자동으로 방에서 나갑니다...",
                    Toast.LENGTH_LONG
                ).show()
            }

            if (!hasLeftRoom) {
                android.util.Log.d("RoomActivity", "🚪 자동 방 나가기 시작...")

                Handler(Looper.getMainLooper()).postDelayed({
                    FirebaseManager.leaveRoom(roomCode, userId) { success, remainingCount ->
                        runOnUiThread {
                            if (success) {
                                hasLeftRoom = true

                                if (remainingCount == 0) {
                                    android.util.Log.d("RoomActivity", "✅ 빈 방 자동 삭제됨: $roomCode")
                                    Toast.makeText(
                                        this@RoomActivity,
                                        "✅ 품앗이 완료! (빈 방 삭제됨)",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    android.util.Log.d("RoomActivity", "✅ 남은 인원: $remainingCount 명")
                                    Toast.makeText(
                                        this@RoomActivity,
                                        "✅ 방에서 나갔습니다",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }

                                Handler(Looper.getMainLooper()).postDelayed({
                                    finish()
                                }, 1000)

                            } else {
                                android.util.Log.e("RoomActivity", "❌ 자동 방 나가기 실패")
                                Toast.makeText(
                                    this@RoomActivity,
                                    "❌ 방 나가기 실패",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }, 2000)

            } else {
                android.util.Log.d("RoomActivity", "⚠️ 이미 방을 나감 (중복 방지)")

                Handler(Looper.getMainLooper()).postDelayed({
                    finish()
                }, 1000)
            }
        }
    }

    private fun initViews() {
        tvRoomCode = findViewById(R.id.tvRoomCode)
        tvParticipantCount = findViewById(R.id.tvParticipantCount)
        rvParticipants = findViewById(R.id.rvParticipants)
        spinnerKeyword = findViewById(R.id.spinnerKeyword)
        tvBusinessName = findViewById(R.id.tvBusinessName)  // 🔥 TextView
        btnReady = findViewById(R.id.btnReady)
        btnStartAll = findViewById(R.id.btnStartAll)
        btnLeave = findViewById(R.id.btnLeave)

        tvRoomCode.visibility = View.GONE

        // 🔥 초기 시작 버튼 표시 여부
        updateStartButtonVisibility()
    }

    private fun setupRecyclerView() {
        participantsAdapter = ParticipantsAdapter(participantsList)
        participantsAdapter.setHasStableIds(true)
        rvParticipants.layoutManager = LinearLayoutManager(this)
        rvParticipants.adapter = participantsAdapter
    }

    private fun loadRoomInfo() {
        roomRef.get().addOnSuccessListener { snapshot ->
            val map = snapshot.value as? Map<*, *>
            if (map != null) {
                maxParticipants = (map["maxParticipants"] as? Long)?.toInt() ?: 5
                updateParticipantCount()

                android.util.Log.d("RoomActivity", "방 최대 인원: $maxParticipants")
            }
        }.addOnFailureListener { e ->
            android.util.Log.e("RoomActivity", "방 정보 로드 실패: ${e.message}")
        }
    }

    private fun loadUserInfo() {
        val user = UserManager.currentUser

        if (user == null) {
            Toast.makeText(this, "사용자 정보를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        myKeywords = user.keywords
        myBusinessName = user.businessName

        android.util.Log.d("RoomActivity", "회원 정보 로드:")
        android.util.Log.d("RoomActivity", "  키워드: $myKeywords")
        android.util.Log.d("RoomActivity", "  업체명: $myBusinessName")

        if (myKeywords.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("⚠️ 키워드 없음")
                .setMessage("회원정보에 키워드가 없습니다.\n회원가입 시 키워드를 등록해주세요.")
                .setPositiveButton("확인") { _, _ ->
                    finish()
                }
                .setCancelable(false)
                .show()
            return
        }

        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, myKeywords)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerKeyword.adapter = adapter

        selectedKeyword = myKeywords[0]

        spinnerKeyword.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                selectedKeyword = myKeywords[position]
                android.util.Log.d("RoomActivity", "키워드 선택: $selectedKeyword")

                saveMyInfo()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // 🔥 업체명 표시만 (수정 불가)
        tvBusinessName.text = myBusinessName

        saveMyInfo()
    }

    private fun saveMyInfo() {
        val keyword = selectedKeyword

        if (keyword.isEmpty()) {
            android.util.Log.d("RoomActivity", "정보 저장 스킵 (키워드 비어있음)")
            return
        }

        android.util.Log.d("RoomActivity", "내 정보 자동 저장: $keyword / $myBusinessName")

        val updates = mapOf(
            "keyword" to keyword,
            "businessName" to myBusinessName  // 🔥 회원정보의 업체명 사용
        )

        participantsRef.child(userId).updateChildren(updates)
            .addOnSuccessListener {
                android.util.Log.d("RoomActivity", "✅ 정보 저장 성공")

                val index = participantsList.indexOfFirst { it.userId == userId }
                if (index != -1) {
                    participantsList[index] = participantsList[index].copy(
                        keyword = keyword,
                        businessName = myBusinessName
                    )
                    runOnUiThread {
                        participantsAdapter.notifyItemChanged(index)
                    }
                }
            }
            .addOnFailureListener { e ->
                android.util.Log.e("RoomActivity", "❌ 정보 저장 실패: ${e.message}")
            }
    }

    private fun setupListeners() {
        btnReady.setOnClickListener {
            val keyword = selectedKeyword

            if (keyword.isEmpty()) {
                Toast.makeText(this, "키워드를 선택해주세요", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            toggleReady()
        }

        btnStartAll.setOnClickListener {
            if (!isHost) {
                Toast.makeText(this, "방장만 시작할 수 있습니다", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val allReady = participantsList.all { it.isReady }

            android.util.Log.d("RoomActivity", "=== 품앗이 시작 버튼 클릭 ===")
            android.util.Log.d("RoomActivity", "모든 참여자 준비: $allReady")

            if (!allReady) {
                Toast.makeText(this, "모든 참여자가 준비되지 않았습니다", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val allHaveInfo = participantsList.all {
                it.keyword.isNotEmpty() && it.businessName.isNotEmpty()
            }

            android.util.Log.d("RoomActivity", "모든 참여자 정보 입력: $allHaveInfo")
            participantsList.forEach { p ->
                android.util.Log.d("RoomActivity", "  - ${p.nickname}: ${p.keyword} / ${p.businessName}")
            }

            if (!allHaveInfo) {
                Toast.makeText(this, "모든 참여자가 키워드를 선택해야 합니다", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            isPumasiRunning = true

            startAllMacro()
        }

        btnLeave.setOnClickListener {
            showLeaveDialog()
        }
    }

    private fun setupBackPressedHandler() {
        onBackPressedCallback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isPumasiRunning) {
                    AlertDialog.Builder(this@RoomActivity)
                        .setTitle("⚠️ 품앗이 실행 중")
                        .setMessage("품앗이가 실행 중입니다.\n정말 나가시겠습니까?\n(매크로는 계속 진행됩니다)")
                        .setPositiveButton("나가기") { _, _ ->
                            showLeaveDialog()
                        }
                        .setNegativeButton("취소", null)
                        .show()
                } else {
                    showLeaveDialog()
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)

        android.util.Log.d("RoomActivity", "✅ 뒤로가기 핸들러 등록 완료")
    }

    // 🔥 방장 변경 감지 리스너
    private fun listenToHostChange() {
        hostChangeListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val currentHostId = snapshot.getValue(String::class.java) ?: ""

                android.util.Log.d("RoomActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                android.util.Log.d("RoomActivity", "🔄 방장 변경 감지")
                android.util.Log.d("RoomActivity", "   - 현재 방장 ID: $currentHostId")
                android.util.Log.d("RoomActivity", "   - 내 ID: $userId")
                android.util.Log.d("RoomActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

                // 내가 방장인지 확인
                val wasHost = isHost
                isHost = (currentHostId == userId)

                if (!wasHost && isHost) {
                    // 방장이 되었을 때
                    runOnUiThread {
                        Toast.makeText(
                            this@RoomActivity,
                            "👑 당신이 새 방장이 되었습니다!",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                updateStartButtonVisibility()
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("RoomActivity", "❌ 방장 변경 리스너 오류: ${error.message}")
            }
        }

        roomRef.child("hostId").addValueEventListener(hostChangeListener!!)
    }

    // 🔥 시작 버튼 표시/숨김
    private fun updateStartButtonVisibility() {
        runOnUiThread {
            btnStartAll.visibility = if (isHost) View.VISIBLE else View.GONE

            android.util.Log.d("RoomActivity", "🎮 시작 버튼 업데이트: ${if (isHost) "표시" else "숨김"}")
        }
    }

    private fun listenToParticipants() {
        android.util.Log.d("RoomActivity", "=== 참여자 리스너 등록 시작 ===")

        participantsListener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                android.util.Log.d("RoomActivity", "=== onChildAdded 호출 ===")

                val map = snapshot.value as? Map<*, *>

                if (map != null) {
                    val participant = Participant(
                        userId = map["userId"] as? String ?: "",
                        nickname = map["nickname"] as? String ?: "",
                        isHost = map["isHost"] as? Boolean ?: false,
                        isReady = map["isReady"] as? Boolean ?: false,
                        keyword = map["keyword"] as? String ?: "",
                        businessName = map["businessName"] as? String ?: "",
                        joinedAt = map["joinedAt"] as? Long ?: 0L
                    )

                    participantsList.add(participant)

                    runOnUiThread {
                        participantsAdapter.notifyDataSetChanged()
                        updateParticipantCount()
                    }

                    android.util.Log.d("RoomActivity", "✅ 참여자 추가: ${participant.nickname}")
                }
            }

            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) {
                android.util.Log.d("RoomActivity", "=== onChildChanged 호출 ===")

                val map = snapshot.value as? Map<*, *>

                if (map != null) {
                    val participant = Participant(
                        userId = map["userId"] as? String ?: "",
                        nickname = map["nickname"] as? String ?: "",
                        isHost = map["isHost"] as? Boolean ?: false,
                        isReady = map["isReady"] as? Boolean ?: false,
                        keyword = map["keyword"] as? String ?: "",
                        businessName = map["businessName"] as? String ?: "",
                        joinedAt = map["joinedAt"] as? Long ?: 0L
                    )

                    val index = participantsList.indexOfFirst { it.userId == participant.userId }

                    if (index != -1) {
                        participantsList[index] = participant

                        runOnUiThread {
                            participantsAdapter.notifyDataSetChanged()
                        }

                        android.util.Log.d("RoomActivity", "✅ 참여자 변경: ${participant.nickname}")
                    }
                }
            }

            override fun onChildRemoved(snapshot: DataSnapshot) {
                val map = snapshot.value as? Map<*, *>

                if (map != null) {
                    val removedUserId = map["userId"] as? String ?: ""
                    val removedNickname = map["nickname"] as? String ?: ""

                    participantsList.removeIf { it.userId == removedUserId }

                    runOnUiThread {
                        participantsAdapter.notifyDataSetChanged()
                        updateParticipantCount()
                    }

                    android.util.Log.d("RoomActivity", "🚪 참여자 퇴장: $removedNickname")

                    // 🔥 방장 위임 체크
                    checkAndTransferHost()
                }
            }

            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("RoomActivity", "❌ 참여자 리스너 오류: ${error.message}")
            }
        }

        participantsRef.addChildEventListener(participantsListener!!)
    }

    // 🔥 방장 위임 체크
    private fun checkAndTransferHost() {
        // ✅ 먼저 참가자 수 확인
        participantsRef.get().addOnSuccessListener { participantsSnapshot ->
            val participantCount = participantsSnapshot.childrenCount.toInt()

            android.util.Log.d("RoomActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            android.util.Log.d("RoomActivity", "🔍 방장 위임 체크")
            android.util.Log.d("RoomActivity", "   - 남은 참가자 수: $participantCount")
            android.util.Log.d("RoomActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

            // ✅ 참가자가 0명이면 방 삭제
            if (participantCount == 0) {
                android.util.Log.d("RoomActivity", "🗑️ 모든 참가자 퇴장 → 방 삭제")

                roomRef.removeValue()
                    .addOnSuccessListener {
                        android.util.Log.d("RoomActivity", "✅ 빈 방 삭제 완료: $roomCode")
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("RoomActivity", "❌ 방 삭제 실패: ${e.message}")
                    }

                return@addOnSuccessListener
            }

            // ✅ 참가자가 있으면 방장 확인
            roomRef.child("hostId").get().addOnSuccessListener { hostSnapshot ->
                val currentHostId = hostSnapshot.getValue(String::class.java) ?: ""

                // 현재 방장이 참가자 목록에 있는지 확인
                val hostExists = participantsList.any { it.userId == currentHostId }

                if (!hostExists && participantsList.isNotEmpty()) {
                    // 🔥 방장 위임: 첫 번째 참가자를 새 방장으로
                    val newHost = participantsList.first()

                    android.util.Log.d("RoomActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                    android.util.Log.d("RoomActivity", "👑 방장 위임 발생!")
                    android.util.Log.d("RoomActivity", "   - 이전 방장: $currentHostId (퇴장)")
                    android.util.Log.d("RoomActivity", "   - 새 방장: ${newHost.nickname} (${newHost.userId})")
                    android.util.Log.d("RoomActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

                    // Firebase에 새 방장 설정
                    roomRef.child("hostId").setValue(newHost.userId)
                        .addOnSuccessListener {
                            // participants에서 isHost 업데이트
                            participantsRef.child(newHost.userId).child("isHost").setValue(true)

                            runOnUiThread {
                                Toast.makeText(
                                    this@RoomActivity,
                                    "🔄 ${newHost.nickname}님이 새 방장이 되었습니다",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                }
            }
        }
    }


    private fun listenToStartCommand() {
        startCommandListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val shouldStart = snapshot.child("shouldStart").getValue(Boolean::class.java) ?: false

                if (shouldStart) {
                    android.util.Log.d("RoomActivity", "=== 품앗이 시작 명령 수신! ===")

                    val allTargets = mutableListOf<Map<String, Any>>()

                    snapshot.child("allTargets").children.forEach { targetSnapshot ->
                        val target = targetSnapshot.value as? Map<*, *>
                        if (target != null) {
                            @Suppress("UNCHECKED_CAST")
                            allTargets.add(target as Map<String, Any>)
                        }
                    }

                    android.util.Log.d("RoomActivity", "타겟 수: ${allTargets.size}")

                    isPumasiRunning = true

                    executeStartCommand(allTargets)

                    roomRef.child("startCommand").removeValue()
                }
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("RoomActivity", "시작 명령 리스너 오류: ${error.message}")
            }
        }

        roomRef.child("startCommand").addValueEventListener(startCommandListener!!)
    }

    private fun listenToRoomDeletion() {
        roomDeletionListener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (!snapshot.exists()) {
                    android.util.Log.d("RoomActivity", "방이 삭제됨")
                    runOnUiThread {
                        Toast.makeText(this@RoomActivity, "방이 삭제되었습니다", Toast.LENGTH_LONG).show()
                        finish()
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("RoomActivity", "방 삭제 감지 오류: ${error.message}")
            }
        }

        roomRef.addValueEventListener(roomDeletionListener!!)
    }

    private fun toggleReady() {
        isReady = !isReady

        android.util.Log.d("RoomActivity", "=== 준비 상태 토글 ===")
        android.util.Log.d("RoomActivity", "isReady: $isReady")

        participantsRef.child(userId).child("isReady").setValue(isReady)
            .addOnSuccessListener {
                android.util.Log.d("RoomActivity", "✅ Firebase 업데이트 성공")

                val index = participantsList.indexOfFirst { it.userId == userId }
                if (index != -1) {
                    participantsList[index] = participantsList[index].copy(isReady = isReady)

                    runOnUiThread {
                        participantsAdapter.notifyItemChanged(index)
                    }
                }

                runOnUiThread {
                    if (isReady) {
                        btnReady.text = "❌ 준비 취소"
                        btnReady.setBackgroundColor(getColor(android.R.color.holo_red_light))
                        Toast.makeText(this, "✅ 준비 완료!", Toast.LENGTH_SHORT).show()
                    } else {
                        btnReady.text = "✅ 준비 완료"
                        btnReady.setBackgroundColor(getColor(android.R.color.holo_green_light))
                        Toast.makeText(this, "⏸️ 준비 취소", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .addOnFailureListener { e ->
                android.util.Log.e("RoomActivity", "❌ 업데이트 실패: ${e.message}")
                Toast.makeText(this, "업데이트 실패", Toast.LENGTH_SHORT).show()
                isReady = !isReady
            }
    }

    private fun startAllMacro() {
        Toast.makeText(this, "🚀 품앗이 매크로 시작!", Toast.LENGTH_LONG).show()

        android.util.Log.d("RoomActivity", "=== 품앗이 시작 명령 전송 ===")

        val allTargets = participantsList.map { participant ->
            mapOf(
                "userId" to participant.userId,
                "nickname" to participant.nickname,
                "keyword" to participant.keyword,
                "businessName" to participant.businessName
            )
        }

        android.util.Log.d("RoomActivity", "타겟 수: ${allTargets.size}")

        val startCommand = mapOf(
            "shouldStart" to true,
            "allTargets" to allTargets,
            "timestamp" to System.currentTimeMillis()
        )

        roomRef.child("startCommand").setValue(startCommand)
            .addOnSuccessListener {
                android.util.Log.d("RoomActivity", "✅ 품앗이 시작 명령 전송 성공")

                Handler(Looper.getMainLooper()).postDelayed({
                    Toast.makeText(
                        this,
                        "✅ 품앗이 시작!\n💓 하트비트 전송 중\n🛑 강제 중지만 가능",
                        Toast.LENGTH_LONG
                    ).show()

                    Handler(Looper.getMainLooper()).postDelayed({
                        moveTaskToBack(true)
                    }, 500)

                }, 1000)
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "시작 명령 전송 실패: ${e.message}", Toast.LENGTH_SHORT).show()
                android.util.Log.e("RoomActivity", "❌ 시작 명령 전송 실패: ${e.message}")
            }
    }

    private fun executeStartCommand(allTargets: List<Map<String, Any>>) {
        val service = AutoClickService.instance
        if (service == null) {
            Toast.makeText(this, "서비스를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            return
        }

        // ❌ FloatingPauseService 시작 코드 완전 제거

        val targetQueue = allTargets.mapNotNull { target ->
            val targetUserId = target["userId"] as? String ?: return@mapNotNull null
            val keyword = target["keyword"] as? String ?: return@mapNotNull null
            val businessName = target["businessName"] as? String ?: return@mapNotNull null

            Triple(keyword, businessName, targetUserId)
        }

        android.util.Log.d("RoomActivity", "=== 품앗이 큐 생성 완료 ===")
        android.util.Log.d("RoomActivity", "큐 크기: ${targetQueue.size}")

        service.startPumasi(targetQueue, userId, roomCode)

        Toast.makeText(
            this,
            "✅ 품앗이 매크로 시작!\n총 ${targetQueue.size}개 처리\n🛑 강제 중지만 가능\n\n🔥 완료 시 자동으로 방에서 나갑니다!",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun updateParticipantCount() {
        val count = participantsList.size
        tvParticipantCount.text = "$count / ${maxParticipants}명"

        if (count >= maxParticipants) {
            tvParticipantCount.setTextColor(getColor(android.R.color.holo_red_dark))
        } else {
            tvParticipantCount.setTextColor(getColor(android.R.color.holo_green_dark))
        }
    }

    private fun showLeaveDialog() {
        val message = if (isPumasiRunning) {
            "⚠️ 품앗이가 실행 중입니다!\n\n나가도 매크로는 계속 진행되며,\n완료 시 자동으로 방에서 나갑니다.\n\n정말 지금 나가시겠습니까?"
        } else {
            "정말 나가시겠습니까?"
        }

        AlertDialog.Builder(this)
            .setTitle("🚪 방 나가기")
            .setMessage(message)
            .setPositiveButton("나가기") { _, _ ->
                leaveRoom()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun leaveRoom() {
        if (hasLeftRoom) {
            android.util.Log.d("RoomActivity", "⚠️ 이미 방을 나갔습니다 (중복 방지)")
            return
        }

        hasLeftRoom = true
        android.util.Log.d("RoomActivity", "🚪 방 나가기 시작")

        FirebaseManager.leaveRoom(roomCode, userId) { success, remainingCount ->
            runOnUiThread {
                if (success) {
                    if (remainingCount == 0) {
                        Toast.makeText(this, "✅ 방에서 나갔습니다 (빈 방 삭제됨)", Toast.LENGTH_SHORT).show()
                        android.util.Log.d("RoomActivity", "✅ 빈 방 삭제됨: $roomCode")
                    } else {
                        Toast.makeText(this, "✅ 방에서 나갔습니다", Toast.LENGTH_SHORT).show()
                        android.util.Log.d("RoomActivity", "✅ 남은 인원: $remainingCount")
                    }
                    finish()
                } else {
                    Toast.makeText(this, "❌ 나가기 실패", Toast.LENGTH_SHORT).show()
                    hasLeftRoom = false
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        try {
            unregisterReceiver(pumasiCompleteReceiver)
            android.util.Log.d("RoomActivity", "✅ 품앗이 완료 리시버 해제")
        } catch (e: Exception) {
            android.util.Log.e("RoomActivity", "리시버 해제 실패: ${e.message}")
        }

        if (::onBackPressedCallback.isInitialized) {
            onBackPressedCallback.remove()
            android.util.Log.d("RoomActivity", "✅ 뒤로가기 콜백 제거")
        }

        participantsListener?.let {
            participantsRef.removeEventListener(it)
            android.util.Log.d("RoomActivity", "✅ 참여자 리스너 제거")
        }

        startCommandListener?.let {
            roomRef.child("startCommand").removeEventListener(it)
            android.util.Log.d("RoomActivity", "✅ 시작 명령 리스너 제거")
        }

        roomDeletionListener?.let {
            roomRef.removeEventListener(it)
            android.util.Log.d("RoomActivity", "✅ 방 삭제 리스너 제거")
        }

        // 🔥 방장 변경 리스너 제거
        hostChangeListener?.let {
            roomRef.child("hostId").removeEventListener(it)
            android.util.Log.d("RoomActivity", "✅ 방장 변경 리스너 제거")
        }

        if (!hasLeftRoom && !isFinishing) {
            android.util.Log.d("RoomActivity", "⚠️ 비정상 종료 감지, 백업 퇴장 처리")

            // ✅ 먼저 내 참가자 정보 삭제
            participantsRef.child(userId).removeValue()
                .addOnSuccessListener {
                    android.util.Log.d("RoomActivity", "✅ 백업: 참가자 정보 삭제 완료")

                    // ✅ 남은 참가자 수 확인
                    participantsRef.get().addOnSuccessListener { snapshot ->
                        val remainingCount = snapshot.childrenCount.toInt()

                        android.util.Log.d("RoomActivity", "🔍 백업: 남은 참가자 수 = $remainingCount")

                        // ✅ 0명이면 방 삭제
                        if (remainingCount == 0) {
                            android.util.Log.d("RoomActivity", "🗑️ 백업: 빈 방 삭제 $roomCode")

                            roomRef.removeValue()
                                .addOnSuccessListener {
                                    android.util.Log.d("RoomActivity", "✅ 백업: 방 삭제 완료")
                                }
                                .addOnFailureListener { e ->
                                    android.util.Log.e("RoomActivity", "❌ 백업: 방 삭제 실패: ${e.message}")
                                }
                        } else {
                            // ✅ currentCount만 업데이트
                            roomRef.child("currentCount").setValue(remainingCount)
                                .addOnSuccessListener {
                                    android.util.Log.d("RoomActivity", "✅ 백업: currentCount 업데이트 완료 ($remainingCount)")
                                }
                        }
                    }
                }
        }

        android.util.Log.d("RoomActivity", "액티비티 종료")
    }
}

// ========== Data Classes ==========

data class Participant(
    val userId: String = "",
    val nickname: String = "",
    val isHost: Boolean = false,
    val isReady: Boolean = false,
    val keyword: String = "",
    val businessName: String = "",
    val joinedAt: Long = 0
)

data class StartCommand(
    val shouldStart: Boolean = false,
    val keyword: String = "",
    val businessName: String = "",
    val timestamp: Long = 0
)

// ========== RecyclerView Adapter ==========

class ParticipantsAdapter(
    private val participants: List<Participant>
) : RecyclerView.Adapter<ParticipantsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvHostIcon: TextView = view.findViewById(R.id.tvHostIcon)
        val tvNickname: TextView = view.findViewById(R.id.tvNickname)
        val tvStatus: TextView = view.findViewById(R.id.tvStatus)
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
        val view = android.view.LayoutInflater.from(parent.context)
            .inflate(R.layout.item_participant, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val participant = participants[position]

        holder.tvNickname.text = participant.nickname

        if (participant.isHost) {
            holder.tvHostIcon.visibility = View.VISIBLE
            holder.tvHostIcon.text = "👑"
        } else {
            holder.tvHostIcon.visibility = View.GONE
        }

        holder.tvStatus.post {
            if (participant.isReady) {
                holder.tvStatus.text = "준비 완료"
                holder.tvStatus.setTextColor(
                    holder.itemView.context.getColor(android.R.color.holo_green_dark)
                )
                holder.tvStatus.setBackgroundResource(R.drawable.bg_status_ready)
            } else {
                holder.tvStatus.text = "대기 중"
                holder.tvStatus.setTextColor(
                    holder.itemView.context.getColor(android.R.color.holo_orange_dark)
                )
                holder.tvStatus.setBackgroundResource(R.drawable.bg_status_badge)
            }
        }
    }

    override fun getItemCount() = participants.size

    override fun getItemId(position: Int): Long {
        return participants[position].userId.hashCode().toLong()
    }
}