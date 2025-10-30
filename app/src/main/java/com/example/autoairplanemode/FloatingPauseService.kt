package com.example.autoairplanemode

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class FloatingPauseService : Service() {

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "macro_control_channel"
        private const val ACTION_PAUSE = "com.example.autoairplanemode.ACTION_PAUSE"
        private const val ACTION_RESUME = "com.example.autoairplanemode.ACTION_RESUME"
        private const val ACTION_STOP = "com.example.autoairplanemode.ACTION_STOP"
    }

    private var isPaused = false
    private var controlReceiver: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        // 🔥 BroadcastReceiver 등록 (크래시 방지)
        controlReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_PAUSE -> {
                        isPaused = true
                        AutoClickService.instance?.pauseMacro()
                        updateNotification(true)
                    }
                    ACTION_RESUME -> {
                        isPaused = false
                        AutoClickService.instance?.resumeMacro()
                        updateNotification(false)
                    }
                    ACTION_STOP -> {
                        AutoClickService.instance?.closeAllAppsAndFinish()
                        stopSelf()
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_PAUSE)
            addAction(ACTION_RESUME)
            addAction(ACTION_STOP)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(controlReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(controlReceiver, filter)
            }
        } catch (e: Exception) {
            android.util.Log.e("FloatingPauseService", "Receiver 등록 실패: ${e.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(NOTIFICATION_ID, createNotification(false))
        } catch (e: Exception) {
            android.util.Log.e("FloatingPauseService", "Foreground 시작 실패: ${e.message}")
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        try {
            if (controlReceiver != null) {
                unregisterReceiver(controlReceiver)
                controlReceiver = null
            }
        } catch (e: Exception) {
            android.util.Log.e("FloatingPauseService", "Receiver 해제 실패: ${e.message}")
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "매크로 제어",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "매크로 일시정지/재개 제어"
                setShowBadge(false)
            }

            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(paused: Boolean): Notification {
        val pauseIntent = Intent(ACTION_PAUSE).apply {
            setPackage(packageName)
        }
        val pausePendingIntent = PendingIntent.getBroadcast(
            this, 0, pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val resumeIntent = Intent(ACTION_RESUME).apply {
            setPackage(packageName)
        }
        val resumePendingIntent = PendingIntent.getBroadcast(
            this, 1, resumeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(ACTION_STOP).apply {
            setPackage(packageName)
        }
        val stopPendingIntent = PendingIntent.getBroadcast(
            this, 2, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("NOTP 매크로 실행 중")
            .setContentText(if (paused) "⏸️ 일시정지됨" else "▶️ 실행 중")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setAutoCancel(false)

        // 일시정지/재개 버튼
        if (paused) {
            builder.addAction(
                android.R.drawable.ic_media_play,
                "재개",
                resumePendingIntent
            )
        } else {
            builder.addAction(
                android.R.drawable.ic_media_pause,
                "일시정지",
                pausePendingIntent
            )
        }

        // 중지 버튼
        builder.addAction(
            android.R.drawable.ic_delete,
            "중지",
            stopPendingIntent
        )

        return builder.build()
    }

    private fun updateNotification(paused: Boolean) {
        try {
            val notification = createNotification(paused)
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            android.util.Log.e("FloatingPauseService", "알림 업데이트 실패: ${e.message}")
        }
    }
}