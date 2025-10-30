package com.example.autoairplanemode

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.textfield.TextInputEditText

class SignUpActivity : AppCompatActivity() {

    private lateinit var etNickname: TextInputEditText
    private lateinit var etName: TextInputEditText
    private lateinit var etPhone: TextInputEditText
    private lateinit var etEmail: TextInputEditText
    private lateinit var etBusinessName: TextInputEditText
    private lateinit var etKeyword1: TextInputEditText
    private lateinit var etKeyword2: TextInputEditText
    private lateinit var etKeyword3: TextInputEditText
    private lateinit var etKeyword4: TextInputEditText
    private lateinit var etKeyword5: TextInputEditText
    private lateinit var btnCheckNickname: Button
    private lateinit var btnSignUp: Button
    private lateinit var btnCancel: Button

    private var isNicknameChecked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signup)

        initViews()
        setupListeners()

        android.util.Log.d("SignUpActivity", "회원가입 화면 시작")
    }

    private fun initViews() {
        etNickname = findViewById(R.id.etNickname)
        etName = findViewById(R.id.etName)
        etPhone = findViewById(R.id.etPhone)
        etEmail = findViewById(R.id.etEmail)
        etBusinessName = findViewById(R.id.etBusinessName)
        etKeyword1 = findViewById(R.id.etKeyword1)
        etKeyword2 = findViewById(R.id.etKeyword2)
        etKeyword3 = findViewById(R.id.etKeyword3)
        etKeyword4 = findViewById(R.id.etKeyword4)
        etKeyword5 = findViewById(R.id.etKeyword5)
        btnCheckNickname = findViewById(R.id.btnCheckNickname)
        btnSignUp = findViewById(R.id.btnSignUp)
        btnCancel = findViewById(R.id.btnCancel)
    }

    private fun setupListeners() {
        btnCheckNickname.setOnClickListener {
            checkNickname()
        }

        etNickname.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && isNicknameChecked) {
                isNicknameChecked = false
                btnCheckNickname.text = "중복 확인"
                btnCheckNickname.setBackgroundColor(getColor(android.R.color.holo_orange_light))
            }
        }

        btnSignUp.setOnClickListener {
            attemptSignUp()
        }

        btnCancel.setOnClickListener {
            finish()
        }
    }

    private fun checkNickname() {
        val nickname = etNickname.text.toString().trim()

        if (nickname.isEmpty()) {
            Toast.makeText(this, "닉네임을 입력해주세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (nickname.length < 2) {
            Toast.makeText(this, "닉네임은 2자 이상이어야 합니다", Toast.LENGTH_SHORT).show()
            return
        }

        if (nickname.length > 10) {
            Toast.makeText(this, "닉네임은 10자 이하여야 합니다", Toast.LENGTH_SHORT).show()
            return
        }

        android.util.Log.d("SignUpActivity", "닉네임 중복 확인: $nickname")
        Toast.makeText(this, "확인 중...", Toast.LENGTH_SHORT).show()

        UserManager.checkNicknameDuplicate(nickname) { isAvailable ->
            runOnUiThread {
                if (isAvailable) {
                    isNicknameChecked = true
                    btnCheckNickname.text = "✓ 사용 가능"
                    btnCheckNickname.setBackgroundColor(getColor(android.R.color.holo_green_light))
                    Toast.makeText(this, "✅ 사용 가능한 닉네임입니다", Toast.LENGTH_SHORT).show()
                    android.util.Log.d("SignUpActivity", "닉네임 사용 가능: $nickname")
                } else {
                    isNicknameChecked = false
                    btnCheckNickname.text = "중복 확인"
                    btnCheckNickname.setBackgroundColor(getColor(android.R.color.holo_orange_light))
                    Toast.makeText(this, "❌ 이미 사용 중인 닉네임입니다", Toast.LENGTH_SHORT).show()
                    android.util.Log.d("SignUpActivity", "닉네임 중복: $nickname")
                }
            }
        }
    }

    private fun attemptSignUp() {
        if (!isNicknameChecked) {
            Toast.makeText(this, "닉네임 중복 확인을 해주세요", Toast.LENGTH_SHORT).show()
            return
        }

        val nickname = etNickname.text.toString().trim()
        val name = etName.text.toString().trim()
        val phone = etPhone.text.toString().trim()
        val email = etEmail.text.toString().trim()
        val businessName = etBusinessName.text.toString().trim()
        val keyword1 = etKeyword1.text.toString().trim()
        val keyword2 = etKeyword2.text.toString().trim()
        val keyword3 = etKeyword3.text.toString().trim()
        val keyword4 = etKeyword4.text.toString().trim()
        val keyword5 = etKeyword5.text.toString().trim()

        if (nickname.isEmpty() || name.isEmpty() || phone.isEmpty() ||
            email.isEmpty() || businessName.isEmpty()) {
            Toast.makeText(this, "필수 항목을 모두 입력해주세요", Toast.LENGTH_SHORT).show()
            return
        }

        // ✅ 키워드 중복 체크 강화
        val keywordSet = mutableSetOf<String>()
        if (keyword1.isNotEmpty()) keywordSet.add(keyword1)
        if (keyword2.isNotEmpty()) keywordSet.add(keyword2)
        if (keyword3.isNotEmpty()) keywordSet.add(keyword3)
        if (keyword4.isNotEmpty()) keywordSet.add(keyword4)
        if (keyword5.isNotEmpty()) keywordSet.add(keyword5)

        if (keywordSet.size < 3) {
            Toast.makeText(this, "중복되지 않은 키워드를 최소 3개 입력해주세요", Toast.LENGTH_SHORT).show()
            return
        }

        val keywords = keywordSet.toList()

        android.util.Log.d("SignUpActivity", "회원가입 시도: $nickname")
        android.util.Log.d("SignUpActivity", "키워드: $keywords")
        Toast.makeText(this, "회원가입 중...", Toast.LENGTH_SHORT).show()

        UserManager.signUp(
            nickname = nickname,
            name = name,
            phone = phone,
            email = email,
            businessName = businessName,
            keywords = keywords,
            onSuccess = { user ->
                android.util.Log.d("SignUpActivity", "회원가입 성공: ${user.nickname}")
                Toast.makeText(this, "✅ 회원가입 완료!\n환영합니다, ${user.nickname}님!", Toast.LENGTH_LONG).show()

                val intent = Intent(this, MainActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            },
            onError = { error ->
                android.util.Log.e("SignUpActivity", "회원가입 실패: $error")
                Toast.makeText(this, "❌ 회원가입 실패: $error", Toast.LENGTH_LONG).show()
            },
            context = this
        )
    }
}