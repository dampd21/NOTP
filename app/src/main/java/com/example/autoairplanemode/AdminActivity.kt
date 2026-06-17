package com.example.autoairplanemode

import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.database.*

/**
 * 🔥 AdminActivity.kt v30.0 (Firebase Auth 버전)
 * - Firebase Auth UID 기반 관리자 체크
 * - admins/{UID}: true
 */
class AdminActivity : AppCompatActivity() {

    private lateinit var btnPendingTab: Button
    private lateinit var btnApprovedTab: Button
    private lateinit var rvPendingUsers: RecyclerView
    private lateinit var rvApprovedUsers: RecyclerView
    private lateinit var tvPendingEmpty: TextView
    private lateinit var tvApprovedEmpty: TextView
    private lateinit var progressBar: ProgressBar

    private lateinit var pendingAdapter: PendingUsersAdapter
    private lateinit var approvedAdapter: ApprovedUsersAdapter

    private val database = FirebaseDatabase.getInstance(
        "https://notp-258b0-default-rtdb.asia-southeast1.firebasedatabase.app"
    )
    private val usersRef = database.getReference("users")

    private var currentTab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 🔥 관리자 체크 (Firebase Auth UID 기반)
        UserManager.isAdmin { isAdmin ->
            if (!isAdmin) {
                Toast.makeText(
                    this,
                    "⚠️ 관리자 권한이 없습니다",
                    Toast.LENGTH_LONG
                ).show()
                finish()
                return@isAdmin
            }

            // 관리자 확인됨 → UI 초기화
            setContentView(R.layout.activity_admin)
            initViews()
            setupRecyclerViews()
            setupTabButtons()
        }
    }

    private fun initViews() {
        btnPendingTab = findViewById(R.id.btnPendingTab)
        btnApprovedTab = findViewById(R.id.btnApprovedTab)
        rvPendingUsers = findViewById(R.id.rvPendingUsers)
        rvApprovedUsers = findViewById(R.id.rvApprovedUsers)
        tvPendingEmpty = findViewById(R.id.tvPendingEmpty)
        tvApprovedEmpty = findViewById(R.id.tvApprovedEmpty)
        progressBar = findViewById(R.id.progressBar)

        supportActionBar?.title = "🔐 관리자 - 회원 승인"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    private fun setupRecyclerViews() {
        // 승인 대기 목록
        rvPendingUsers.layoutManager = LinearLayoutManager(this)
        pendingAdapter = PendingUsersAdapter(
            onApprove = { user -> showApproveDialog(user) },
            onReject = { user -> showRejectDialog(user) },
            onViewDetail = { user -> showUserDetailDialog(user) }
        )
        rvPendingUsers.adapter = pendingAdapter

        // 승인된 사용자 목록
        rvApprovedUsers.layoutManager = LinearLayoutManager(this)
        approvedAdapter = ApprovedUsersAdapter(
            onExtend = { user -> showExtendDialog(user) },
            onRevoke = { user -> showRevokeDialog(user) },
            onViewDetail = { user -> showUserDetailDialog(user) }
        )
        rvApprovedUsers.adapter = approvedAdapter
    }

    private fun setupTabButtons() {
        btnPendingTab.setOnClickListener {
            switchTab(0)
        }

        btnApprovedTab.setOnClickListener {
            switchTab(1)
        }

        switchTab(0)
    }

    private fun switchTab(tab: Int) {
        currentTab = tab

        when (tab) {
            0 -> {
                btnPendingTab.setBackgroundColor(android.graphics.Color.parseColor("#1976D2"))
                btnApprovedTab.setBackgroundColor(android.graphics.Color.parseColor("#9E9E9E"))

                rvPendingUsers.visibility = View.VISIBLE
                rvApprovedUsers.visibility = View.GONE
                tvPendingEmpty.visibility = if (pendingAdapter.itemCount == 0) View.VISIBLE else View.GONE
                tvApprovedEmpty.visibility = View.GONE

                loadPendingUsers()
            }
            1 -> {
                btnPendingTab.setBackgroundColor(android.graphics.Color.parseColor("#9E9E9E"))
                btnApprovedTab.setBackgroundColor(android.graphics.Color.parseColor("#1976D2"))

                rvPendingUsers.visibility = View.GONE
                rvApprovedUsers.visibility = View.VISIBLE
                tvPendingEmpty.visibility = View.GONE
                tvApprovedEmpty.visibility = if (approvedAdapter.itemCount == 0) View.VISIBLE else View.GONE

                loadApprovedUsers()
            }
        }
    }

    private fun loadPendingUsers() {
        progressBar.visibility = View.VISIBLE

        usersRef.orderByChild("approvalStatus")
            .equalTo(UserManager.ApprovalStatus.PENDING)
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val pendingUsers = mutableListOf<User>()

                    for (child in snapshot.children) {
                        val user = parseUser(child.value as? Map<*, *>) ?: continue
                        pendingUsers.add(user)
                    }

                    pendingUsers.sortByDescending { it.createdAt }
                    pendingAdapter.submitList(pendingUsers)

                    tvPendingEmpty.visibility = if (pendingUsers.isEmpty()) View.VISIBLE else View.GONE
                    progressBar.visibility = View.GONE

                    android.util.Log.d("AdminActivity", "✅ 승인 대기: ${pendingUsers.size}명")
                }

                override fun onCancelled(error: DatabaseError) {
                    Toast.makeText(this@AdminActivity, "❌ 로드 실패: ${error.message}", Toast.LENGTH_SHORT).show()
                    progressBar.visibility = View.GONE
                }
            })
    }

    private fun loadApprovedUsers() {
        progressBar.visibility = View.VISIBLE

        usersRef.orderByChild("approvalStatus")
            .equalTo(UserManager.ApprovalStatus.APPROVED)
            .addValueEventListener(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    val approvedUsers = mutableListOf<User>()

                    for (child in snapshot.children) {
                        val user = parseUser(child.value as? Map<*, *>) ?: continue
                        approvedUsers.add(user)
                    }

                    approvedUsers.sortByDescending { it.approvedAt }
                    approvedAdapter.submitList(approvedUsers)

                    tvApprovedEmpty.visibility = if (approvedUsers.isEmpty()) View.VISIBLE else View.GONE
                    progressBar.visibility = View.GONE

                    android.util.Log.d("AdminActivity", "✅ 승인 완료: ${approvedUsers.size}명")
                }

                override fun onCancelled(error: DatabaseError) {
                    Toast.makeText(this@AdminActivity, "❌ 로드 실패: ${error.message}", Toast.LENGTH_SHORT).show()
                    progressBar.visibility = View.GONE
                }
            })
    }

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
            approvalStatus = map["approvalStatus"] as? String ?: UserManager.ApprovalStatus.PENDING,
            expiryDate = map["expiryDate"] as? Long ?: 0L,
            approvedAt = map["approvedAt"] as? Long ?: 0L,
            rejectedReason = map["rejectedReason"] as? String ?: "",
            createdAt = map["createdAt"] as? Long ?: 0L
        )
    }

    private fun showApproveDialog(user: User) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_approve_user, null)
        val etDays = dialogView.findViewById<EditText>(R.id.etDays)
        val rbUnlimited = dialogView.findViewById<RadioButton>(R.id.rbUnlimited)
        val rbLimited = dialogView.findViewById<RadioButton>(R.id.rbLimited)
        val btn7Days = dialogView.findViewById<Button>(R.id.btn7Days)
        val btn30Days = dialogView.findViewById<Button>(R.id.btn30Days)
        val btn90Days = dialogView.findViewById<Button>(R.id.btn90Days)
        val btn365Days = dialogView.findViewById<Button>(R.id.btn365Days)

        rbUnlimited.setOnCheckedChangeListener { _, isChecked ->
            etDays.isEnabled = !isChecked
            if (isChecked) etDays.setText("")
        }

        btn7Days.setOnClickListener {
            rbLimited.isChecked = true
            etDays.setText("7")
        }

        btn30Days.setOnClickListener {
            rbLimited.isChecked = true
            etDays.setText("30")
        }

        btn90Days.setOnClickListener {
            rbLimited.isChecked = true
            etDays.setText("90")
        }

        btn365Days.setOnClickListener {
            rbLimited.isChecked = true
            etDays.setText("365")
        }

        AlertDialog.Builder(this)
            .setTitle("✅ 승인 - ${user.nickname}")
            .setMessage(
                "이메일: ${user.email}\n" +
                        "업체명: ${user.businessName}\n" +
                        "키워드: ${user.keywords.joinToString(", ")}\n" +
                        "전화번호: ${user.phone}"
            )
            .setView(dialogView)
            .setPositiveButton("승인") { dialog, _ ->
                val days = if (rbUnlimited.isChecked) {
                    0
                } else {
                    etDays.text.toString().toIntOrNull() ?: 0
                }

                if (!rbUnlimited.isChecked && days <= 0) {
                    Toast.makeText(this, "기간을 입력하세요", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                performApprove(user.userId, days)
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showRejectDialog(user: User) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_reject_user, null)
        val etReason = dialogView.findViewById<EditText>(R.id.etReason)

        AlertDialog.Builder(this)
            .setTitle("❌ 거절 - ${user.nickname}")
            .setMessage(
                "이메일: ${user.email}\n" +
                        "업체명: ${user.businessName}"
            )
            .setView(dialogView)
            .setPositiveButton("거절") { dialog, _ ->
                val reason = etReason.text.toString().trim()

                if (reason.isEmpty()) {
                    Toast.makeText(this, "거절 사유를 입력하세요", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                performReject(user.userId, reason)
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showExtendDialog(user: User) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_approve_user, null)
        val etDays = dialogView.findViewById<EditText>(R.id.etDays)
        val rbUnlimited = dialogView.findViewById<RadioButton>(R.id.rbUnlimited)
        val rbLimited = dialogView.findViewById<RadioButton>(R.id.rbLimited)

        rbUnlimited.visibility = View.GONE
        rbLimited.visibility = View.GONE

        val remainingDays = UserManager.getRemainingDays(user.expiryDate)

        AlertDialog.Builder(this)
            .setTitle("⏰ 기간 연장 - ${user.nickname}")
            .setMessage(
                "현재 만료일: ${UserManager.formatExpiryDate(user.expiryDate)}\n" +
                        "남은 일수: ${remainingDays}일"
            )
            .setView(dialogView)
            .setPositiveButton("연장") { dialog, _ ->
                val additionalDays = etDays.text.toString().toIntOrNull() ?: 0

                if (additionalDays <= 0) {
                    Toast.makeText(this, "연장 일수를 입력하세요", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }

                performExtend(user.userId, additionalDays)
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showRevokeDialog(user: User) {
        AlertDialog.Builder(this)
            .setTitle("⚠️ 승인 철회 - ${user.nickname}")
            .setMessage(
                "정말 승인을 철회하시겠습니까?\n\n" +
                        "사용자는 더 이상 로그인할 수 없습니다."
            )
            .setPositiveButton("철회") { dialog, _ ->
                performReject(user.userId, "관리자에 의한 승인 철회")
                dialog.dismiss()
            }
            .setNegativeButton("취소", null)
            .show()
    }

    private fun showUserDetailDialog(user: User) {
        val message = """
            📌 기본 정보
            이메일: ${user.email}
            닉네임: ${user.nickname}
            이름: ${user.name}
            전화번호: ${user.phone}
            
            🏢 업체 정보
            업체명: ${user.businessName}
            키워드: ${user.keywords.joinToString(", ")}
            
            ⏰ 승인 정보
            상태: ${getStatusText(user.approvalStatus)}
            승인일: ${if (user.approvedAt == 0L) "-" else UserManager.formatExpiryDate(user.approvedAt)}
            만료일: ${UserManager.formatExpiryDate(user.expiryDate)}
            남은 일수: ${UserManager.getRemainingDays(user.expiryDate)}일
            
            📅 가입일
            ${UserManager.formatExpiryDate(user.createdAt)}
            
            🔑 UID
            ${user.userId}
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("👤 ${user.nickname}")
            .setMessage(message)
            .setPositiveButton("확인", null)
            .show()
    }

    private fun getStatusText(status: String): String {
        return when (status) {
            UserManager.ApprovalStatus.PENDING -> "⏳ 대기"
            UserManager.ApprovalStatus.APPROVED -> "✅ 승인"
            UserManager.ApprovalStatus.REJECTED -> "❌ 거절"
            UserManager.ApprovalStatus.EXPIRED -> "⏰ 만료"
            else -> "❓ 알 수 없음"
        }
    }

    private fun performApprove(userId: String, days: Int) {
        UserManager.approveUser(
            userId = userId,
            durationDays = days,
            onSuccess = {
                val message = if (days == 0) {
                    "✅ 승인 완료! (무제한)"
                } else {
                    "✅ 승인 완료! (${days}일)"
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            },
            onError = { error ->
                Toast.makeText(this, "❌ 승인 실패: $error", Toast.LENGTH_LONG).show()
            }
        )
    }

    private fun performReject(userId: String, reason: String) {
        UserManager.rejectUser(
            userId = userId,
            reason = reason,
            onSuccess = {
                Toast.makeText(this, "❌ 거절 완료!", Toast.LENGTH_SHORT).show()
            },
            onError = { error ->
                Toast.makeText(this, "❌ 거절 실패: $error", Toast.LENGTH_LONG).show()
            }
        )
    }

    private fun performExtend(userId: String, additionalDays: Int) {
        UserManager.extendExpiry(
            userId = userId,
            additionalDays = additionalDays,
            onSuccess = {
                Toast.makeText(this, "✅ 기간 연장 완료! (+${additionalDays}일)", Toast.LENGTH_LONG).show()
            },
            onError = { error ->
                Toast.makeText(this, "❌ 연장 실패: $error", Toast.LENGTH_LONG).show()
            }
        )
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}