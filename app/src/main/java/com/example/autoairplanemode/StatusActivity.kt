package com.example.autoairplanemode

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.database.*

class StatusActivity : AppCompatActivity() {

    private lateinit var tvTitle: TextView
    private lateinit var tvCountdown: TextView
    private lateinit var progressCountdown: ProgressBar
    private lateinit var rvPumasiStatus: RecyclerView
    private lateinit var btnStopAndReturn: Button

    private lateinit var pumasiStatusAdapter: PumasiStatusAdapter
    private val pumasiStatusList = mutableListOf<PumasiStatus>()

    private var roomCode: String = ""
    private var userId: String = ""
    private var currentRound: Int = 1

    private var countDownTimer: CountDownTimer? = null
    private var pumasiStatusListener: ValueEventListener? = null

    private var isCountdownCancelled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_status)

        roomCode = intent.getStringExtra("ROOM_CODE") ?: ""
        userId = intent.getStringExtra("USER_ID") ?: ""
        currentRound = intent.getIntExtra("CURRENT_ROUND", 1)

        // 🔥 백그라운드 플래그 확인
        val startInBackground = intent.getBooleanExtra("START_IN_BACKGROUND", false)

        if (roomCode.isEmpty() || userId.isEmpty()) {
            Toast.makeText(this, "잘못된 접근입니다", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        initViews()
        setupRecyclerView()
        listenToPumasiStatus()
        startCountdown()

        // 품앗이 완료 브로드캐스트 수신 등록
        val pumasiCompleteFilter = IntentFilter("PUMASI_COMPLETE")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(pumasiCompleteReceiver, pumasiCompleteFilter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(pumasiCompleteReceiver, pumasiCompleteFilter)
        }

        android.util.Log.d("StatusActivity", "========================================")
        android.util.Log.d("StatusActivity", "✅ StatusActivity 시작")
        android.util.Log.d("StatusActivity", "현재 라운드: $currentRound")
        android.util.Log.d("StatusActivity", "백그라운드 모드: $startInBackground")
        android.util.Log.d("StatusActivity", "========================================")

        // 🔥 백그라운드 모드면 즉시 홈으로!
        if (startInBackground) {
            android.util.Log.d("StatusActivity", "🏠 백그라운드 모드 - 홈으로 이동")

            Handler(Looper.getMainLooper()).postDelayed({
                moveTaskToBack(true)

                Toast.makeText(
                    this,
                    "✅ 매크로가 백그라운드에서 진행됩니다\n현황판은 알림에서 확인 가능",
                    Toast.LENGTH_LONG
                ).show()
            }, 500)
        }
    }

    private fun initViews() {
        tvTitle = findViewById(R.id.tvStatusTitle)
        tvCountdown = findViewById(R.id.tvCountdown)
        progressCountdown = findViewById(R.id.progressCountdown)
        rvPumasiStatus = findViewById(R.id.rvPumasiStatus)
        btnStopAndReturn = findViewById(R.id.btnStopAndReturn)

        tvTitle.text = "🎉 ${currentRound}차 품앗이 완료!"

        btnStopAndReturn.setOnClickListener {
            showStopDialog()
        }
    }

    private fun setupRecyclerView() {
        pumasiStatusAdapter = PumasiStatusAdapter(pumasiStatusList)
        rvPumasiStatus.layoutManager = LinearLayoutManager(this)
        rvPumasiStatus.adapter = pumasiStatusAdapter
    }

    private fun listenToPumasiStatus() {
        pumasiStatusListener = FirebaseManager.listenToPumasiStatus(roomCode) { statusMap ->
            runOnUiThread {
                updatePumasiStatusUI(statusMap)
                checkAllCompleted(statusMap)
            }
        }
    }

    private fun updatePumasiStatusUI(statusMap: Map<String, Map<String, Any>>) {
        val statusList = mutableListOf<PumasiStatus>()

        val participantsRef = FirebaseManager.database.getReference("rooms")
            .child(roomCode)
            .child("participants")

        participantsRef.get().addOnSuccessListener { snapshot ->
            val participants = mutableListOf<Participant>()

            for (childSnapshot in snapshot.children) {
                val map = childSnapshot.value as? Map<*, *>
                if (map != null) {
                    participants.add(Participant(
                        userId = map["userId"] as? String ?: "",
                        nickname = map["nickname"] as? String ?: "",
                        isHost = map["isHost"] as? Boolean ?: false,
                        isReady = map["isReady"] as? Boolean ?: false,
                        keyword = map["keyword"] as? String ?: "",
                        businessName = map["businessName"] as? String ?: "",
                        joinedAt = map["joinedAt"] as? Long ?: 0L
                    ))
                }
            }

            participants.forEach { participant ->
                val status = statusMap[participant.userId]

                if (status != null) {
                    val currentTarget = (status["currentTarget"] as? Long)?.toInt() ?: 0
                    val totalTargets = (status["totalTargets"] as? Long)?.toInt() ?: 0
                    val lastUpdate = (status["lastUpdate"] as? Long) ?: 0L
                    val statusText = status["status"] as? String ?: "idle"
                    val currentBusiness = status["currentBusinessName"] as? String ?: ""

                    val progress = if (totalTargets > 0) {
                        (currentTarget * 100 / totalTargets)
                    } else {
                        0
                    }

                    val timeSinceUpdate = System.currentTimeMillis() - lastUpdate
                    val updateText = when {
                        timeSinceUpdate < 5000 -> "방금 전"
                        timeSinceUpdate < 60000 -> "${timeSinceUpdate / 1000}초 전"
                        else -> "${timeSinceUpdate / 60000}분 전"
                    }

                    statusList.add(PumasiStatus(
                        userId = participant.userId,
                        nickname = participant.nickname,
                        status = statusText,
                        currentTarget = currentTarget,
                        totalTargets = totalTargets,
                        progress = progress,
                        lastUpdate = updateText,
                        currentBusinessName = currentBusiness,
                        isMyself = participant.userId == userId
                    ))
                }
            }

            runOnUiThread {
                pumasiStatusAdapter.updateStatus(statusList)
            }
        }
    }

    private fun checkAllCompleted(statusMap: Map<String, Map<String, Any>>) {
        val allCompleted = statusMap.values.all {
            (it["status"] as? String) == "completed"
        }

        if (allCompleted && !isCountdownCancelled) {
            android.util.Log.d("StatusActivity", "========================================")
            android.util.Log.d("StatusActivity", "🎉 모든 참여자 ${currentRound}차 완료!")
            android.util.Log.d("StatusActivity", "5초 후 ${currentRound + 1}차 시작...")
            android.util.Log.d("StatusActivity", "========================================")

            // ✅ 방 삭제 체크 (추가!)
            // 카운트다운이 끝나면 방이 자동으로 삭제되므로 여기서는 체크만
        }
    }

    private fun startCountdown() {
        progressCountdown.max = 5
        progressCountdown.progress = 5

        countDownTimer = object : CountDownTimer(5000, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt() + 1

                tvCountdown.text = "⏱️ ${secondsRemaining}초 후 ${currentRound + 1}차 품앗이 자동 시작..."
                progressCountdown.progress = secondsRemaining

                android.util.Log.d("StatusActivity", "⏱️ 카운트다운: ${secondsRemaining}초")
            }

            override fun onFinish() {
                if (!isCountdownCancelled) {
                    android.util.Log.d("StatusActivity", "========================================")
                    android.util.Log.d("StatusActivity", "⏰ 카운트다운 완료!")
                    android.util.Log.d("StatusActivity", "${currentRound + 1}차 품앗이 자동 시작!")
                    android.util.Log.d("StatusActivity", "========================================")

                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            this@StatusActivity,
                            "🚀 ${currentRound + 1}차 품앗이 시작!",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    resetAllPumasiStatus()

                    Handler(Looper.getMainLooper()).postDelayed({
                        autoStartNextPumasi()
                    }, 1000)
                }
            }
        }.start()
    }

    private fun resetAllPumasiStatus() {
        val participantsRef = FirebaseManager.database.getReference("rooms")
            .child(roomCode)
            .child("participants")

        participantsRef.get().addOnSuccessListener { snapshot ->
            for (childSnapshot in snapshot.children) {
                val userId = childSnapshot.key ?: continue

                val statusRef = FirebaseManager.database.getReference("rooms")
                    .child(roomCode)
                    .child("pumasiStatus")
                    .child(userId)

                val resetData = mapOf(
                    "status" to "idle",
                    "currentTarget" to 0,
                    "totalTargets" to 0,
                    "lastUpdate" to System.currentTimeMillis(),
                    "currentBusinessName" to ""
                )

                statusRef.updateChildren(resetData)
            }

            android.util.Log.d("StatusActivity", "✅ 모든 참여자 상태 초기화 완료")
        }
    }

    private fun autoStartNextPumasi() {
        val participantsRef = FirebaseManager.database.getReference("rooms")
            .child(roomCode)
            .child("participants")

        participantsRef.get().addOnSuccessListener { snapshot ->
            val allTargets = mutableListOf<Map<String, Any>>()

            for (childSnapshot in snapshot.children) {
                val map = childSnapshot.value as? Map<*, *>
                if (map != null) {
                    allTargets.add(mapOf(
                        "userId" to (map["userId"] as? String ?: ""),
                        "nickname" to (map["nickname"] as? String ?: ""),
                        "keyword" to (map["keyword"] as? String ?: ""),
                        "businessName" to (map["businessName"] as? String ?: "")
                    ))
                }
            }

            if (allTargets.isNotEmpty()) {
                val roomRef = FirebaseManager.database.getReference("rooms").child(roomCode)

                val startCommand = mapOf(
                    "shouldStart" to true,
                    "allTargets" to allTargets,
                    "timestamp" to System.currentTimeMillis()
                )

                roomRef.child("startCommand").setValue(startCommand)
                    .addOnSuccessListener {
                        android.util.Log.d("StatusActivity", "✅ ${currentRound + 1}차 품앗이 시작 명령 전송 성공")

                        currentRound++

                        Handler(Looper.getMainLooper()).postDelayed({
                            val intent = Intent(this, StatusActivity::class.java)
                            intent.putExtra("ROOM_CODE", roomCode)
                            intent.putExtra("USER_ID", userId)
                            intent.putExtra("CURRENT_ROUND", currentRound)
                            // 🔥 백그라운드 플래그 유지
                            intent.putExtra("START_IN_BACKGROUND", true)
                            startActivity(intent)
                            finish()
                        }, 2000)
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("StatusActivity", "❌ 시작 명령 전송 실패: ${e.message}")

                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(this, "❌ 시작 실패: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
            }
        }
    }

    private val pumasiCompleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            android.util.Log.d("StatusActivity", "========================================")
            android.util.Log.d("StatusActivity", "🎉 ${currentRound}차 품앗이 완료 브로드캐스트 수신!")
            android.util.Log.d("StatusActivity", "========================================")
        }
    }

    private fun showStopDialog() {
        isCountdownCancelled = true
        countDownTimer?.cancel()

        AlertDialog.Builder(this)
            .setTitle("⏹️ 품앗이 중지")
            .setMessage("품앗이를 중지하고 방을 삭제하시겠습니까?\n\n현재: ${currentRound}차 완료")
            .setPositiveButton("중지하고 삭제") { _, _ ->
                android.util.Log.d("StatusActivity", "🛑 사용자가 품앗이 중지 (${currentRound}차)")

                // ✅ 매크로 강제 중지 (방 삭제 포함)
                val service = AutoClickService.instance
                if (service != null) {
                    android.util.Log.d("StatusActivity", "🛑 AutoClickService.forceStop() 호출")
                    service.forceStop()
                } else {
                    android.util.Log.e("StatusActivity", "⚠️ AutoClickService null")
                }

                // ✅ 방 삭제
                deleteRoomAndFinish()
            }
            .setNegativeButton("취소") { _, _ ->
                isCountdownCancelled = false
                val remainingTime = progressCountdown.progress * 1000L
                restartCountdown(remainingTime)
            }
            .show()
    }

    private fun deleteRoomAndFinish() {
        if (roomCode.isEmpty()) {
            finish()
            return
        }

        android.util.Log.d("StatusActivity", "🗑️ 품앗이 방 삭제 시도: $roomCode")

        val roomRef = FirebaseDatabase.getInstance()
            .getReference("rooms")
            .child(roomCode)

        roomRef.removeValue()
            .addOnSuccessListener {
                android.util.Log.d("StatusActivity", "✅ 품앗이 방 삭제 완료: $roomCode")

                runOnUiThread {
                    Toast.makeText(
                        this,
                        "✅ 품앗이 중지됨 (총 ${currentRound}차 완료)\n방이 삭제되었습니다",
                        Toast.LENGTH_LONG
                    ).show()

                    finish()
                }
            }
            .addOnFailureListener { e ->
                android.util.Log.e("StatusActivity", "❌ 방 삭제 실패: ${e.message}")

                runOnUiThread {
                    Toast.makeText(
                        this,
                        "⚠️ 방 삭제 실패\n품앗이는 중지되었습니다",
                        Toast.LENGTH_SHORT
                    ).show()

                    finish()
                }
            }
    }

    private fun restartCountdown(millisRemaining: Long) {
        progressCountdown.progress = (millisRemaining / 1000).toInt()

        countDownTimer = object : CountDownTimer(millisRemaining, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt() + 1

                tvCountdown.text = "⏱️ ${secondsRemaining}초 후 ${currentRound + 1}차 품앗이 자동 시작..."
                progressCountdown.progress = secondsRemaining
            }

            override fun onFinish() {
                if (!isCountdownCancelled) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            this@StatusActivity,
                            "🚀 ${currentRound + 1}차 품앗이 시작!",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    resetAllPumasiStatus()

                    Handler(Looper.getMainLooper()).postDelayed({
                        autoStartNextPumasi()
                    }, 1000)
                }
            }
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()

        countDownTimer?.cancel()

        try {
            unregisterReceiver(pumasiCompleteReceiver)
            android.util.Log.d("StatusActivity", "✅ 품앗이 완료 리시버 해제")
        } catch (e: Exception) {
            android.util.Log.e("StatusActivity", "리시버 해제 실패: ${e.message}")
        }

        pumasiStatusListener?.let {
            FirebaseManager.database.getReference("rooms")
                .child(roomCode)
                .child("pumasiStatus")
                .removeEventListener(it)
            android.util.Log.d("StatusActivity", "✅ 품앗이 현황 리스너 제거")
        }

        android.util.Log.d("StatusActivity", "StatusActivity 종료")
    }
}