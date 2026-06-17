package com.example.autoairplanemode

import com.google.firebase.database.*

object FirebaseManager {
    private const val DATABASE_URL = "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
    val database: FirebaseDatabase = FirebaseDatabase.getInstance(DATABASE_URL)

    // ========== 방 삭제 ==========
    fun deleteRoom(roomCode: String, onComplete: (Boolean) -> Unit) {
        val roomRef = database.getReference("rooms").child(roomCode)

        roomRef.removeValue().addOnCompleteListener { task ->
            if (task.isSuccessful) {
                android.util.Log.d("FirebaseManager", "✅ 방 삭제 완료: $roomCode")
                onComplete(true)
            } else {
                android.util.Log.e("FirebaseManager", "❌ 방 삭제 실패: ${task.exception?.message}")
                onComplete(false)
            }
        }
    }

    // ========== 참여자 퇴장 (currentCount 감소 + 빈 방 삭제) ==========
    fun leaveRoom(roomCode: String, userId: String, onComplete: (Boolean, Int) -> Unit) {
        val roomRef = database.getReference("rooms").child(roomCode)

        // 1. 참여자 목록에서 제거
        roomRef.child("participants").child(userId).removeValue()

        // 2. currentCount 감소 + 빈 방 삭제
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
                    android.util.Log.d("FirebaseManager", "✅ 퇴장 완료. 남은 인원: $remainingCount")

                    // 🔥 빈 방 자동 삭제
                    if (remainingCount == 0) {
                        android.util.Log.d("FirebaseManager", "🗑️ 빈 방 감지, 삭제 시작: $roomCode")
                        roomRef.removeValue()
                            .addOnSuccessListener {
                                android.util.Log.d("FirebaseManager", "✅ 빈 방 삭제 완료: $roomCode")
                            }
                            .addOnFailureListener { e ->
                                android.util.Log.e("FirebaseManager", "❌ 빈 방 삭제 실패: ${e.message}")
                            }
                    }

                    onComplete(true, remainingCount)
                } else {
                    android.util.Log.e("FirebaseManager", "❌ 퇴장 실패: ${error?.message}")
                    onComplete(false, -1)
                }
            }
        })
    }

    // ========== 방 생성 ==========
    fun createRoom(roomName: String, hostId: String, hostName: String, maxParticipants: Int, onComplete: (String?) -> Unit) {
        val roomCode = generateRoomCode()
        val roomRef = database.getReference("rooms").child(roomCode)

        val roomData = mapOf(
            "roomCode" to roomCode,
            "roomName" to roomName,
            "hostId" to hostId,
            "hostName" to hostName,
            "maxParticipants" to maxParticipants,
            "currentCount" to 1,
            "createdAt" to System.currentTimeMillis()
        )

        val hostParticipant = mapOf(
            "userId" to hostId,
            "nickname" to hostName,
            "isHost" to true,
            "isReady" to false,
            "keyword" to "",
            "businessName" to "",
            "joinedAt" to System.currentTimeMillis(),
            "macroStatus" to "idle",
            "lastHeartbeat" to 0L
        )

        roomRef.setValue(roomData).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                roomRef.child("participants").child(hostId).setValue(hostParticipant)
                    .addOnCompleteListener { participantTask ->
                        if (participantTask.isSuccessful) {
                            onComplete(roomCode)
                        } else {
                            onComplete(null)
                        }
                    }
            } else {
                onComplete(null)
            }
        }
    }

    // ========== 방 참여 ==========
    fun joinRoom(roomCode: String, userId: String, nickname: String, onComplete: (Boolean, String) -> Unit) {
        val roomRef = database.getReference("rooms").child(roomCode)

        roomRef.get().addOnSuccessListener { snapshot ->
            if (!snapshot.exists()) {
                onComplete(false, "방을 찾을 수 없습니다")
                return@addOnSuccessListener
            }

            val currentCount = snapshot.child("currentCount").getValue(Int::class.java) ?: 0
            val maxParticipants = snapshot.child("maxParticipants").getValue(Int::class.java) ?: 0

            if (currentCount >= maxParticipants) {
                onComplete(false, "방이 가득 찼습니다")
                return@addOnSuccessListener
            }

            val participant = mapOf(
                "userId" to userId,
                "nickname" to nickname,
                "isHost" to false,
                "isReady" to false,
                "keyword" to "",
                "businessName" to "",
                "joinedAt" to System.currentTimeMillis(),
                "macroStatus" to "idle",
                "lastHeartbeat" to 0L
            )

            roomRef.child("participants").child(userId).setValue(participant)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        roomRef.child("currentCount").setValue(currentCount + 1)
                        onComplete(true, "입장 성공")
                    } else {
                        onComplete(false, "입장 실패")
                    }
                }
        }.addOnFailureListener {
            onComplete(false, "네트워크 오류")
        }
    }

    // ========== 참여자 정보 업데이트 ==========
    fun updateParticipantInfo(
        roomCode: String,
        userId: String,
        keyword: String,
        businessName: String,
        onComplete: (Boolean) -> Unit
    ) {
        val participantRef = database.getReference("rooms")
            .child(roomCode)
            .child("participants")
            .child(userId)

        val updates = mapOf(
            "keyword" to keyword,
            "businessName" to businessName
        )

        participantRef.updateChildren(updates).addOnCompleteListener { task ->
            onComplete(task.isSuccessful)
        }
    }

    // ========== 준비 상태 변경 ==========
    fun setReady(roomCode: String, userId: String, isReady: Boolean, onComplete: (Boolean) -> Unit) {
        val participantRef = database.getReference("rooms")
            .child(roomCode)
            .child("participants")
            .child(userId)

        participantRef.child("isReady").setValue(isReady).addOnCompleteListener { task ->
            onComplete(task.isSuccessful)
        }
    }

    // ========== 참여자 목록 실시간 리스너 ==========
    fun listenToParticipants(
        roomCode: String,
        onUpdate: (List<Map<String, Any>>) -> Unit
    ): ValueEventListener {
        val participantsRef = database.getReference("rooms")
            .child(roomCode)
            .child("participants")

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val participants = mutableListOf<Map<String, Any>>()
                for (childSnapshot in snapshot.children) {
                    val participant = childSnapshot.value as? Map<String, Any>
                    if (participant != null) {
                        participants.add(participant)
                    }
                }
                onUpdate(participants)
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("FirebaseManager", "참여자 리스너 오류: ${error.message}")
            }
        }

        participantsRef.addValueEventListener(listener)
        return listener
    }

    // ========== 방 정보 실시간 리스너 ==========
    fun listenToRoomInfo(
        roomCode: String,
        onUpdate: (Map<String, Any>?) -> Unit
    ): ValueEventListener {
        val roomRef = database.getReference("rooms").child(roomCode)

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val roomInfo = snapshot.value as? Map<String, Any>
                onUpdate(roomInfo)
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("FirebaseManager", "방 정보 리스너 오류: ${error.message}")
            }
        }

        roomRef.addValueEventListener(listener)
        return listener
    }

    // ========== 품앗이 시작 명령 ==========
    fun startPumasi(roomCode: String, allTargets: List<Map<String, String>>, onComplete: (Boolean) -> Unit) {
        val startCommandRef = database.getReference("rooms")
            .child(roomCode)
            .child("startCommand")

        val commandData = mapOf(
            "shouldStart" to true,
            "timestamp" to System.currentTimeMillis(),
            "allTargets" to allTargets
        )

        startCommandRef.setValue(commandData).addOnCompleteListener { task ->
            onComplete(task.isSuccessful)
        }
    }

    // ========== 품앗이 시작 명령 리스너 ==========
    fun listenToStartCommand(
        roomCode: String,
        onStart: (List<Map<String, String>>) -> Unit
    ): ValueEventListener {
        val startCommandRef = database.getReference("rooms")
            .child(roomCode)
            .child("startCommand")

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val shouldStart = snapshot.child("shouldStart").getValue(Boolean::class.java) ?: false
                if (shouldStart) {
                    val allTargets = mutableListOf<Map<String, String>>()
                    val targetsSnapshot = snapshot.child("allTargets")

                    for (targetSnapshot in targetsSnapshot.children) {
                        val target = mutableMapOf<String, String>()
                        target["userId"] = targetSnapshot.child("userId").getValue(String::class.java) ?: ""
                        target["nickname"] = targetSnapshot.child("nickname").getValue(String::class.java) ?: ""
                        target["keyword"] = targetSnapshot.child("keyword").getValue(String::class.java) ?: ""
                        target["businessName"] = targetSnapshot.child("businessName").getValue(String::class.java) ?: ""
                        allTargets.add(target)
                    }

                    if (allTargets.isNotEmpty()) {
                        onStart(allTargets)
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("FirebaseManager", "시작 명령 리스너 오류: ${error.message}")
            }
        }

        startCommandRef.addValueEventListener(listener)
        return listener
    }

    // ========== 방 목록 실시간 리스너 ==========
    fun listenToRoomsList(onUpdate: (List<Map<String, Any>>) -> Unit): ValueEventListener {
        val roomsRef = database.getReference("rooms")

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val rooms = mutableListOf<Map<String, Any>>()
                for (childSnapshot in snapshot.children) {
                    val room = childSnapshot.value as? Map<String, Any>
                    if (room != null) {
                        rooms.add(room)
                    }
                }
                onUpdate(rooms)
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("FirebaseManager", "방 목록 리스너 오류: ${error.message}")
            }
        }

        roomsRef.addValueEventListener(listener)
        return listener
    }

    // ========== 방 코드 생성 ==========
    private fun generateRoomCode(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        return (1..5).map { chars.random() }.joinToString("")
    }

    // ========== 하트비트 시스템 ==========
    fun updateHeartbeat(roomCode: String, userId: String) {
        val heartbeatRef = database.getReference("rooms")
            .child(roomCode)
            .child("participants")
            .child(userId)

        val updates = mapOf(
            "macroStatus" to "running",
            "lastHeartbeat" to System.currentTimeMillis()
        )

        heartbeatRef.updateChildren(updates)
            .addOnSuccessListener {
                android.util.Log.d("FirebaseManager", "💓 하트비트 갱신: $userId")
            }
            .addOnFailureListener { e ->
                android.util.Log.e("FirebaseManager", "❌ 하트비트 갱신 실패: ${e.message}")
            }
    }

    fun updateMacroStatus(
        roomCode: String,
        userId: String,
        status: String,
        currentTarget: Int = 0,
        totalTargets: Int = 0,
        currentBusinessName: String = ""
    ) {
        val statusRef = database.getReference("rooms")
            .child(roomCode)
            .child("pumasiStatus")
            .child(userId)

        val statusData = mapOf(
            "status" to status,
            "currentTarget" to currentTarget,
            "totalTargets" to totalTargets,
            "currentBusinessName" to currentBusinessName,
            "lastUpdate" to System.currentTimeMillis()
        )

        statusRef.setValue(statusData)
            .addOnSuccessListener {
                android.util.Log.d("FirebaseManager", "✅ 매크로 상태 업데이트: $userId - $status (타겟: $currentTarget/$totalTargets)")
            }
            .addOnFailureListener { e ->
                android.util.Log.e("FirebaseManager", "❌ 상태 업데이트 실패: ${e.message}")
            }
    }

    fun listenToPumasiStatus(
        roomCode: String,
        onUpdate: (Map<String, Map<String, Any>>) -> Unit
    ): ValueEventListener {
        val statusRef = database.getReference("rooms")
            .child(roomCode)
            .child("pumasiStatus")

        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val statusMap = mutableMapOf<String, Map<String, Any>>()

                for (userSnapshot in snapshot.children) {
                    val userId = userSnapshot.key ?: continue
                    val status = userSnapshot.value as? Map<String, Any> ?: continue
                    statusMap[userId] = status
                }

                android.util.Log.d("FirebaseManager", "📊 품앗이 상태 업데이트: ${statusMap.size}명")
                onUpdate(statusMap)
            }

            override fun onCancelled(error: DatabaseError) {
                android.util.Log.e("FirebaseManager", "품앗이 상태 리스너 오류: ${error.message}")
            }
        }

        statusRef.addValueEventListener(listener)
        return listener
    }

    fun checkDisconnectedUsers(
        roomCode: String,
        onDisconnected: (List<String>) -> Unit
    ) {
        val participantsRef = database.getReference("rooms")
            .child(roomCode)
            .child("participants")

        participantsRef.get().addOnSuccessListener { snapshot ->
            val disconnectedUsers = mutableListOf<String>()
            val currentTime = System.currentTimeMillis()
            val threshold = 30 * 1000L

            android.util.Log.d("FirebaseManager", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            android.util.Log.d("FirebaseManager", "🔍 이탈 체크 시작 (기준: 30초)")
            android.util.Log.d("FirebaseManager", "현재 시각: $currentTime")
            android.util.Log.d("FirebaseManager", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

            for (userSnapshot in snapshot.children) {
                val userId = userSnapshot.key ?: continue
                val lastHeartbeat = userSnapshot.child("lastHeartbeat").getValue(Long::class.java) ?: 0L
                val macroStatus = userSnapshot.child("macroStatus").getValue(String::class.java) ?: "idle"

                val timeSinceHeartbeat = currentTime - lastHeartbeat

                android.util.Log.d("FirebaseManager", "사용자: $userId")
                android.util.Log.d("FirebaseManager", "  - 상태: $macroStatus")
                android.util.Log.d("FirebaseManager", "  - 마지막 하트비트: ${timeSinceHeartbeat}ms 전")

                if (macroStatus == "running" && timeSinceHeartbeat > threshold) {
                    disconnectedUsers.add(userId)

                    android.util.Log.e("FirebaseManager", "========================================")
                    android.util.Log.e("FirebaseManager", "⚠️⚠️⚠️ 이탈 사용자 감지!")
                    android.util.Log.e("FirebaseManager", "userId: $userId")
                    android.util.Log.e("FirebaseManager", "마지막 하트비트: ${timeSinceHeartbeat / 1000}초 전")
                    android.util.Log.e("FirebaseManager", "========================================")
                }
            }

            android.util.Log.d("FirebaseManager", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            android.util.Log.d("FirebaseManager", "🔍 이탈 체크 완료")
            android.util.Log.d("FirebaseManager", "이탈자: ${disconnectedUsers.size}명")
            android.util.Log.d("FirebaseManager", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

            if (disconnectedUsers.isNotEmpty()) {
                onDisconnected(disconnectedUsers)
            }

        }.addOnFailureListener { e ->
            android.util.Log.e("FirebaseManager", "❌ 이탈 체크 실패: ${e.message}")
        }
    }

    fun resetMacroStatus(roomCode: String, userId: String) {
        val participantRef = database.getReference("rooms")
            .child(roomCode)
            .child("participants")
            .child(userId)

        val updates = mapOf(
            "macroStatus" to "idle",
            "lastHeartbeat" to 0L
        )

        participantRef.updateChildren(updates)
            .addOnSuccessListener {
                android.util.Log.d("FirebaseManager", "✅ 매크로 상태 초기화: $userId")
            }
            .addOnFailureListener { e ->
                android.util.Log.e("FirebaseManager", "❌ 상태 초기화 실패: ${e.message}")
            }
    }
}