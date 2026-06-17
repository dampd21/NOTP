package com.example.autoairplanemode

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

/**
 * 🔥 ApprovedUsersAdapter.kt v25.0
 * - 승인된 사용자 목록 어댑터
 */
class ApprovedUsersAdapter(
    private val onExtend: (User) -> Unit,
    private val onRevoke: (User) -> Unit,
    private val onViewDetail: (User) -> Unit
) : ListAdapter<User, ApprovedUsersAdapter.ViewHolder>(UserDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_approved_user, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val tvNickname: TextView = itemView.findViewById(R.id.tvNickname)
        private val tvBusinessName: TextView = itemView.findViewById(R.id.tvBusinessName)
        private val tvExpiry: TextView = itemView.findViewById(R.id.tvExpiry)
        private val tvRemaining: TextView = itemView.findViewById(R.id.tvRemaining)
        private val btnExtend: Button = itemView.findViewById(R.id.btnExtend)
        private val btnRevoke: Button = itemView.findViewById(R.id.btnRevoke)
        private val btnDetail: Button = itemView.findViewById(R.id.btnDetail)

        fun bind(user: User) {
            tvNickname.text = "👤 ${user.nickname}"
            tvBusinessName.text = "🏢 ${user.businessName}"

            val expiryText = UserManager.formatExpiryDate(user.expiryDate)
            tvExpiry.text = "⏰ 만료일: $expiryText"

            val remainingDays = UserManager.getRemainingDays(user.expiryDate)
            tvRemaining.text = if (user.expiryDate == 0L) {
                "✅ 무제한"
            } else if (remainingDays <= 7) {
                "⚠️ ${remainingDays}일 남음"
            } else {
                "📅 ${remainingDays}일 남음"
            }

            // 🔥 남은 일수에 따라 색상 변경
            when {
                user.expiryDate == 0L -> tvRemaining.setTextColor(Color.parseColor("#4CAF50"))  // 초록
                remainingDays <= 3 -> tvRemaining.setTextColor(Color.parseColor("#F44336"))  // 빨강
                remainingDays <= 7 -> tvRemaining.setTextColor(Color.parseColor("#FF9800"))  // 주황
                else -> tvRemaining.setTextColor(Color.parseColor("#2196F3"))  // 파랑
            }

            btnExtend.setOnClickListener { onExtend(user) }
            btnRevoke.setOnClickListener { onRevoke(user) }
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