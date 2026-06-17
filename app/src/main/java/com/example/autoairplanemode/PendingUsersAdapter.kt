package com.example.autoairplanemode

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

/**
 * 🔥 PendingUsersAdapter.kt v30.0 (Firebase Auth 버전)
 * - 이메일 표시 추가
 * - 승인 대기 사용자 목록 어댑터
 */
class PendingUsersAdapter(
    private val onApprove: (User) -> Unit,
    private val onReject: (User) -> Unit,
    private val onViewDetail: (User) -> Unit
) : ListAdapter<User, PendingUsersAdapter.ViewHolder>(UserDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pending_user, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvNickname: TextView = itemView.findViewById(R.id.tvNickname)
        private val tvBusinessName: TextView = itemView.findViewById(R.id.tvBusinessName)
        private val tvEmail: TextView = itemView.findViewById(R.id.tvEmail)  // 🔥 이메일 추가
        private val tvCreatedAt: TextView = itemView.findViewById(R.id.tvCreatedAt)
        private val btnApprove: Button = itemView.findViewById(R.id.btnApprove)
        private val btnReject: Button = itemView.findViewById(R.id.btnReject)
        private val btnDetail: Button = itemView.findViewById(R.id.btnViewDetail)  // 🔥 ID 수정

        fun bind(user: User) {
            tvNickname.text = "👤 ${user.nickname}"
            tvBusinessName.text = "🏢 ${user.businessName}"
            tvEmail.text = "📧 ${user.email}"  // 🔥 이메일 표시
            tvCreatedAt.text = "📅 ${UserManager.formatExpiryDate(user.createdAt)}"

            btnApprove.setOnClickListener { onApprove(user) }
            btnReject.setOnClickListener { onReject(user) }
            btnDetail.setOnClickListener { onViewDetail(user) }
        }
    }

    class UserDiffCallback : DiffUtil.ItemCallback<User>() {
        override fun areItemsTheSame(oldItem: User, newItem: User): Boolean {
            return oldItem.userId == newItem.userId
        }

        override fun areContentsTheSame(oldItem: User, newItem: User): Boolean {
            return oldItem == newItem
        }
    }
}