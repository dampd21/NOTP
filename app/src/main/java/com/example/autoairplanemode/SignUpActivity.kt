package com.example.autoairplanemode

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * 🔥 SignUpActivity.kt v30.1 (키워드 개별 입력)
 * - 키워드 1 필수, 나머지 4개 선택
 * - 쉼표 없이 개별 입력
 */
class SignUpActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var etNickname: EditText
    private lateinit var etPassword: EditText
    private lateinit var etPasswordConfirm: EditText
    private lateinit var etName: EditText
    private lateinit var etPhone: EditText
    private lateinit var etBusinessName: EditText
    private lateinit var etKeyword1: EditText
    private lateinit var etKeyword2: EditText
    private lateinit var etKeyword3: EditText
    private lateinit var etKeyword4: EditText
    private lateinit var etKeyword5: EditText
    private lateinit var btnSignUp: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signup)

        supportActionBar?.title = "회원가입"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        initViews()
    }

    private fun initViews() {
        etEmail = findViewById(R.id.etEmail)
        etNickname = findViewById(R.id.etNickname)
        etPassword = findViewById(R.id.etPassword)
        etPasswordConfirm = findViewById(R.id.etPasswordConfirm)
        etName = findViewById(R.id.etName)
        etPhone = findViewById(R.id.etPhone)
        etBusinessName = findViewById(R.id.etBusinessName)
        etKeyword1 = findViewById(R.id.etKeyword1)
        etKeyword2 = findViewById(R.id.etKeyword2)
        etKeyword3 = findViewById(R.id.etKeyword3)
        etKeyword4 = findViewById(R.id.etKeyword4)
        etKeyword5 = findViewById(R.id.etKeyword5)
        btnSignUp = findViewById(R.id.btnSignUp)

        btnSignUp.setOnClickListener {
            signUp()
        }
    }

    private fun signUp() {
        val email = etEmail.text.toString().trim()
        val nickname = etNickname.text.toString().trim()
        val password = etPassword.text.toString().trim()
        val passwordConfirm = etPasswordConfirm.text.toString().trim()
        val name = etName.text.toString().trim()
        val phone = etPhone.text.toString().trim()
        val businessName = etBusinessName.text.toString().trim()

        // 🔥 키워드 개별 수집
        val keyword1 = etKeyword1.text.toString().trim()
        val keyword2 = etKeyword2.text.toString().trim()
        val keyword3 = etKeyword3.text.toString().trim()
        val keyword4 = etKeyword4.text.toString().trim()
        val keyword5 = etKeyword5.text.toString().trim()

        // 유효성 검사
        if (email.isEmpty()) {
            Toast.makeText(this, "이메일을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, "올바른 이메일 형식이 아닙니다", Toast.LENGTH_SHORT).show()
            return
        }

        if (nickname.isEmpty()) {
            Toast.makeText(this, "닉네임을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (password.isEmpty()) {
            Toast.makeText(this, "비밀번호를 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (password.length < 6) {
            Toast.makeText(this, "비밀번호는 6자 이상이어야 합니다", Toast.LENGTH_SHORT).show()
            return
        }

        if (password != passwordConfirm) {
            Toast.makeText(this, "비밀번호가 일치하지 않습니다", Toast.LENGTH_SHORT).show()
            return
        }

        if (name.isEmpty()) {
            Toast.makeText(this, "이름을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (phone.isEmpty()) {
            Toast.makeText(this, "전화번호를 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (businessName.isEmpty()) {
            Toast.makeText(this, "업체명을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        // 🔥 키워드 1 필수 체크
        if (keyword1.isEmpty()) {
            Toast.makeText(this, "키워드 1은 필수입니다", Toast.LENGTH_SHORT).show()
            return
        }

        // 🔥 키워드 리스트 생성 (빈 값 제외)
        val keywords = mutableListOf<String>()
        if (keyword1.isNotEmpty()) keywords.add(keyword1)
        if (keyword2.isNotEmpty()) keywords.add(keyword2)
        if (keyword3.isNotEmpty()) keywords.add(keyword3)
        if (keyword4.isNotEmpty()) keywords.add(keyword4)
        if (keyword5.isNotEmpty()) keywords.add(keyword5)

        // 회원가입 처리
        btnSignUp.isEnabled = false
        btnSignUp.text = "가입 중..."

        android.util.Log.d("SignUpActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        android.util.Log.d("SignUpActivity", "📝 회원가입 정보:")
        android.util.Log.d("SignUpActivity", "   - 이메일: $email")
        android.util.Log.d("SignUpActivity", "   - 닉네임: $nickname")
        android.util.Log.d("SignUpActivity", "   - 업체명: $businessName")
        android.util.Log.d("SignUpActivity", "   - 키워드: $keywords")
        android.util.Log.d("SignUpActivity", "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        UserManager.signUp(
            email = email,
            password = password,
            nickname = nickname,
            name = name,
            phone = phone,
            businessName = businessName,
            keywords = keywords,
            onSuccess = {
                btnSignUp.isEnabled = true
                btnSignUp.text = "회원가입"

                showApprovalWaitingDialog()
            },
            onError = { error ->
                btnSignUp.isEnabled = true
                btnSignUp.text = "회원가입"

                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            }
        )
    }

    private fun showApprovalWaitingDialog() {
        AlertDialog.Builder(this)
            .setTitle("✅ 회원가입 완료!")
            .setMessage(
                "가입이 완료되었습니다.\n\n" +
                        "⚠️ 관리자 승인 후 로그인할 수 있습니다.\n\n" +
                        "승인 여부는 이메일로 안내드립니다."
            )
            .setCancelable(false)
            .setPositiveButton("확인") { dialog, _ ->
                dialog.dismiss()
                finish()
            }
            .show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}