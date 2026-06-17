package com.example.autoairplanemode

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

// 🔥 품앗이 현황 Data Class
data class PumasiStatus(
    val userId: String,
    val nickname: String,
    val status: String,  // "idle", "running", "completed", "disconnected"
    val currentTarget: Int,
    val totalTargets: Int,
    val progress: Int,  // 0~100
    val lastUpdate: String,  // "방금 전", "5초 전", "2분 전"
    val currentBusinessName: String,
    val isMyself: Boolean = false
)

// 🔥 품앗이 현황 Adapter
class PumasiStatusAdapter(
    private val statusList: MutableList<PumasiStatus>
) : RecyclerView.Adapter<PumasiStatusAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvNickname: TextView = view.findViewById(R.id.tvStatusNickname)
        val tvStatus: TextView = view.findViewById(R.id.tvStatusText)
        val progressBar: ProgressBar = view.findViewById(R.id.progressBarStatus)
        val tvProgress: TextView = view.findViewById(R.id.tvProgress)
        val tvCurrentTarget: TextView = view.findViewById(R.id.tvCurrentTarget)
        val tvLastUpdate: TextView = view.findViewById(R.id.tvLastUpdate)
        val layoutStatus: LinearLayout = view.findViewById(R.id.layoutStatus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_pumasi_status, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val status = statusList[position]

        // 닉네임
        holder.tvNickname.text = if (status.isMyself) {
            "👤 ${status.nickname} (나)"
        } else {
            "👥 ${status.nickname}"
        }

        // 상태 아이콘 & 텍스트 & 배경
        when (status.status) {
            "completed" -> {
                holder.tvStatus.text = "✅ 완료"
                holder.tvStatus.setTextColor(
                    holder.itemView.context.getColor(android.R.color.holo_green_dark)
                )
                holder.layoutStatus.setBackgroundResource(R.drawable.bg_status_completed)
            }
            "running" -> {
                holder.tvStatus.text = "▶️ 진행중"
                holder.tvStatus.setTextColor(
                    holder.itemView.context.getColor(android.R.color.holo_blue_dark)
                )
                holder.layoutStatus.setBackgroundResource(R.drawable.bg_status_running)
            }
            "disconnected" -> {
                holder.tvStatus.text = "⚠️ 이탈"
                holder.tvStatus.setTextColor(
                    holder.itemView.context.getColor(android.R.color.holo_red_dark)
                )
                holder.layoutStatus.setBackgroundResource(R.drawable.bg_status_disconnected)
            }
            else -> {
                holder.tvStatus.text = "⏸️ 대기중"
                holder.tvStatus.setTextColor(
                    holder.itemView.context.getColor(android.R.color.darker_gray)
                )
                holder.layoutStatus.setBackgroundResource(R.drawable.bg_status_idle)
            }
        }

        // 진행률
        holder.progressBar.progress = status.progress
        holder.tvProgress.text = "${status.progress}%"

        // 현재 타겟
        if (status.status == "running" && status.currentBusinessName.isNotEmpty()) {
            holder.tvCurrentTarget.text = "처리중: ${status.currentBusinessName} (${status.currentTarget}/${status.totalTargets})"
            holder.tvCurrentTarget.visibility = View.VISIBLE
        } else if (status.status == "completed") {
            holder.tvCurrentTarget.text = "완료 (${status.totalTargets}/${status.totalTargets})"
            holder.tvCurrentTarget.visibility = View.VISIBLE
        } else {
            holder.tvCurrentTarget.visibility = View.GONE
        }

        // 마지막 업데이트
        holder.tvLastUpdate.text = "마지막 업데이트: ${status.lastUpdate}"
    }

    override fun getItemCount() = statusList.size

    fun updateStatus(newStatusList: List<PumasiStatus>) {
        statusList.clear()
        statusList.addAll(newStatusList)
        notifyDataSetChanged()
    }
}