package com.example.autoairplanemode

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.textfield.TextInputEditText

class LoginActivity : AppCompatActivity() {

    private lateinit var etNickname: TextInputEditText
    private lateinit var btnLogin: Button
    private lateinit var btnGoToSignUp: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        initViews()
        setupListeners()

        android.util.Log.d("LoginActivity", "로그인 화면 시작")
    }

    private fun initViews() {
        etNickname = findViewById(R.id.etNickname)
        btnLogin = findViewById(R.id.btnLogin)
        btnGoToSignUp = findViewById(R.id.btnGoToSignUp)
    }

    private fun setupListeners() {
        btnLogin.setOnClickListener {
            attemptLogin()
        }

        btnGoToSignUp.setOnClickListener {
            val intent = Intent(this, SignUpActivity::class.java)
            startActivity(intent)
        }
    }

    private fun attemptLogin() {
        val nickname = etNickname.text.toString().trim()

        if (nickname.isEmpty()) {
            Toast.makeText(this, "닉네임을 입력해주세요", Toast.LENGTH_SHORT).show()
            return
        }

        android.util.Log.d("LoginActivity", "로그인 시도: $nickname")
        Toast.makeText(this, "로그인 중...", Toast.LENGTH_SHORT).show()

        UserManager.login(
            nickname = nickname,
            onSuccess = { user ->
                android.util.Log.d("LoginActivity", "로그인 성공: ${user.nickname}")
                Toast.makeText(this, "환영합니다, ${user.nickname}님!", Toast.LENGTH_SHORT).show()

                // MainActivity로 이동
                val intent = Intent(this, MainActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
                finish()
            },
            onError = { error ->
                android.util.Log.e("LoginActivity", "로그인 실패: $error")
                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            },
            context = this
        )
    }
}