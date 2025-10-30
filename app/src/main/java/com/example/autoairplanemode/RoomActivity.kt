package com.example.autoairplanemode

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.database.*

class RoomActivity : AppCompatActivity() {

    private lateinit var tvRoomCode: TextView
    private lateinit var tvParticipantCount: TextView
    private lateinit var rvParticipants: RecyclerView
    private lateinit var spinnerKeyword: Spinner
    private lateinit var etBusinessName: EditText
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

    private var maxParticipants: Int = 5

    // 회원 정보
    private var myKeywords: List<String> = emptyList()
    private var selectedKeyword: String = ""
    private var myBusinessName: String = ""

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

        listenToParticipants()
        listenToStartCommand()
        listenToRoomDeletion()

        android.util.Log.d("RoomActivity", "방 입장: $roomCode, 사용자: $nickname, 방장: $isHost")
    }

    private fun initViews() {
        tvRoomCode = findViewById(R.id.tvRoomCode)
        tvParticipantCount = findViewById(R.id.tvParticipantCount)
        rvParticipants = findViewById(R.id.rvParticipants)
        spinnerKeyword = findViewById(R.id.spinnerKeyword)
        etBusinessName = findViewById(R.id.etBusinessName)
        btnReady = findViewById(R.id.btnReady)
        btnStartAll = findViewById(R.id.btnStartAll)
        btnLeave = findViewById(R.id.btnLeave)

        tvRoomCode.text = roomCode

        if (isHost) {
            btnStartAll.visibility = Button.VISIBLE
        }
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

        // 키워드 Spinner 설정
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

        // 업체명 자동 기입
        etBusinessName.setText(myBusinessName)

        etBusinessName.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                saveMyInfo()
            }
        }

        saveMyInfo()
    }

    private fun saveMyInfo() {
        val keyword = selectedKeyword
        val businessName = etBusinessName.text.toString().trim()

        if (keyword.isEmpty() || businessName.isEmpty()) {
            android.util.Log.d("RoomActivity", "정보 저장 스킵 (비어있음)")
            return
        }

        android.util.Log.d("RoomActivity", "내 정보 자동 저장: $keyword / $businessName")

        val updates = mapOf(
            "keyword" to keyword,
            "businessName" to businessName
        )

        participantsRef.child(userId).updateChildren(updates)
            .addOnSuccessListener {
                android.util.Log.d("RoomActivity", "✅ 정보 저장 성공")

                val index = participantsList.indexOfFirst { it.userId == userId }
                if (index != -1) {
                    participantsList[index] = participantsList[index].copy(
                        keyword = keyword,
                        businessName = businessName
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
            val businessName = etBusinessName.text.toString().trim()

            if (keyword.isEmpty() || businessName.isEmpty()) {
                Toast.makeText(this, "키워드와 업체명을 확인해주세요", Toast.LENGTH_SHORT).show()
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
                Toast.makeText(this, "모든 참여자가 키워드/업체명을 입력해야 합니다", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            startAllMacro()
        }

        btnLeave.setOnClickListener {
            showLeaveDialog()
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
                    val userId = map["userId"] as? String ?: ""
                    val nickname = map["nickname"] as? String ?: ""

                    participantsList.removeIf { it.userId == userId }

                    runOnUiThread {
                        participantsAdapter.notifyDataSetChanged()
                        updateParticipantCount()
                    }

                    android.util.Log.d("RoomActivity", "참여자 퇴장: $nickname")
                }
            }

            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) {}

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("RoomActivity", "❌ 참여자 리스너 오류: ${error.message}")
            }
        }

        participantsRef.addChildEventListener(participantsListener!!)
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
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "시작 명령 전송 실패: ${e.message}", Toast.LENGTH_SHORT).show()
                android.util.Log.e("RoomActivity", "❌ 시작 명령 전송 실패: ${e.message}")
            }
    }

    // ✅ 수정: executeStartCommand() - userId 전달
    private fun executeStartCommand(allTargets: List<Map<String, Any>>) {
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

        val targetQueue = allTargets.mapNotNull { target ->
            val userId = target["userId"] as? String ?: return@mapNotNull null
            val keyword = target["keyword"] as? String ?: return@mapNotNull null
            val businessName = target["businessName"] as? String ?: return@mapNotNull null

            Triple(keyword, businessName, userId)
        }

        android.util.Log.d("RoomActivity", "=== 품앗이 큐 생성 완료 ===")
        android.util.Log.d("RoomActivity", "큐 크기: ${targetQueue.size}")

        service.startPumasi(targetQueue, userId)

        Toast.makeText(this, "✅ 품앗이 매크로 시작!\n총 ${targetQueue.size}개 처리", Toast.LENGTH_LONG).show()

        finish()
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
        AlertDialog.Builder(this)
            .setTitle("🚪 방 나가기")
            .setMessage("정말 나가시겠습니까?")
            .setPositiveButton("나가기") { _, _ ->
                leaveRoom()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    // ✅ 수정: leaveRoom() - currentCount 감소 + 빈 방 삭제
    private fun leaveRoom() {
        // 1. 참여자 목록에서 제거
        participantsRef.child(userId).removeValue()
            .addOnSuccessListener {
                android.util.Log.d("RoomActivity", "✅ 참여자 목록에서 제거 완료")

                // 2. currentCount 감소
                roomRef.runTransaction(object : Transaction.Handler {
                    override fun doTransaction(currentData: MutableData): Transaction.Result {
                        val currentCount = currentData.child("currentCount").getValue(Int::class.java) ?: 0
                        val newCount = (currentCount - 1).coerceAtLeast(0)
                        currentData.child("currentCount").value = newCount
                        return Transaction.success(currentData)
                    }

                    override fun onComplete(error: DatabaseError?, committed: Boolean, currentData: DataSnapshot?) {
                        if (committed && currentData != null) {
                            val remainingCount = currentData.child("currentCount").getValue(Int::class.java) ?: 0
                            android.util.Log.d("RoomActivity", "✅ 남은 인원: $remainingCount")

                            // 3. 남은 인원이 0명이면 방 삭제
                            if (remainingCount == 0) {
                                roomRef.removeValue().addOnSuccessListener {
                                    android.util.Log.d("RoomActivity", "✅ 빈 방 삭제 완료: $roomCode")
                                }
                            }
                        }
                    }
                })

                Toast.makeText(this, "방에서 나갔습니다", Toast.LENGTH_SHORT).show()
                finish()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "나가기 실패: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    // ✅ 수정: onDestroy() - 백업 처리
    override fun onDestroy() {
        super.onDestroy()

        // 리스너 제거
        participantsListener?.let {
            participantsRef.removeEventListener(it)
        }

        startCommandListener?.let {
            roomRef.child("startCommand").removeEventListener(it)
        }

        roomDeletionListener?.let {
            roomRef.removeEventListener(it)
        }

        android.util.Log.d("RoomActivity", "액티비티 종료")
    }

    override fun onBackPressed() {
        showLeaveDialog()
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

    class ViewHolder(view: android.view.View) : RecyclerView.ViewHolder(view) {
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
            holder.tvHostIcon.visibility = android.view.View.VISIBLE
            holder.tvHostIcon.text = "👑"
        } else {
            holder.tvHostIcon.visibility = android.view.View.GONE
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