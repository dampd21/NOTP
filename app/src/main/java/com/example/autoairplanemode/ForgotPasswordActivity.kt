package com.example.autoairplanemode

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.auth.FirebaseAuth

/**
 * 🔥 ForgotPasswordActivity.kt v30.0 (Firebase Auth 버전)
 * - Firebase Auth 비밀번호 재설정 이메일 전송
 * - 이메일 인증 방식
 */
class ForgotPasswordActivity : AppCompatActivity() {

    private lateinit var etEmail: EditText
    private lateinit var btnSendResetEmail: Button
    private lateinit var btnCancel: Button

    private val auth = FirebaseAuth.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_forgot_password)

        supportActionBar?.title = "비밀번호 찾기"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        initViews()
    }

    private fun initViews() {
        etEmail = findViewById(R.id.etEmail)
        btnSendResetEmail = findViewById(R.id.btnSendResetEmail)
        btnCancel = findViewById(R.id.btnCancel)

        btnSendResetEmail.setOnClickListener {
            sendPasswordResetEmail()
        }

        btnCancel.setOnClickListener {
            finish()
        }
    }

    private fun sendPasswordResetEmail() {
        val email = etEmail.text.toString().trim()

        if (email.isEmpty()) {
            Toast.makeText(this, "이메일을 입력하세요", Toast.LENGTH_SHORT).show()
            return
        }

        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, "올바른 이메일 형식이 아닙니다", Toast.LENGTH_SHORT).show()
            return
        }

        btnSendResetEmail.isEnabled = false
        btnSendResetEmail.text = "전송 중..."

        android.util.Log.d("ForgotPassword", "🔥 비밀번호 재설정 이메일 전송: $email")

        // 🔥 Firebase Auth 비밀번호 재설정 이메일 전송
        auth.sendPasswordResetEmail(email)
            .addOnSuccessListener {
                btnSendResetEmail.isEnabled = true
                btnSendResetEmail.text = "재설정 이메일 전송"

                android.util.Log.d("ForgotPassword", "✅ 비밀번호 재설정 이메일 전송 성공")

                showSuccessDialog(email)
            }
            .addOnFailureListener { e ->
                btnSendResetEmail.isEnabled = true
                btnSendResetEmail.text = "재설정 이메일 전송"

                android.util.Log.e("ForgotPassword", "❌ 비밀번호 재설정 이메일 전송 실패: ${e.message}")

                val errorMsg = when {
                    e.message?.contains("no user record") == true ->
                        "등록되지 않은 이메일입니다"
                    e.message?.contains("invalid email") == true ->
                        "올바르지 않은 이메일 형식입니다"
                    else -> "이메일 전송 실패: ${e.message}"
                }

                Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show()
            }
    }

    private fun showSuccessDialog(email: String) {
        AlertDialog.Builder(this)
            .setTitle("✅ 이메일 전송 완료")
            .setMessage(
                "$email 으로 비밀번호 재설정 이메일을 전송했습니다.\n\n" +
                        "📧 이메일을 확인하고 링크를 클릭하여 비밀번호를 재설정하세요.\n\n" +
                        "⚠️ 이메일이 오지 않으면 스팸함을 확인하세요."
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