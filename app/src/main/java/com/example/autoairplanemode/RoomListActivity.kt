package com.example.autoairplanemode

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.database.ValueEventListener

class RoomListActivity : AppCompatActivity() {

    private lateinit var rvRooms: RecyclerView
    private lateinit var btnRefresh: Button
    private lateinit var btnBack: Button
    private lateinit var layoutEmptyRooms: LinearLayout

    private val roomsList = mutableListOf<Room>()
    private lateinit var roomsAdapter: RoomsAdapter

    private var roomsListener: ValueEventListener? = null

    private var currentUserId: String = ""
    private var currentNickname: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_room_list)

        val user = UserManager.currentUser
        if (user == null) {
            Toast.makeText(this, "로그인 정보를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        currentUserId = user.userId
        currentNickname = user.nickname

        initViews()
        setupRecyclerView()
        setupListeners()

        startRealtimeListener()

        android.util.Log.d("RoomListActivity", "방 목록 화면 시작")
    }

    private fun initViews() {
        rvRooms = findViewById(R.id.rvRooms)
        btnRefresh = findViewById(R.id.btnRefresh)
        btnBack = findViewById(R.id.btnBack)
        layoutEmptyRooms = findViewById(R.id.layoutEmptyRooms)
    }

    private fun setupRecyclerView() {
        roomsAdapter = RoomsAdapter(roomsList) { room ->
            onRoomClick(room)
        }
        rvRooms.layoutManager = LinearLayoutManager(this)
        rvRooms.adapter = roomsAdapter
    }

    private fun setupListeners() {
        btnRefresh.setOnClickListener {
            Toast.makeText(this, "🔄 새로고침", Toast.LENGTH_SHORT).show()
        }

        btnBack.setOnClickListener {
            finish()
        }
    }

    private fun startRealtimeListener() {
        android.util.Log.d("RoomListActivity", "실시간 방 목록 리스너 시작")

        roomsListener = FirebaseManager.listenToRoomsList { roomMaps ->
            android.util.Log.d("RoomListActivity", "실시간 방 목록 업데이트: ${roomMaps.size}개")

            // ✅ Map → Room 변환 + 유령 방 필터링
            val rooms = roomMaps.mapNotNull { map ->
                try {
                    val currentCount = (map["currentCount"] as? Long)?.toInt() ?: 0

                    // ✅ 빈 방 필터링 (currentCount == 0)
                    if (currentCount == 0) {
                        val roomCode = map["roomCode"] as? String ?: "unknown"
                        android.util.Log.d("RoomListActivity", "⚠️ 유령 방 발견, 필터링: $roomCode (인원: $currentCount)")
                        return@mapNotNull null
                    }

                    Room(
                        roomCode = map["roomCode"] as? String ?: "",
                        roomName = map["roomName"] as? String ?: "",
                        hostName = map["hostName"] as? String ?: "",
                        currentCount = currentCount,
                        maxParticipants = (map["maxParticipants"] as? Long)?.toInt() ?: 0,
                        createdAt = map["createdAt"] as? Long ?: 0L
                    )
                } catch (e: Exception) {
                    android.util.Log.e("RoomListActivity", "방 데이터 변환 실패: ${e.message}")
                    null
                }
            }

            android.util.Log.d("RoomListActivity", "✅ 필터링 후 활성 방 개수: ${rooms.size}개")

            roomsList.clear()
            roomsList.addAll(rooms)

            runOnUiThread {
                roomsAdapter.notifyDataSetChanged()
                updateEmptyView()
            }
        }
    }

    private fun updateEmptyView() {
        if (roomsList.isEmpty()) {
            rvRooms.visibility = View.GONE
            layoutEmptyRooms.visibility = View.VISIBLE
        } else {
            rvRooms.visibility = View.VISIBLE
            layoutEmptyRooms.visibility = View.GONE
        }
    }

    private fun onRoomClick(room: Room) {
        android.util.Log.d("RoomListActivity", "방 입장 시도: ${room.roomCode}")
        Toast.makeText(this, "방 참여 중...", Toast.LENGTH_SHORT).show()

        FirebaseManager.joinRoom(
            roomCode = room.roomCode,
            userId = currentUserId,
            nickname = currentNickname
        ) { success, message ->
            if (success) {
                android.util.Log.d("RoomListActivity", "방 참여 성공: ${room.roomCode}")
                Toast.makeText(this, "✅ 방 참여 완료!", Toast.LENGTH_SHORT).show()

                val intent = Intent(this, RoomActivity::class.java)
                intent.putExtra("ROOM_CODE", room.roomCode)
                intent.putExtra("USER_ID", currentUserId)
                intent.putExtra("NICKNAME", currentNickname)
                intent.putExtra("IS_HOST", false)
                startActivity(intent)
                finish()
            } else {
                android.util.Log.e("RoomListActivity", "방 참여 실패: $message")
                Toast.makeText(this, "❌ 방 참여 실패: $message", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        roomsListener?.let {
            FirebaseManager.database.getReference("rooms").removeEventListener(it)
            android.util.Log.d("RoomListActivity", "✅ 방 목록 리스너 제거")
        }

        android.util.Log.d("RoomListActivity", "방 목록 화면 종료")
    }
}

// ========== RecyclerView Adapter ==========
class RoomsAdapter(
    private val rooms: List<Room>,
    private val onRoomClick: (Room) -> Unit
) : RecyclerView.Adapter<RoomsAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvRoomName: android.widget.TextView = view.findViewById(R.id.tvRoomName)
        val tvHostName: android.widget.TextView = view.findViewById(R.id.tvHostName)
        val tvParticipantCount: android.widget.TextView = view.findViewById(R.id.tvParticipantCount)
        val btnJoinRoom: android.widget.Button = view.findViewById(R.id.btnJoinRoom)
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
        val view = android.view.LayoutInflater.from(parent.context)
            .inflate(R.layout.item_room, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val room = rooms[position]

        holder.tvRoomName.text = room.roomName
        holder.tvHostName.text = "방장: ${room.hostName}"
        holder.tvParticipantCount.text = "${room.currentCount} / ${room.maxParticipants}명"

        if (room.currentCount >= room.maxParticipants) {
            holder.tvParticipantCount.setTextColor(
                holder.itemView.context.getColor(android.R.color.holo_red_dark)
            )
            holder.btnJoinRoom.isEnabled = false
            holder.btnJoinRoom.text = "만원"
        } else if (room.currentCount >= room.maxParticipants - 1) {
            holder.tvParticipantCount.setTextColor(
                holder.itemView.context.getColor(android.R.color.holo_orange_dark)
            )
            holder.btnJoinRoom.isEnabled = true
            holder.btnJoinRoom.text = "입장하기"
        } else {
            holder.tvParticipantCount.setTextColor(
                holder.itemView.context.getColor(android.R.color.holo_green_dark)
            )
            holder.btnJoinRoom.isEnabled = true
            holder.btnJoinRoom.text = "입장하기"
        }

        holder.btnJoinRoom.setOnClickListener {
            if (room.currentCount < room.maxParticipants) {
                onRoomClick(room)
            }
        }

        holder.itemView.setOnClickListener {
            if (room.currentCount < room.maxParticipants) {
                onRoomClick(room)
            }
        }
    }

    override fun getItemCount() = rooms.size
}

// ========== Room 데이터 클래스 ==========
data class Room(
    val roomCode: String = "",
    val roomName: String = "",
    val hostName: String = "",
    val currentCount: Int = 0,
    val maxParticipants: Int = 0,
    val createdAt: Long = 0L
)