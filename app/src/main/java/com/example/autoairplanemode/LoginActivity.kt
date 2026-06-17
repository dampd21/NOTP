package com.example.autoairplanemode

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * 🔥 LoginActivity.kt v30.0 (Firebase Auth 버전)
 * - 이메일 + 비밀번호 로그인
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var tvSignUp: TextView
    private lateinit var cbAutoLogin: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        initViews()
    }

    private fun initViews() {
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        tvSignUp = findViewById(R.id.tvSignUp)
        cbAutoLogin = findViewById(R.id.cbAutoLogin)

        btnLogin.setOnClickListener {
            login()
        }

        tvSignUp.setOnClickListener {
            startActivity(Intent(this, SignUpActivity::class.java))
        }
    }

    private fun login() {
        val email = etEmail.text.toString().trim()
        val password = etPassword.text.toString().trim()

        if (email.isEmpty()) {
            Toast.makeText(this, "이메일을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (password.isEmpty()) {
            Toast.makeText(this, "비밀번호를 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        btnLogin.isEnabled = false
        btnLogin.text = "로그인 중..."

        UserManager.login(
            email = email,
            password = password,
            onSuccess = { user ->
                // 자동 로그인 저장
                UserManager.saveAutoLogin(this, cbAutoLogin.isChecked)

                Toast.makeText(
                    this,
                    "환영합니다, ${user.nickname}님!",
                    Toast.LENGTH_SHORT
                ).show()

                startActivity(Intent(this, MainActivity::class.java))
                finish()
            },
            onError = { error ->
                btnLogin.isEnabled = true
                btnLogin.text = "로그인"

                Toast.makeText(this, error, Toast.LENGTH_LONG).show()
            }
        )
    }
}