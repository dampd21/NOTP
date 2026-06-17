package com.example.autoairplanemode

/**
 * 🔥 User.kt v30.0 (Firebase Auth 버전)
 * - userId = Firebase Auth UID
 * - password 필드 제거 (Firebase Auth가 관리)
 * - email 필수
 */
data class User(
    val userId: String = "",           // Firebase Auth UID
    val email: String = "",             // 🔥 Firebase Auth 이메일 (로그인용)
    val nickname: String = "",          // 앱 내 표시 이름
    val name: String = "",
    val phone: String = "",
    val businessName: String = "",
    val keywords: List<String> = emptyList(),
    val isOnline: Boolean = false,
    val approvalStatus: String = "pending",
    val expiryDate: Long = 0L,
    val approvedAt: Long = 0L,
    val rejectedReason: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    // Firebase용 빈 생성자
    constructor() : this(
        userId = "",
        email = "",
        nickname = "",
        name = "",
        phone = "",
        businessName = "",
        keywords = emptyList(),
        isOnline = false,
        approvalStatus = "pending",
        expiryDate = 0L,
        approvedAt = 0L,
        rejectedReason = "",
        createdAt = 0L
    )
}