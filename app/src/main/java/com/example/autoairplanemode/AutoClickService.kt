package com.example.autoairplanemode

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlinx.coroutines.*
import kotlin.random.Random
import com.google.firebase.database.FirebaseDatabase

class AutoClickService : AccessibilityService() {

    companion object {
        var instance: AutoClickService? = null
        private const val TAG = "AutoClickService"
    }

    // ========== Coroutine ==========
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var macroJob: Job? = null

    // ========== 변수 선언 ==========
    private var currentSearchKeyword: String = ""
    private var currentBusinessName: String = ""
    private var currentUserId: String = ""
    private var screenWidth: Int = 0
    private var screenHeight: Int = 0
    private var swipeAttempts: Int = 0
    private val maxSwipeAttempts: Int = 15

    // ========== 하트비트 & 이탈 감지 ==========
    private var heartbeatHandler: Handler? = null
    private var heartbeatRunnable: Runnable? = null
    private var disconnectCheckHandler: Handler? = null
    private var disconnectCheckRunnable: Runnable? = null
    private var pumasiRoomCode: String = ""

    // ========== 실행 상태 ==========
    private var isRunning = false

    // ========== 품앗이 큐 ==========
    private val macroQueue = mutableListOf<Triple<String, String, String>>()
    private var currentQueueIndex = 0
    private var isRunningPumasi = false

    // ========== 솔로 반복 ==========
    private var soloRepeatCount = 1
    private var currentSoloRepeat = 0

    // ========== 서비스 연결 ==========
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels

        Log.d(TAG, "✅ 서비스 연결 완료 - 화면: ${screenWidth}x${screenHeight}")
        Toast.makeText(this, "✅ 접근성 서비스 활성화", Toast.LENGTH_SHORT).show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 필요 시 이벤트 처리 (현재는 비활성)
    }

    override fun onInterrupt() {
        Log.d(TAG, "onInterrupt 호출")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    // ========== 강제 중지 ==========
    fun forceStop() {
        Log.d(TAG, "🛑 강제 중지 시작")

        // ✅ 품앗이 방 삭제 (추가!)
        if (isRunningPumasi && pumasiRoomCode.isNotEmpty()) {
            deleteRoomSafely(pumasiRoomCode)
        }

        macroJob?.cancel()
        macroJob = null

        isRunning = false
        swipeAttempts = 0

        stopHeartbeat()
        stopDisconnectCheck()

        if (isRunningPumasi && pumasiRoomCode.isNotEmpty()) {
            Handler(Looper.getMainLooper()).post {
                FirebaseManager.updateMacroStatus(
                    pumasiRoomCode,
                    currentUserId,
                    "force_stopped",
                    0,
                    0,
                    "강제 중지"
                )

                FirebaseManager.leaveRoom(pumasiRoomCode, currentUserId) { _, _ -> }
            }
        }

        isRunningPumasi = false
        macroQueue.clear()
        currentQueueIndex = 0
        pumasiRoomCode = ""  // ⭐ 추가!

        Handler(Looper.getMainLooper()).postDelayed({
            val intent = packageManager.getLaunchIntentForPackage("com.example.autoairplanemode")
            intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }, 500)

        Log.d(TAG, "✅ 강제 중지 완료")
    }

    private fun deleteRoomSafely(roomCode: String) {
        try {
            Log.d(TAG, "🗑️ 품앗이 방 삭제 시도: $roomCode")

            val roomRef = FirebaseDatabase.getInstance()
                .getReference("rooms")
                .child(roomCode)

            roomRef.removeValue()
                .addOnSuccessListener {
                    Log.d(TAG, "✅ 품앗이 방 삭제 완료: $roomCode")
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "❌ 방 삭제 실패: ${e.message}")
                }
        } catch (e: Exception) {
            Log.e(TAG, "❌ 방 삭제 예외: ${e.message}")
        }
    }


    // ========== 솔로/품앗이 시작 ==========
    fun setSoloInfo(searchKeyword: String, businessName: String, repeatCount: Int) {
        currentSearchKeyword = searchKeyword
        currentBusinessName = businessName
        soloRepeatCount = repeatCount
        currentSoloRepeat = 1
        Log.d(TAG, "솔로 설정: $searchKeyword / $businessName / ${repeatCount}회")
    }

    fun startPumasi(
        targets: List<Triple<String, String, String>>,
        myUserId: String,
        roomCode: String
    ) {
        currentUserId = myUserId
        pumasiRoomCode = roomCode
        macroQueue.clear()

        val myTarget = targets.find { it.third == myUserId }
        val otherTargets = targets.filter { it.third != myUserId }

        if (myTarget != null) {
            macroQueue.add(myTarget)
            macroQueue.addAll(otherTargets)
        } else {
            macroQueue.addAll(targets)
        }

        currentQueueIndex = 0
        isRunningPumasi = true

        startHeartbeat()
        startDisconnectCheck()

        FirebaseManager.updateMacroStatus(
            pumasiRoomCode,
            currentUserId,
            "running",
            currentQueueIndex + 1,
            macroQueue.size,
            if (macroQueue.isNotEmpty()) macroQueue[0].second else ""
        )

        if (macroQueue.isNotEmpty()) {
            processNextTarget()
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "품앗이 타겟이 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ========== 하트비트 시스템 ==========
    private fun startHeartbeat() {
        if (heartbeatHandler == null) {
            heartbeatHandler = Handler(Looper.getMainLooper())
        }

        heartbeatRunnable = object : Runnable {
            override fun run() {
                if (isRunningPumasi && pumasiRoomCode.isNotEmpty()) {
                    FirebaseManager.updateHeartbeat(pumasiRoomCode, currentUserId)
                    heartbeatHandler?.postDelayed(this, 10000)
                }
            }
        }

        heartbeatHandler?.post(heartbeatRunnable!!)
    }

    private fun stopHeartbeat() {
        heartbeatRunnable?.let {
            heartbeatHandler?.removeCallbacks(it)
        }
        heartbeatHandler = null
        heartbeatRunnable = null
    }

    private fun startDisconnectCheck() {
        if (disconnectCheckHandler == null) {
            disconnectCheckHandler = Handler(Looper.getMainLooper())
        }

        disconnectCheckRunnable = object : Runnable {
            override fun run() {
                if (isRunningPumasi && pumasiRoomCode.isNotEmpty()) {
                    FirebaseManager.checkDisconnectedUsers(pumasiRoomCode) { disconnectedUserIds ->
                        handleDisconnectedUsers(disconnectedUserIds)
                    }

                    disconnectCheckHandler?.postDelayed(this, 15000)
                }
            }
        }

        disconnectCheckHandler?.postDelayed(disconnectCheckRunnable!!, 15000)
    }

    private fun stopDisconnectCheck() {
        disconnectCheckRunnable?.let {
            disconnectCheckHandler?.removeCallbacks(it)
        }
        disconnectCheckHandler = null
        disconnectCheckRunnable = null
    }

    private fun handleDisconnectedUsers(disconnectedUserIds: List<String>) {
        if (disconnectedUserIds.isEmpty()) return

        val originalSize = macroQueue.size
        macroQueue.removeAll { (_, _, userId) ->
            disconnectedUserIds.contains(userId)
        }
        val removedCount = originalSize - macroQueue.size

        if (removedCount > 0) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(
                    this,
                    "⚠️ 이탈자 ${removedCount}명 감지!\n남은 타겟: ${macroQueue.size}개",
                    Toast.LENGTH_LONG
                ).show()
            }

            if (macroQueue.isEmpty()) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        this,
                        "⚠️ 모든 참가자가 이탈했습니다\n품앗이를 종료합니다",
                        Toast.LENGTH_LONG
                    ).show()
                }

                stopHeartbeat()
                stopDisconnectCheck()

                FirebaseManager.updateMacroStatus(
                    pumasiRoomCode,
                    currentUserId,
                    "disconnected",
                    0,
                    0,
                    "모두 이탈"
                )

                // ✅ 방 삭제 추가!
                if (pumasiRoomCode.isNotEmpty()) {
                    deleteRoomSafely(pumasiRoomCode)
                }

                serviceScope.launch {
                    closeAllAppsAndFinish()
                }
            }
        }
    }

    // ========== 품앗이 타겟 처리 ==========
    private fun processNextTarget() {
        if (currentQueueIndex >= macroQueue.size) {
            onMacroComplete()
            return
        }

        val (keyword, businessName, userId) = macroQueue[currentQueueIndex]
        val isMyself = userId == currentUserId

        Handler(Looper.getMainLooper()).post {
            val targetName = if (isMyself) "나" else userId
            Toast.makeText(
                this,
                "[${currentQueueIndex + 1}/${macroQueue.size}] $targetName 처리 중...",
                Toast.LENGTH_LONG
            ).show()
        }

        currentSearchKeyword = keyword
        currentBusinessName = businessName

        Handler(Looper.getMainLooper()).postDelayed({
            startPlaceTest()
        }, randomDelayMs(1800, 2200))
    }

    fun startPlaceTest() {
        isRunning = true

        Log.d(TAG, "🚀 매크로 시작!")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "✅ NOTP 매크로 시작!", Toast.LENGTH_SHORT).show()
        }

        macroJob = serviceScope.launch {
            try {
                toggleAirplaneMode()
            } catch (e: CancellationException) {
                Log.d(TAG, "❌ 매크로 취소됨")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@AutoClickService, "❌ 매크로 취소됨", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e(TAG, "❌ 매크로 오류", e)
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this@AutoClickService, "❌ 오류: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ========== Phase 1: 비행기 모드 ==========
    private suspend fun toggleAirplaneMode() {
        Log.d(TAG, "📶 Phase 1 시작")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "📶 Phase 1: 비행기 모드 시작", Toast.LENGTH_SHORT).show()
        }

        val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        startActivity(intent)

        delay(randomDelayMs(1800, 2200))
        turnOnAirplaneModeBySwitch()
    }

    private suspend fun turnOnAirplaneModeBySwitch() {
        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val switchNode = findSwitchByResourceId(rootNode)
                ?: findSwitchByDescription(rootNode, "사용 안 함")

            if (switchNode != null) {
                val isCurrentlyOff = !switchNode.isChecked

                if (isCurrentlyOff) {
                    Log.d(TAG, "🛫 비행기 모드 ON")
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "🛫 비행기 모드 ON (5%)", Toast.LENGTH_SHORT).show()
                    }

                    clickNode(switchNode)

                    val delayTime = randomDelay(6, 8)
                    delay(delayTime)

                    turnOffAirplaneModeBySwitch()

                } else {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "⚠️ 이미 ON 상태, OFF로 변경", Toast.LENGTH_SHORT).show()
                    }

                    clickNode(switchNode)

                    delay(randomDelayMs(1800, 2200))
                    turnOnAirplaneModeBySwitch()
                }

                rootNode.recycle()

            } else {
                rootNode.recycle()
                fallbackAirplaneModeToggle()
            }

        } else {
            fallbackAirplaneModeToggle()
        }
    }

    private suspend fun turnOffAirplaneModeBySwitch() {
        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val switchNode = findSwitchByResourceId(rootNode)
                ?: findSwitchByDescription(rootNode, "사용 중")

            if (switchNode != null) {
                val isCurrentlyOn = switchNode.isChecked

                if (isCurrentlyOn) {
                    clickNode(switchNode)

                    Log.d(TAG, "🛬 비행기 모드 OFF")
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "🛬 비행기 모드 OFF (10%)", Toast.LENGTH_SHORT).show()
                    }

                    delay(randomDelayMs(1800, 2200))
                    waitForDataModeEnabled()

                } else {
                    delay(1000)
                    turnOffAirplaneModeBySwitch()
                }

                rootNode.recycle()

            } else {
                rootNode.recycle()
                delay(randomDelayMs(1800, 2200))
                waitForDataModeEnabled()
            }

        } else {
            delay(randomDelayMs(1800, 2200))
            waitForDataModeEnabled()
        }
    }

    private suspend fun waitForDataModeEnabled() {
        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val switchNode = findSwitchByResourceId(rootNode)
                ?: findSwitchByDescription(rootNode, "사용 안 함")

            if (switchNode != null && !switchNode.isChecked) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ 데이터 모드 복귀 완료", Toast.LENGTH_SHORT).show()
                }

                rootNode.recycle()

                delay(3000)
                finishAirplaneMode()

            } else {
                rootNode.recycle()
                delay(1000)
                waitForDataModeEnabled()
            }

        } else {
            delay(3000)
            finishAirplaneMode()
        }
    }

    private fun findSwitchByResourceId(rootNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val resourceId = "com.android.settings:id/sesl_switchbar_switch"
        return findNodeByResourceIdRecursive(rootNode, resourceId)
    }

    private fun findSwitchByDescription(rootNode: AccessibilityNodeInfo, description: String): AccessibilityNodeInfo? {
        return findSwitchByDescRecursive(rootNode, description)
    }

    private fun findSwitchByDescRecursive(node: AccessibilityNodeInfo, description: String): AccessibilityNodeInfo? {
        val className = node.className?.toString() ?: ""
        val nodeDesc = node.contentDescription?.toString() ?: ""

        if ((className.contains("Switch") || className.contains("Toggle")) &&
            nodeDesc.contains(description, ignoreCase = true)) {
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                val result = findSwitchByDescRecursive(child, description)
                if (result != null) {
                    child.recycle()
                    return result
                }
                child.recycle()
            }
        }

        return null
    }

    private suspend fun fallbackAirplaneModeToggle() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "⚠️ Switch 못 찾음, 좌표 사용", Toast.LENGTH_SHORT).show()
        }

        val switchX = (screenWidth * 0.5).toInt()
        val switchY = (screenHeight * 0.167).toInt()

        performClick(switchX, switchY)

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🛫 비행기 모드 ON (5%)", Toast.LENGTH_SHORT).show()
        }

        val delayTime = randomDelay(7, 9)
        delay(delayTime)

        performClick(switchX, switchY)

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🛬 비행기 모드 OFF (10%)", Toast.LENGTH_SHORT).show()
        }

        delay(randomDelayMs(1800, 2200))

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "✅ Phase 1 완료 (15%)", Toast.LENGTH_SHORT).show()
        }

        delay(3000)
        finishAirplaneMode()
    }

    private suspend fun finishAirplaneMode() {
        Log.d(TAG, "✅ Phase 1 완료")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "✅ Phase 1 완료 (15%)", Toast.LENGTH_SHORT).show()
        }

        performGlobalAction(GLOBAL_ACTION_BACK)

        delay(2000)
        launchNaverAndClearCache()
    }

    // ========== Phase 2: 캐시 삭제 ==========
    private suspend fun launchNaverAndClearCache() {
        Log.d(TAG, "🗑️ Phase 2 시작")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🗑️ Phase 2: 캐시 삭제 시작", Toast.LENGTH_SHORT).show()
        }

        try {
            val intent = packageManager.getLaunchIntentForPackage("com.nhn.android.search")
            if (intent != null) {
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                startActivity(intent)
            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "❌ 네이버 앱 없음", Toast.LENGTH_SHORT).show()
                }
                return
            }

            delay(randomDelayMs(3000, 4000))

            if (!waitForNaverHome()) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "❌ 네이버 로딩 실패", Toast.LENGTH_SHORT).show()
                }
                return
            }

            delay(randomDelayMs(5000, 7000))

            var shortcutSuccess = false

            for (attempt in 1..5) {
                Log.d(TAG, "🔍 바로가기 클릭 시도 ${attempt}/5")

                if (!clickShortcut()) {
                    Log.d(TAG, "⚠️ 바로가기 못 찾음 (${attempt}/5)")
                    delay(randomDelayMs(1000, 2000))
                    continue
                }

                Log.d(TAG, "✅ 바로가기 클릭 성공!")

                delay(randomDelayMs(1000, 2000))

                if (waitForShortcutPage()) {
                    shortcutSuccess = true
                    break
                } else {
                    delay(randomDelayMs(500, 1000))
                    performGlobalAction(GLOBAL_ACTION_BACK)

                    delay(randomDelayMs(1000, 2000))
                }
            }

            if (!shortcutSuccess) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "❌ 바로가기 진입 실패", Toast.LENGTH_SHORT).show()
                }
                return
            }

            delay(randomDelayMs(1000, 2000))

            if (!clickSettings()) return

            delay(randomDelayMs(1000, 3000))

            if (!waitForSettingsPage()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickCacheDelete()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickConfirm()) return

            delay(randomDelayMs(2000, 4000))

            if (!clickInternetHistory()) return

            delay(randomDelayMs(1000, 2000))

            if (!waitForInternetHistoryPage()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickVisitUrlDelete()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickFullDelete()) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 방문 기록 없음 (건너뛰기)", Toast.LENGTH_SHORT).show()
                }
            }

            delay(randomDelayMs(1000, 2000))

            if (!clickExternalCookieDelete()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickDeleteButton()) return

            delay(randomDelayMs(2000, 3000))

            clickBackButton()

            delay(randomDelayMs(1500, 2500))

            clickBackButton()

            delay(randomDelayMs(1500, 2500))

            Log.d(TAG, "✅ Phase 2 완료")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅ Phase 2 완료 (38%)", Toast.LENGTH_SHORT).show()
            }

            clickAllTabsOpen()

        } catch (e: Exception) {
            Log.e(TAG, "❌ Phase 2 오류", e)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "❌ Phase 2 오류: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ========== Phase 2 헬퍼 함수들 ==========

    private suspend fun waitForNaverHome(): Boolean {
        val maxAttempts = 30
        for (i in 1..maxAttempts) {
            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                delay(500)
                continue
            }

            var found = false

            try {
                found = findNodeByTextExact(rootNode, "홈") != null ||
                        findNodeByTextExact(rootNode, "투데이") != null ||
                        findNodeByTextExact(rootNode, "클립") != null ||
                        findNodeByTextExact(rootNode, "마이") != null
            } finally {
                rootNode.recycle()
            }

            if (found) return true

            delay(500)
        }

        return false
    }

    private suspend fun clickShortcut(): Boolean {
        val rootNode = rootInActiveWindow

        if (rootNode == null) {
            Log.d(TAG, "❌ rootInActiveWindow null")
            return false
        }

        var bounds: Rect? = null

        try {
            val node = findNodeByResourceIdRecursive(
                rootNode,
                "com.nhn.android.search:id/slideMenuView"
            )

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                val width = bounds.width()
                val height = bounds.height()

                Log.d(TAG, "✅ slideMenuView 발견: ${bounds.toShortString()}")
                Log.d(TAG, "📏 크기: ${width}x${height}")

                if (node != rootNode) {
                    node.recycle()
                }
            } else {
                Log.d(TAG, "❌ slideMenuView 못 찾음")
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null) {
            return false
        }

        val width = bounds.width()
        val height = bounds.height()

        if (width == 0 || height == 0) {
            Log.e(TAG, "❌ Bounds가 0x0! 클릭 불가")
            return false
        }

        if (width < 50 || height < 50) {
            Log.d(TAG, "⚠️ 작은 버튼 (${width}x${height}), 중심점 클릭")
            performClick(bounds.centerX(), bounds.centerY())
            return true
        }

        performClickInBounds(bounds)
        return true
    }

    private fun clickBackButton(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByResourceIdRecursive(
                rootNode,
                "com.nhn.android.search:id/TitleBackButton"
            )

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)
                Log.d(TAG, "✅ 뒤로가기 버튼: ${bounds.toShortString()}")

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private suspend fun waitForShortcutPage(): Boolean {
        val maxAttempts = 10
        for (i in 1..maxAttempts) {
            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                delay(500)
                continue
            }

            var found1 = false
            var found2 = false

            try {
                found1 = findNodeByTextExact(rootNode, "펼쳐보기") != null
                found2 = findNodeByTextExact(rootNode, "편집") != null
            } finally {
                rootNode.recycle()
            }

            if (found1 && found2) return true

            delay(500)
        }

        return false
    }

    private fun clickSettings(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByResourceIdRecursive(
                rootNode,
                "com.nhn.android.search:id/headerSettingIconView"
            )

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)
                Log.d(TAG, "✅ 설정 버튼: ${bounds.toShortString()}")

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private suspend fun waitForSettingsPage(): Boolean {
        val maxAttempts = 15
        for (i in 1..maxAttempts) {
            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                delay(500)
                continue
            }

            var found1 = false
            var found2 = false

            try {
                found1 = findNodeByTextExact(rootNode, "캐시 삭제") != null
                found2 = findNodeByTextExact(rootNode, "인터넷 사용 기록") != null
            } finally {
                rootNode.recycle()
            }

            if (found1 && found2) return true

            delay(500)
        }

        return false
    }

    private fun clickCacheDelete(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByTextExact(rootNode, "캐시 삭제")

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)
                Log.d(TAG, "✅ 캐시 삭제: ${bounds.toShortString()}")

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private fun clickConfirm(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByTextExact(rootNode, "확인")

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private fun clickInternetHistory(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByTextExact(rootNode, "인터넷 사용 기록")

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private suspend fun waitForInternetHistoryPage(): Boolean {
        val maxAttempts = 15
        for (i in 1..maxAttempts) {
            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                delay(500)
                continue
            }

            var found = false

            try {
                found = findNodeByTextExact(rootNode, "방문 URL 기록 삭제") != null ||
                        findNodeByTextExact(rootNode, "외부 쿠키 삭제") != null ||
                        findNodeByTextContains(rootNode, "방문 기록") != null ||
                        findNodeByTextContains(rootNode, "쿠키") != null
            } finally {
                rootNode.recycle()
            }

            if (found) return true

            delay(500)
        }

        return false
    }

    private fun clickVisitUrlDelete(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByTextExact(rootNode, "방문 URL 기록 삭제")

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private fun clickFullDelete(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        val allNodes = mutableListOf<AccessibilityNodeInfo>()

        try {
            findAllNodesByTextExact(rootNode, "전체 삭제", allNodes)

            if (allNodes.isEmpty()) {
                return false
            }

            var targetNode: AccessibilityNodeInfo? = null
            var targetBounds: Rect? = null

            for (node in allNodes) {
                val parent = node.parent
                if (parent != null) {
                    val parentText = parent.text?.toString() ?: ""
                    val shouldExclude = parentText.contains("방문 기록이 전체 삭제됩니다")

                    if (!shouldExclude) {
                        targetNode = node
                        targetBounds = Rect()
                        node.getBoundsInScreen(targetBounds)
                        parent.recycle()
                        break
                    }
                    parent.recycle()
                }
            }

            allNodes.forEach {
                if (it != targetNode && it != rootNode) {
                    try {
                        it.recycle()
                    } catch (e: IllegalStateException) {
                        // 이미 recycle됨
                    }
                }
            }

            if (targetNode == null || targetBounds == null) {
                return false
            }

            Log.d(TAG, "✅ 전체 삭제 버튼: ${targetBounds.toShortString()}")

            if (targetBounds.width() == 0 || targetBounds.height() == 0) {
                return false
            }

            performClickInBounds(targetBounds)
            return true

        } finally {
            rootNode.recycle()
        }
    }

    private fun clickExternalCookieDelete(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByTextExact(rootNode, "외부 쿠키 삭제")

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private fun clickDeleteButton(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        val allNodes = mutableListOf<AccessibilityNodeInfo>()

        try {
            findAllNodesByTextExact(rootNode, "삭제", allNodes)

            if (allNodes.isEmpty()) {
                return false
            }

            val excludeTexts = listOf(
                "외부 쿠키 삭제",
                "브라우저에 저장된 사용자 정보와 입력했던 텍스트 정보가 삭제됩니다",
                "삭제하시겠습니까"
            )

            var targetNode: AccessibilityNodeInfo? = null
            var targetBounds: Rect? = null

            for (node in allNodes) {
                val parent = node.parent
                val nodeText = node.text?.toString() ?: ""

                if (parent != null) {
                    val parentText = parent.text?.toString() ?: ""

                    val isExcluded = excludeTexts.any { exclude ->
                        parentText.contains(exclude) || nodeText.contains(exclude)
                    }

                    if (!isExcluded) {
                        targetNode = node
                        targetBounds = Rect()
                        node.getBoundsInScreen(targetBounds)
                        parent.recycle()
                        break
                    }
                    parent.recycle()
                } else {
                    val isExcluded = excludeTexts.any { exclude ->
                        nodeText.contains(exclude)
                    }

                    if (!isExcluded) {
                        targetNode = node
                        targetBounds = Rect()
                        node.getBoundsInScreen(targetBounds)
                        break
                    }
                }
            }

            allNodes.forEach {
                if (it != targetNode && it != rootNode) {
                    try {
                        it.recycle()
                    } catch (e: IllegalStateException) {
                        // 이미 recycle됨
                    }
                }
            }

            if (targetNode == null || targetBounds == null) {
                return false
            }

            Log.d(TAG, "✅ 삭제 버튼: ${targetBounds.toShortString()}")

            if (targetBounds.width() == 0 || targetBounds.height() == 0) {
                return false
            }

            performClickInBounds(targetBounds)
            return true

        } finally {
            rootNode.recycle()
        }
    }

    // ========== Phase 3: 탭 정리 ==========
    private suspend fun clickAllTabsOpen() {
        try {
            Log.d(TAG, "📑 Phase 3 시작")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "📑 Phase 3: 탭 정리 시작", Toast.LENGTH_SHORT).show()
            }

            delay(randomDelayMs(1000, 2000))

            if (!clickAllTabsOpenButton()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickCloseAll()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickCloseAllConfirm()) return

            delay(randomDelayMs(1000, 2000))

            if (!clickDone()) return

            delay(randomDelayMs(1000, 2000))

            performGlobalAction(GLOBAL_ACTION_BACK)

            delay(randomDelayMs(1000, 2000))

            Log.d(TAG, "✅ Phase 3 완료")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅ Phase 3 완료 (52%)", Toast.LENGTH_SHORT).show()
            }

            clickSearchBar()

        } catch (e: Exception) {
            Log.e(TAG, "❌ Phase 3 오류", e)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "❌ Phase 3 실패", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun clickAllTabsOpenButton(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByResourceIdRecursive(
                rootNode,
                "com.nhn.android.search:id/headerOpenPageIconView"
            )

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private fun clickCloseAll(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByTextExact(rootNode, "모두 닫기")

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    private fun clickCloseAllConfirm(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        val allNodes = mutableListOf<AccessibilityNodeInfo>()

        try {
            findAllNodesByTextExact(rootNode, "모두 닫기", allNodes)

            if (allNodes.isEmpty()) {
                return false
            }

            var targetNode: AccessibilityNodeInfo? = null
            var targetBounds: Rect? = null

            for (node in allNodes) {
                val parent = node.parent
                if (parent != null) {
                    val parentText = parent.text?.toString() ?: ""
                    val shouldExclude = parentText.contains("페이지를 모두 닫으시겠습니까")

                    if (!shouldExclude) {
                        targetNode = node
                        targetBounds = Rect()
                        node.getBoundsInScreen(targetBounds)
                        parent.recycle()
                        break
                    }
                    parent.recycle()
                }
            }

            allNodes.forEach {
                if (it != targetNode && it != rootNode) {
                    try {
                        it.recycle()
                    } catch (e: IllegalStateException) {
                        // 이미 recycle됨
                    }
                }
            }

            if (targetNode == null || targetBounds == null) {
                return false
            }

            if (targetBounds.width() == 0 || targetBounds.height() == 0) {
                return false
            }

            performClickInBounds(targetBounds)
            return true

        } finally {
            rootNode.recycle()
        }
    }

    private fun clickDone(): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var bounds: Rect? = null

        try {
            val node = findNodeByTextExact(rootNode, "완료")

            if (node != null) {
                bounds = Rect()
                node.getBoundsInScreen(bounds)

                if (node != rootNode) {
                    node.recycle()
                }
            }
        } finally {
            rootNode.recycle()
        }

        if (bounds == null || bounds.width() == 0 || bounds.height() == 0) {
            return false
        }

        performClickInBounds(bounds)
        return true
    }

    // ========== Phase 4: 검색 및 플레이스 ==========

    private suspend fun clickSearchBar() {
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🔍 Phase 4: 검색창 활성화 시작")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🔍 검색창 활성화 중 (52%)", Toast.LENGTH_SHORT).show()
        }

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 1단계: 검색창 클릭 (searchBarRootView)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val searchBarNode = findNodeByResourceIdRecursive(
                rootNode,
                "com.nhn.android.search:id/searchBarRootView"
            )

            if (searchBarNode != null) {
                Log.d(TAG, "✅ 검색창 발견!")

                val bounds = Rect()
                searchBarNode.getBoundsInScreen(bounds)

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "🖱️ 검색창 클릭!", Toast.LENGTH_SHORT).show()
                }

                Log.d(TAG, "🖱️ 검색창 클릭")
                performClickInBounds(bounds)

                if (searchBarNode != rootNode) {
                    searchBarNode.recycle()
                }
            } else {
                Log.d(TAG, "⚠️ 검색창 못 찾음")
            }
            rootNode.recycle()
        }

        // ✅ 검색창 클릭 후 대기 (2~3초)
        val delayAfterClick = randomDelayMs(2000, 3000)
        Log.d(TAG, "⏳ 검색창 클릭 후 대기: ${delayAfterClick}ms")
        delay(delayAfterClick)

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 2단계: "전체삭제" 찾아서 클릭 (최대 5번)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        var deleteButtonFound = false

        for (attempt in 1..5) {
            Log.d(TAG, "🔍 '전체삭제' 검색 시도 ${attempt}/5")

            delay(800)

            val rootNode2 = rootInActiveWindow
            if (rootNode2 == null) {
                Log.d(TAG, "❌ rootNode null (${attempt}/5)")
                continue
            }

            val deleteButtonNode = findNodeByTextExact(rootNode2, "전체삭제")

            if (deleteButtonNode != null) {
                Log.d(TAG, "✅ '전체삭제' 버튼 발견! (${attempt}번째 시도)")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ 최근 검색어 삭제 중...", Toast.LENGTH_SHORT).show()
                }

                Log.d(TAG, "🖱️ '전체삭제' 클릭")
                clickNode(deleteButtonNode)

                if (deleteButtonNode != rootNode2) {
                    deleteButtonNode.recycle()
                }
                rootNode2.recycle()

                deleteButtonFound = true
                break

            } else {
                Log.d(TAG, "❌ '전체삭제' 못 찾음 (${attempt}/5)")
                rootNode2.recycle()
            }
        }

        if (!deleteButtonFound) {
            Log.d(TAG, "ℹ️ 최근 검색어 없음 (건너뛰기)")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "ℹ️ 최근 검색어 없음", Toast.LENGTH_SHORT).show()
            }
        } else {
            // ✅ "전체삭제" 클릭 후 대기 (1~2초)
            val delayBeforeConfirm = randomDelayMs(1000, 2000)
            Log.d(TAG, "⏳ 확인 버튼 대기: ${delayBeforeConfirm}ms")
            delay(delayBeforeConfirm)

            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            // 3단계: "확인" 버튼 클릭 (최대 5번)
            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            var confirmButtonClicked = false

            for (attempt in 1..5) {
                Log.d(TAG, "🔍 '확인' 검색 시도 ${attempt}/5")

                delay(500)

                val rootNode3 = rootInActiveWindow
                if (rootNode3 == null) {
                    Log.d(TAG, "❌ rootNode null (${attempt}/5)")
                    continue
                }

                val confirmButtonNode = findNodeByTextExact(rootNode3, "확인")

                if (confirmButtonNode != null) {
                    Log.d(TAG, "✅ '확인' 버튼 발견! (${attempt}번째 시도)")

                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✅ 확인 클릭!", Toast.LENGTH_SHORT).show()
                    }

                    Log.d(TAG, "🖱️ '확인' 클릭")
                    clickNode(confirmButtonNode)

                    if (confirmButtonNode != rootNode3) {
                        confirmButtonNode.recycle()
                    }
                    rootNode3.recycle()

                    confirmButtonClicked = true
                    break

                } else {
                    Log.d(TAG, "❌ '확인' 못 찾음 (${attempt}/5)")
                    rootNode3.recycle()
                }
            }

            if (!confirmButtonClicked) {
                Log.d(TAG, "⚠️ '확인' 버튼 못 찾음 (건너뛰기)")
            }

            // ✅ 확인 클릭 후 대기 (1초)
            delay(1000)
        }

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 4단계: EditText 찾아서 키워드 입력 (최대 10번)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        var editTextFound = false

        for (attempt in 1..10) {
            Log.d(TAG, "🔍 EditText 검색 시도 ${attempt}/10")

            delay(1000)

            val rootNode4 = rootInActiveWindow
            if (rootNode4 == null) {
                Log.d(TAG, "❌ rootNode null (${attempt}/10)")
                continue
            }

            val editTextNode = findNodeByResourceIdRecursive(
                rootNode4,
                "com.nhn.android.search.InAppBrowser:id/search_window_edit"
            )

            if (editTextNode != null) {
                Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━")
                Log.d(TAG, "✅✅✅ EditText 발견! (${attempt}번째 시도) ✅✅✅")
                Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ EditText 발견!", Toast.LENGTH_SHORT).show()
                }

                delay(500)

                // ✅ 키워드 입력
                Log.d(TAG, "📝 키워드 입력 시작: $currentSearchKeyword")

                val arguments = Bundle()
                arguments.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    currentSearchKeyword
                )
                val success = editTextNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)

                Log.d(TAG, "📝 ACTION_SET_TEXT 결과: $success")

                if (editTextNode != rootNode4) {
                    editTextNode.recycle()
                }
                rootNode4.recycle()

                editTextFound = true

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ 검색어 입력 완료!", Toast.LENGTH_SHORT).show()
                }

                delay(1500)

                Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                Log.d(TAG, "✅ clickSearchBar() 완료")
                Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

                // ✅ pressEnter() 호출
                pressEnter()
                return

            } else {
                Log.d(TAG, "❌ EditText 못 찾음 (${attempt}/10)")
                rootNode4.recycle()

                if (attempt % 3 == 0 && attempt < 10) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            this,
                            "⏳ EditText 로딩 중... (${attempt}/10)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        // ❌ 10초 타임아웃
        Log.e(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.e(TAG, "❌❌❌ EditText 10초 타임아웃! ❌❌❌")
        Log.e(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "❌ 검색창 감지 실패", Toast.LENGTH_SHORT).show()
        }

        closeAllAppsAndFinish()
    }

    private suspend fun pressEnter() {
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🔍 pressEnter() 시작")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🔍 검색 버튼 클릭 (56%)", Toast.LENGTH_SHORT).show()
        }

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 1단계: 검색 버튼 클릭 (최대 5번 재시도)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        var searchButtonClicked = false

        for (attempt in 1..5) {
            Log.d(TAG, "🔍 검색 버튼 검색 시도 ${attempt}/5")

            delay(500)

            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                Log.d(TAG, "❌ rootNode null (${attempt}/5)")
                continue
            }

            val searchButton = findNodeByResourceIdRecursive(
                rootNode,
                "com.nhn.android.search.InAppBrowser:id/search_window_search_button"
            )

            if (searchButton != null) {
                Log.d(TAG, "✅ 검색 버튼 발견! (${attempt}번째 시도)")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ 검색 버튼 클릭!", Toast.LENGTH_SHORT).show()
                }

                // ⭐ 범위 내 랜덤 클릭
                val bounds = Rect()
                searchButton.getBoundsInScreen(bounds)

                Log.d(TAG, "🖱️ 검색 버튼 랜덤 클릭 실행")
                performClickInBounds(bounds)

                if (searchButton != rootNode) {
                    searchButton.recycle()
                }
                rootNode.recycle()

                searchButtonClicked = true
                break

            } else {
                Log.d(TAG, "❌ 검색 버튼 못 찾음 (${attempt}/5)")
                rootNode.recycle()
            }
        }

        if (!searchButtonClicked) {
            Log.d(TAG, "⚠️ 검색 버튼 5번 재시도 실패")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 검색 버튼 못 찾음", Toast.LENGTH_SHORT).show()
            }

            // ✅ 실패 시에도 다음 단계 진행
        }

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 2단계: 검색 결과 로딩 대기 (4~6초)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        val searchDelay = randomDelayMs(4000, 6000)
        Log.d(TAG, "⏳ 검색 결과 로딩 대기: ${searchDelay}ms")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "⏳ 검색 결과 로딩 중 (4~6초)...", Toast.LENGTH_SHORT).show()
        }

        delay(searchDelay)

        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "✅ pressEnter() 완료")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        // ✅ clickPlace() 호출
        clickPlace()
    }

    private suspend fun clickPlace() {
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🎯 clickPlace() 시작")
        Log.d(TAG, "   - 검색 키워드: $currentSearchKeyword")
        Log.d(TAG, "   - 업체명: $currentBusinessName")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🎯 플레이스 영역 검색 중...", Toast.LENGTH_SHORT).show()
        }

        // ⭐ 초기 딜레이 제거 (이미 pressEnter에서 4~6초 대기했음)

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 1단계: "펼쳐서 더보기" 클릭 (최대 5번 재시도)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        Log.d(TAG, "🔍 1단계: '펼쳐서 더보기' 검색 시작")

        var expandButtonClicked = false
        val maxExpandAttempts = 5

        for (attempt in 1..maxExpandAttempts) {
            Log.d(TAG, "🔍 '펼쳐서 더보기' 검색 시도 ${attempt}/${maxExpandAttempts}")

            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                Log.d(TAG, "⚠️ rootNode null (${attempt}/${maxExpandAttempts})")
                delay(1000)
                continue
            }

            val expandButtonNode = findNodeByText(rootNode, "펼쳐서 더보기")

            if (expandButtonNode != null) {
                Log.d(TAG, "✅ '펼쳐서 더보기' 발견! (${attempt}번째 시도)")

                // ✅ 발견 후 3~5초 랜덤 대기
                val waitBeforeClick = randomDelayMs(3000, 5000)
                Log.d(TAG, "⏳ 클릭 전 안정화 대기: ${waitBeforeClick}ms")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ '펼쳐서 더보기' 발견! 대기 중...", Toast.LENGTH_SHORT).show()
                }

                delay(waitBeforeClick)

                // ✅ 클릭
                Log.d(TAG, "🖱️ '펼쳐서 더보기' 클릭 실행")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "🖱️ '펼쳐서 더보기' 클릭!", Toast.LENGTH_SHORT).show()
                }

                clickNode(expandButtonNode)
                expandButtonNode.recycle()
                rootNode.recycle()

                expandButtonClicked = true

                val expandDelay = randomDelayMs(2000, 3000)
                Log.d(TAG, "⏳ 펼침 후 대기: ${expandDelay}ms")
                delay(expandDelay)

                break

            } else {
                Log.d(TAG, "❌ '펼쳐서 더보기' 못 찾음 (${attempt}/${maxExpandAttempts})")
                rootNode.recycle()

                if (attempt < maxExpandAttempts) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            this,
                            "⏳ '펼쳐서 더보기' 로딩 중... (${attempt}/${maxExpandAttempts})",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    delay(1000)
                }
            }
        }

        if (!expandButtonClicked) {
            Log.d(TAG, "ℹ️ '펼쳐서 더보기' 없음 (바로 목록 표시)")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "ℹ️ '펼쳐서 더보기' 없음", Toast.LENGTH_SHORT).show()
            }
        }

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 2단계: "키워드 더보기" 클릭 (최대 10번 재시도)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        val moreButtonText = "$currentSearchKeyword 더보기"
        Log.d(TAG, "🔍 2단계: '$moreButtonText' 검색 시작")

        var moreButtonClicked = false
        val maxMoreAttempts = 10

        for (attempt in 1..maxMoreAttempts) {
            Log.d(TAG, "🔍 '$moreButtonText' 검색 시도 ${attempt}/${maxMoreAttempts}")

            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                Log.d(TAG, "⚠️ rootNode null (${attempt}/${maxMoreAttempts})")
                delay(1000)
                continue
            }

            val moreButtonNode = findNodeByText(rootNode, moreButtonText)

            if (moreButtonNode != null) {
                Log.d(TAG, "✅ '$moreButtonText' 발견! (${attempt}번째 시도)")

                // ✅ 발견 후 3~5초 랜덤 대기
                val waitBeforeClick = randomDelayMs(3000, 5000)
                Log.d(TAG, "⏳ 클릭 전 안정화 대기: ${waitBeforeClick}ms")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ '$moreButtonText' 발견! 대기 중...", Toast.LENGTH_SHORT).show()
                }

                delay(waitBeforeClick)

                // ✅ 클릭
                Log.d(TAG, "🖱️ '$moreButtonText' 클릭 실행")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "🖱️ '$moreButtonText' 클릭!", Toast.LENGTH_SHORT).show()
                }

                clickNode(moreButtonNode)
                moreButtonNode.recycle()
                rootNode.recycle()

                moreButtonClicked = true

                val delayAfterClick = randomDelayMs(3000, 5000)
                Log.d(TAG, "⏳ 목록 페이지 로딩 대기: ${delayAfterClick}ms")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⏳ 목록 페이지 로딩 중...", Toast.LENGTH_SHORT).show()
                }

                delay(delayAfterClick)

                Log.d(TAG, "✅ 목록 페이지 진입 완료!")
                Log.d(TAG, "🔍 업체명 검색 시작: $currentBusinessName")

                swipeAttempts = 0
                findAndClickBusinessName()
                return

            } else {
                Log.d(TAG, "❌ '$moreButtonText' 못 찾음 (${attempt}/${maxMoreAttempts})")
                rootNode.recycle()

                if (attempt < maxMoreAttempts) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            this,
                            "⏳ '$moreButtonText' 로딩 중... (${attempt}/${maxMoreAttempts})",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    delay(1000)
                }
            }
        }

        if (!moreButtonClicked) {
            Log.d(TAG, "⚠️ '$moreButtonText' 10초 타임아웃")
        }

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 3단계: Fallback (화면 중앙 랜덤 클릭)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        Log.d(TAG, "⚠️ Fallback 모드 진입")
        clickScreenCenterFallback()
    }

    private suspend fun clickScreenCenterFallback() {
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🎯 Fallback: 화면 중앙 랜덤 클릭")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        val centerX = screenWidth / 2
        val minX = (centerX - 400).coerceAtLeast(0)
        val maxX = (centerX + 400).coerceAtMost(screenWidth)

        val minY = (screenHeight * 0.4).toInt()
        val maxY = (screenHeight * 0.7).toInt()

        val clickX = Random.nextInt(minX, maxX + 1)
        val clickY = Random.nextInt(minY, maxY + 1)

        Log.d(TAG, "🎯 랜덤 클릭 좌표: ($clickX, $clickY)")
        Log.d(TAG, "   - X 범위: $minX ~ $maxX")
        Log.d(TAG, "   - Y 범위: $minY ~ $maxY")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🎯 화면 랜덤 클릭: ($clickX, $clickY)", Toast.LENGTH_SHORT).show()
        }

        performClick(clickX, clickY)

        // ✅ 클릭 후 대기 시간 증가 (5~7초)
        val delayAfterClick = randomDelayMs(5000, 7000)
        Log.d(TAG, "⏳ 클릭 후 대기: ${delayAfterClick}ms")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "⏳ 페이지 로딩 중 (5~7초)...", Toast.LENGTH_SHORT).show()
        }

        delay(delayAfterClick)

        Log.d(TAG, "🔍 '목록보기' 버튼 검색 시작")
        findAndClickListView()
    }

    private suspend fun findAndClickListView() {
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "📋 findAndClickListView() 시작")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        // ✅ 최대 10번 재시도 (총 10초 대기)
        val maxAttempts = 10
        var attempt = 0

        while (attempt < maxAttempts) {
            attempt++

            Log.d(TAG, "🔍 '목록보기' 검색 시도 ${attempt}/${maxAttempts}")

            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                Log.d(TAG, "⚠️ rootNode null (${attempt}/${maxAttempts})")
                delay(1000)
                continue
            }

            val listViewNode = findNodeByText(rootNode, "목록보기")

            if (listViewNode != null) {
                Log.d(TAG, "✅ '목록보기' 버튼 발견! (${attempt}번째 시도)")

                // ✅ 발견 후 3~5초 랜덤 대기
                val waitBeforeClick = randomDelayMs(3000, 5000)
                Log.d(TAG, "⏳ 클릭 전 안정화 대기: ${waitBeforeClick}ms")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ '목록보기' 발견! 대기 중...", Toast.LENGTH_SHORT).show()
                }

                delay(waitBeforeClick)

                // ✅ 클릭
                Log.d(TAG, "🖱️ '목록보기' 클릭 실행")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "🖱️ 목록보기 클릭! (62%)", Toast.LENGTH_SHORT).show()
                }

                clickNode(listViewNode)
                listViewNode.recycle()
                rootNode.recycle()

                val delayAfterClick = randomDelayMs(1500, 2500)
                Log.d(TAG, "⏳ 목록보기 클릭 후 대기: ${delayAfterClick}ms")
                delay(delayAfterClick)

                Log.d(TAG, "🔍 업체명 검색 시작: $currentBusinessName")
                swipeAttempts = 0
                findAndClickBusinessName()
                return

            } else {
                Log.d(TAG, "❌ '목록보기' 못 찾음 (${attempt}/${maxAttempts})")
                rootNode.recycle()

                // ✅ 10번째 시도가 아니면 1초 대기 후 재시도
                if (attempt < maxAttempts) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            this,
                            "⏳ 목록보기 로딩 대기 중... (${attempt}/${maxAttempts})",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    delay(1000)
                }
            }
        }

        // ✅ 10번 시도 후에도 못 찾으면
        Log.d(TAG, "⚠️ '목록보기' 10초 타임아웃")
        Log.d(TAG, "ℹ️ 바로 업체명 검색 시도")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "⚠️ 목록보기 없음, 바로 검색 시도", Toast.LENGTH_SHORT).show()
        }

        swipeAttempts = 0
        findAndClickBusinessName()
    }

    private suspend fun findAndClickBusinessName() {
        val rootNode = rootInActiveWindow ?: return
        val businessNode = findNodeByText(rootNode, currentBusinessName)

        if (businessNode != null) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅ 업체명 발견: $currentBusinessName (64%)", Toast.LENGTH_SHORT).show()
            }

            clickNode(businessNode)
            businessNode.recycle()
            rootNode.recycle()

            delay(randomDelayMs(3000, 6000))

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✓ 플레이스 페이지 로딩 완료 (66%)", Toast.LENGTH_SHORT).show()
            }

            val delayTime = randomDelay(3, 6)
            delay(delayTime)

            startPlaceStay()

        } else {
            rootNode.recycle()

            if (swipeAttempts < maxSwipeAttempts) {
                swipeAttempts++

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        this,
                        "🔍 업체 검색 중... (${swipeAttempts}/$maxSwipeAttempts)",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                performRapidScrollWithSearch()

            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "❌ 업체명을 찾을 수 없습니다", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private suspend fun performRapidScrollWithSearch() {
        val burstCount = Random.nextInt(5, 8)

        for (i in 1..burstCount) {
            val centerX = screenWidth / 2
            val startY = (screenHeight * 0.6).toInt()
            val endY = (screenHeight * 0.4).toInt()

            performSwipe(centerX, startY, centerX, endY, 200)

            delay(randomDelayMs(150, 250))

            if (i % 3 == 0) {
                val rootNode = rootInActiveWindow
                if (rootNode != null) {
                    val businessNode = findNodeByText(rootNode, currentBusinessName)

                    if (businessNode != null) {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(
                                this,
                                "✅ 조기 발견! (${i}/$burstCount 스크롤)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }

                        clickNode(businessNode)
                        businessNode.recycle()
                        rootNode.recycle()

                        delay(randomDelayMs(3000, 6000))

                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(
                                this,
                                "✓ 플레이스 페이지 로딩 완료 (66%)",
                                Toast.LENGTH_SHORT
                            ).show()
                        }

                        val delayTime = randomDelay(3, 6)
                        delay(delayTime)

                        startPlaceStay()
                        return
                    }

                    rootNode.recycle()
                }
            }
        }

        delay(randomDelayMs(300, 500))

        findAndClickBusinessName()
    }

    // ========== Phase 5: 6개 탭 체류 ==========

    private suspend fun startPlaceStay() {
        Log.d(TAG, "🎯 Phase 5 시작")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🎯 플레이스 체류 시작! (68%)", Toast.LENGTH_LONG).show()
        }

        val tabs = mutableListOf("소식", "사진", "지도", "주변", "리뷰", "홈-정보")
        tabs.shuffle()

        val initialDelay = randomDelay(7, 12)
        delay(initialDelay)

        // ⭐ 실패한 탭 추적 리스트
        val failedTabs = mutableListOf<String>()

        executeTabsSequentially(tabs, 0, failedTabs)
    }

    /**
     * ⭐ 수정: failedTabs 파라미터 추가
     */
    private suspend fun executeTabsSequentially(
        tabs: List<String>,
        index: Int,
        failedTabs: MutableList<String>
    ) {
        if (index >= tabs.size) {
            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            // ⭐ 모든 탭 완료 후 실패한 탭 재시도
            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            if (failedTabs.isNotEmpty()) {
                Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
                Log.d(TAG, "⚠️ 실패한 탭 재시도: ${failedTabs.joinToString(", ")}")
                Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(
                        this,
                        "⚠️ 실패한 탭 재시도 중... (${failedTabs.size}개)",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                // ✅ 실패한 탭만 재시도
                retryFailedTabs(failedTabs, 0)
                return
            }

            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            // ✅ 모든 탭 완료
            // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅✅✅ 모든 탭 완료! ✅✅✅", Toast.LENGTH_LONG).show()
            }

            closeAllAppsAndFinish()
            return
        }

        val currentTab = tabs[index]

        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "📑 탭 ${index + 1}/${tabs.size}: $currentTab")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        when (currentTab) {
            "소식" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeNewsTab()
                if (!success) {
                    Log.d(TAG, "⚠️ '소식' 탭 실패 → 재시도 목록 추가")
                    failedTabs.add("소식")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                executeTabsSequentially(tabs, index + 1, failedTabs)
            }
            "홈-정보" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeHomeAndInfoTab()
                if (!success) {
                    Log.d(TAG, "⚠️ '홈-정보' 탭 실패 → 재시도 목록 추가")
                    failedTabs.add("홈-정보")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                executeTabsSequentially(tabs, index + 1, failedTabs)
            }
            "사진" -> {
                delay(randomDelayMs(900, 1100))
                val success = executePhotoTab()
                if (!success) {
                    Log.d(TAG, "⚠️ '사진' 탭 실패 → 재시도 목록 추가")
                    failedTabs.add("사진")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                executeTabsSequentially(tabs, index + 1, failedTabs)
            }
            "주변" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeAroundTab()
                if (!success) {
                    Log.d(TAG, "⚠️ '주변' 탭 실패 → 재시도 목록 추가")
                    failedTabs.add("주변")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                executeTabsSequentially(tabs, index + 1, failedTabs)
            }
            "지도" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeMapTab()
                if (!success) {
                    Log.d(TAG, "⚠️ '지도' 탭 실패 → 재시도 목록 추가")
                    failedTabs.add("지도")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                executeTabsSequentially(tabs, index + 1, failedTabs)
            }
            "리뷰" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeReviewTab()
                if (!success) {
                    Log.d(TAG, "⚠️ '리뷰' 탭 실패 → 재시도 목록 추가")
                    failedTabs.add("리뷰")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                executeTabsSequentially(tabs, index + 1, failedTabs)
            }
        }
    }

    /**
     * ⭐ 신규 함수: 실패한 탭 재시도 (1번만)
     */
    private suspend fun retryFailedTabs(failedTabs: List<String>, index: Int) {
        if (index >= failedTabs.size) {
            Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            Log.d(TAG, "✅ 실패한 탭 재시도 완료!")
            Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅✅✅ 모든 탭 완료! ✅✅✅", Toast.LENGTH_LONG).show()
            }

            closeAllAppsAndFinish()
            return
        }

        val currentTab = failedTabs[index]

        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🔄 재시도 ${index + 1}/${failedTabs.size}: $currentTab")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🔄 $currentTab 재시도 중...", Toast.LENGTH_SHORT).show()
        }

        when (currentTab) {
            "소식" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeNewsTab()
                if (success) {
                    Log.d(TAG, "✅ '소식' 재시도 성공!")
                } else {
                    Log.d(TAG, "❌ '소식' 재시도 실패 (건너뛰기)")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                retryFailedTabs(failedTabs, index + 1)
            }
            "홈-정보" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeHomeAndInfoTab()
                if (success) {
                    Log.d(TAG, "✅ '홈-정보' 재시도 성공!")
                } else {
                    Log.d(TAG, "❌ '홈-정보' 재시도 실패 (건너뛰기)")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                retryFailedTabs(failedTabs, index + 1)
            }
            "사진" -> {
                delay(randomDelayMs(900, 1100))
                val success = executePhotoTab()
                if (success) {
                    Log.d(TAG, "✅ '사진' 재시도 성공!")
                } else {
                    Log.d(TAG, "❌ '사진' 재시도 실패 (건너뛰기)")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                retryFailedTabs(failedTabs, index + 1)
            }
            "주변" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeAroundTab()
                if (success) {
                    Log.d(TAG, "✅ '주변' 재시도 성공!")
                } else {
                    Log.d(TAG, "❌ '주변' 재시도 실패 (건너뛰기)")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                retryFailedTabs(failedTabs, index + 1)
            }
            "지도" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeMapTab()
                if (success) {
                    Log.d(TAG, "✅ '지도' 재시도 성공!")
                } else {
                    Log.d(TAG, "❌ '지도' 재시도 실패 (건너뛰기)")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                retryFailedTabs(failedTabs, index + 1)
            }
            "리뷰" -> {
                delay(randomDelayMs(900, 1100))
                val success = executeReviewTab()
                if (success) {
                    Log.d(TAG, "✅ '리뷰' 재시도 성공!")
                } else {
                    Log.d(TAG, "❌ '리뷰' 재시도 실패 (건너뛰기)")
                }
                val delayTime = randomDelay(3, 6)
                delay(delayTime)
                retryFailedTabs(failedTabs, index + 1)
            }
        }
    }

    /**
     * ⭐ 수정: Boolean 반환 추가
     */
    private suspend fun executeNewsTab(): Boolean {
        delay(randomDelayMs(900, 1100))

        var found = false
        for (attempt in 1..3) {
            if (findAndClickByTextExact("소식")) {
                Log.d(TAG, "✅ 소식 탭 클릭")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ 소식 탭 클릭", Toast.LENGTH_SHORT).show()
                }
                found = true
                break
            }
            delay(1000)
        }

        if (!found) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 소식 탭 못 찾음", Toast.LENGTH_SHORT).show()
            }
            return false  // ⭐ 실패 반환
        }

        delay(randomDelayMs(2000, 3000))
        clickRandomMoreButtons()
        return true  // ⭐ 성공 반환
    }

    private suspend fun clickRandomMoreButtons() {
        val count = Random.nextInt(2, 4)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "더보기 ${count}개 클릭 예정", Toast.LENGTH_SHORT).show()
        }

        delay(randomDelayMs(900, 1100))

        clickMoreButtonsRecursively(count, 0)
    }

    private suspend fun clickMoreButtonsRecursively(total: Int, current: Int) {
        if (current >= total) return

        if (findAndClickByText("더보기")) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "더보기 ${current + 1}/$total", Toast.LENGTH_SHORT).show()
            }

            delay(randomDelayMs(1800, 2200))

            clickMoreButtonsRecursively(total, current + 1)
        }
    }

    /**
     * ⭐ 수정: Boolean 반환 추가
     */
    private suspend fun executeHomeAndInfoTab(): Boolean {
        delay(randomDelayMs(900, 1100))

        if (findAndClickByTextExact("홈")) {
            Log.d(TAG, "✅ 홈 탭 클릭")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✓ 홈 탭 클릭", Toast.LENGTH_SHORT).show()
            }

            delay(randomDelayMs(1800, 2200))

            val scrollCount = Random.nextInt(1, 4)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "홈 스크롤 ${scrollCount}회", Toast.LENGTH_SHORT).show()
            }

            for (i in 1..scrollCount) {
                val randomX = Random.nextInt(screenWidth / 4, screenWidth * 3 / 4)
                val startY = (screenHeight * 2) / 3
                val endY = screenHeight / 3
                performSwipe(randomX, startY, randomX, endY, 400)
                delay(Random.nextLong(450, 550))
            }

            delay(randomDelayMs(900, 1100))

            executeHomeActions()
            return true  // ⭐ 성공 반환

        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 홈 탭 못 찾음", Toast.LENGTH_SHORT).show()
            }
            return false  // ⭐ 실패 반환
        }
    }

    private suspend fun executeHomeActions() {
        var addressFound = false
        for (attempt in 1..3) {
            if (findAndClickByText("주소")) {
                addressFound = true
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "주소 클릭", Toast.LENGTH_SHORT).show()
                }
                break
            }
            delay(1000)
        }

        if (addressFound) {
            delay(randomDelayMs(1800, 2200))

            var streetViewFound = false
            for (attempt in 1..3) {
                if (findAndClickByText("거리뷰")) {
                    streetViewFound = true
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "거리뷰 클릭", Toast.LENGTH_SHORT).show()
                    }
                    break
                }
                delay(1000)
            }

            if (streetViewFound) {
                val delayTime = randomDelay(4, 6)
                delay(delayTime)

                performGlobalAction(GLOBAL_ACTION_BACK)
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "거리뷰 뒤로가기", Toast.LENGTH_SHORT).show()
                }

                delay(randomDelayMs(1800, 2200))

                executeInfoTab()

            } else {
                executeInfoTab()
            }
        } else {
            executeInfoTab()
        }
    }

    private suspend fun executeInfoTab() {
        delay(randomDelayMs(1800, 2200))

        var infoFound = false
        for (attempt in 1..3) {
            if (findAndClickByTextExact("정보")) {
                infoFound = true
                Log.d(TAG, "✅ 정보 탭 클릭")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ 정보 탭 클릭", Toast.LENGTH_SHORT).show()
                }
                break
            }
            delay(1000)
        }

        if (infoFound) {
            delay(randomDelayMs(2000, 3000))
            executeInfoActions()
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 정보 탭 못 찾음", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun executeInfoActions() {
        delay(randomDelayMs(900, 1100))

        for (attempt in 1..3) {
            if (findAndClickByText("펼쳐보기")) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "펼쳐보기 클릭", Toast.LENGTH_SHORT).show()
                }
                break
            }
            delay(1000)
        }

        val scrollCount = Random.nextInt(1, 4)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "정보 스크롤 ${scrollCount}회", Toast.LENGTH_SHORT).show()
        }

        delay(randomDelayMs(900, 1100))

        performScrollsRecursively(scrollCount, 0)
    }

    /**
     * ⭐ 수정: Boolean 반환 추가
     */
    private suspend fun executePhotoTab(): Boolean {
        delay(randomDelayMs(900, 1100))

        var found = false
        for (attempt in 1..3) {
            if (findAndClickByTextExact("사진")) {
                Log.d(TAG, "✅ 사진 탭 클릭")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ 사진 탭 클릭", Toast.LENGTH_SHORT).show()
                }
                found = true
                break
            }
            delay(1000)
        }

        if (!found) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 사진 탭 못 찾음", Toast.LENGTH_SHORT).show()
            }
            return false  // ⭐ 실패 반환
        }

        delay(randomDelayMs(2000, 3000))
        executePhotoActions()
        return true  // ⭐ 성공 반환
    }

    private suspend fun executePhotoActions() {
        val scrollCount = Random.nextInt(2, 5)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "사진 스크롤 ${scrollCount}회", Toast.LENGTH_SHORT).show()
        }

        delay(randomDelayMs(900, 1100))

        performScrollsRecursively(scrollCount, 0)

        val clickX = Random.nextInt(screenWidth / 10, screenWidth * 9 / 10)
        val clickY = Random.nextInt(screenHeight * 2 / 5, screenHeight * 4 / 5)

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "이미지 클릭", Toast.LENGTH_SHORT).show()
        }
        performClick(clickX, clickY)

        val loadDelay = randomDelay(3, 6)
        delay(loadDelay)

        val swipeCount = Random.nextInt(3, 10)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "이미지 스와이프 ${swipeCount}회", Toast.LENGTH_SHORT).show()
        }

        delay(randomDelayMs(900, 1100))

        performHorizontalSwipesRecursively(swipeCount, 0)

        delay(randomDelayMs(900, 1100))

        performGlobalAction(GLOBAL_ACTION_BACK)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "사진 뒤로가기", Toast.LENGTH_SHORT).show()
        }

        delay(randomDelayMs(1800, 2200))
    }

    /**
     * ⭐ 수정: Boolean 반환 추가
     */
    private suspend fun executeAroundTab(): Boolean {
        delay(randomDelayMs(900, 1100))

        var found = false
        for (attempt in 1..3) {
            if (findAndClickByTextExact("주변")) {
                Log.d(TAG, "✅ 주변 탭 클릭")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ 주변 탭 클릭", Toast.LENGTH_SHORT).show()
                }
                found = true
                break
            }
            delay(1000)
        }

        if (!found) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 주변 탭 못 찾음", Toast.LENGTH_SHORT).show()
            }
            return false  // ⭐ 실패 반환
        }

        delay(randomDelayMs(1400, 1600))

        val options = listOf("놀거리", "명소")
        val selected = options.random()

        for (attempt in 1..3) {
            if (findAndClickByText(selected)) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ $selected 클릭", Toast.LENGTH_SHORT).show()
                }
                break
            }
            delay(1000)
        }

        val delayTime = randomDelay(2, 5)
        delay(delayTime)

        return true  // ⭐ 성공 반환
    }

    /**
     * ⭐ 수정: Boolean 반환 추가
     */
    private suspend fun executeMapTab(): Boolean {
        delay(randomDelayMs(900, 1100))

        var found = false
        for (attempt in 1..3) {
            if (findAndClickMapTabOnly()) {
                Log.d(TAG, "✅ 지도 탭 클릭")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ 지도 탭 클릭", Toast.LENGTH_SHORT).show()
                }
                found = true
                break
            }
            delay(1000)
        }

        if (!found) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 지도 탭 못 찾음", Toast.LENGTH_SHORT).show()
            }
            return false  // ⭐ 실패 반환
        }

        val delay1 = randomDelay(1, 3)
        delay(delay1)

        findAndClickByText("정류장")

        val delay2 = randomDelay(1, 3)
        delay(delay2)

        findAndClickByText("주차장")

        val delay3 = randomDelay(1, 3)
        delay(delay3)

        if (findAndClickByText("업체 위치")) {
            delay(randomDelayMs(2300, 2700))

            for (i in 1..3) {
                if (findAndClickByText("복사")) break
                delay(500)
            }

            val delay4 = randomDelay(1, 3)
            delay(delay4)
        }

        return true  // ⭐ 성공 반환
    }

    private fun findAndClickMapTabOnly(): Boolean {
        val rootNode = rootInActiveWindow ?: return false
        val mapNodes = mutableListOf<AccessibilityNodeInfo>()
        findAllMapNodes(rootNode, mapNodes)

        for (node in mapNodes) {
            val text = node.text?.toString() ?: ""
            if (text.trim().equals("지도", ignoreCase = true)) {
                clickNode(node)
                rootNode.recycle()
                return true
            }
        }
        rootNode.recycle()
        return false
    }

    private fun findAllMapNodes(node: AccessibilityNodeInfo, result: MutableList<AccessibilityNodeInfo>) {
        val nodeText = node.text?.toString() ?: ""
        if (nodeText.contains("지도", ignoreCase = true)) {
            val clickableNode = if (node.isClickable) node else findClickableParent(node)
            if (clickableNode != null) result.add(clickableNode)
        }
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                findAllMapNodes(childNode, result)
                childNode.recycle()
            }
        }
    }

    /**
     * ⭐ 수정: Boolean 반환 추가
     */
    private suspend fun executeReviewTab(): Boolean {
        delay(randomDelayMs(900, 1100))

        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "📝 리뷰 탭 실행 시작")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        var found = false
        for (attempt in 1..3) {
            Log.d(TAG, "🔍 '리뷰' 탭 검색 시도 ${attempt}/3")

            if (findAndClickReviewTabOnly()) {
                Log.d(TAG, "✅ 리뷰 탭 클릭 성공!")
                found = true
                break
            }
            delay(1000)
        }

        if (!found) {
            Log.d(TAG, "❌ 리뷰 탭 못 찾음, 건너뛰기")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "⚠️ 리뷰 탭 못 찾음", Toast.LENGTH_SHORT).show()
            }
            return false  // ⭐ 실패 반환
        }

        delay(randomDelayMs(1800, 2200))

        // ✅ 리뷰 스크롤 + 펼쳐서 더보기 (4~6회 반복)
        val repeatCount = Random.nextInt(4, 7)

        Log.d(TAG, "📊 리뷰 반복 횟수: ${repeatCount}회")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "📝 리뷰 스크롤+펼쳐서더보기 ${repeatCount}회", Toast.LENGTH_SHORT).show()
        }

        performReviewScrollAndMore(repeatCount, 0)
        return true  // ⭐ 성공 반환
    }

    private fun findAndClickReviewTabOnly(): Boolean {
        val rootNode = rootInActiveWindow ?: return false
        val reviewNodes = mutableListOf<AccessibilityNodeInfo>()
        findAllReviewNodes(rootNode, reviewNodes)

        for (node in reviewNodes) {
            val text = node.text?.toString() ?: ""
            if (text.trim().equals("리뷰", ignoreCase = true)) {
                clickNode(node)
                rootNode.recycle()
                return true
            }
        }
        rootNode.recycle()
        return false
    }

    private fun findAllReviewNodes(node: AccessibilityNodeInfo, result: MutableList<AccessibilityNodeInfo>) {
        val nodeText = node.text?.toString() ?: ""
        if (nodeText.contains("리뷰", ignoreCase = true)) {
            val clickableNode = if (node.isClickable) node else findClickableParent(node)
            if (clickableNode != null) result.add(clickableNode)
        }
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                findAllReviewNodes(childNode, result)
                childNode.recycle()
            }
        }
    }

    private suspend fun executeReviewActions() {
        val repeatCount = Random.nextInt(4, 7)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "리뷰 스크롤+펼쳐서더보기 ${repeatCount}회", Toast.LENGTH_SHORT).show()
        }

        performReviewScrollAndMore(repeatCount, 0)
    }

    private suspend fun performReviewScrollAndMore(total: Int, current: Int) {
        if (current >= total) {
            Log.d(TAG, "✅ 리뷰 탭 완료 (${total}회 완료)")
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅ 리뷰 탭 완료", Toast.LENGTH_SHORT).show()
            }
            return
        }

        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "📝 리뷰 작업 ${current + 1}/${total}")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        // ✅ 스크롤 2~6회
        val scrollCount = Random.nextInt(2, 7)
        Log.d(TAG, "📜 스크롤 횟수: ${scrollCount}회")

        for (i in 1..scrollCount) {
            val centerX = screenWidth / 2
            val startY = (screenHeight * 2) / 3
            val endY = screenHeight / 3
            performSwipe(centerX, startY, centerX, endY, 400)
            delay(randomDelayMs(1400, 1600))
        }

        delay(randomDelayMs(2300, 2700))

        // ✅ "펼쳐서 더보기" 클릭
        Log.d(TAG, "🔍 '펼쳐서 더보기' 검색 중...")

        val found1 = findAndClickByText("펼쳐서 더보기")
        val found2 = if (!found1) findAndClickByText("펼쳐서더보기") else false

        if (found1 || found2) {
            Log.d(TAG, "✅ '펼쳐서 더보기' 클릭 성공!")
        } else {
            Log.d(TAG, "⚠️ '펼쳐서 더보기' 못 찾음 (건너뛰기)")
        }

        val delayTime = randomDelay(2, 5)
        Log.d(TAG, "⏳ 대기 시간: ${delayTime / 1000}초")
        delay(delayTime)

        // ✅ 다음 반복
        performReviewScrollAndMore(total, current + 1)
    }

    // ========== 유틸리티 함수 ==========

    private fun randomDelay(minSeconds: Int, maxSeconds: Int): Long {
        return Random.nextLong(minSeconds * 1000L, (maxSeconds + 1) * 1000L)
    }

    private fun randomDelayMs(minMs: Long, maxMs: Long): Long {
        return Random.nextLong(minMs, maxMs + 1)
    }

    private fun performClick(x: Int, y: Int) {
        val randomX = (x + Random.nextInt(-10, 11)).coerceIn(0, screenWidth)
        val randomY = (y + Random.nextInt(-10, 11)).coerceIn(0, screenHeight)

        val duration = Random.nextLong(80, 121)

        val path = Path()
        path.moveTo(randomX.toFloat(), randomY.toFloat())
        val gestureDescription = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        dispatchGesture(gestureDescription, null, null)
    }

    private fun performSwipe(startX: Int, startY: Int, endX: Int, endY: Int, duration: Long = 300) {
        val randomStartX = (startX + Random.nextInt(-10, 11)).coerceIn(0, screenWidth)
        val randomStartY = (startY + Random.nextInt(-10, 11)).coerceIn(0, screenHeight)
        val randomEndX = (endX + Random.nextInt(-10, 11)).coerceIn(0, screenWidth)
        val randomEndY = (endY + Random.nextInt(-10, 11)).coerceIn(0, screenHeight)

        val randomDuration = (duration + Random.nextLong(-50, 51)).coerceAtLeast(100)

        val path = Path()
        path.moveTo(randomStartX.toFloat(), randomStartY.toFloat())
        path.lineTo(randomEndX.toFloat(), randomEndY.toFloat())
        val gestureDescription = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, randomDuration))
            .build()
        dispatchGesture(gestureDescription, null, null)
    }

    private suspend fun performScrollsRecursively(total: Int, current: Int) {
        if (current >= total) return

        val centerX = screenWidth / 2
        val startY = (screenHeight * 2) / 3
        val endY = screenHeight / 3
        performSwipe(centerX, startY, centerX, endY, 400)
        delay(randomDelayMs(1400, 1600))
        performScrollsRecursively(total, current + 1)
    }

    private suspend fun performHorizontalSwipesRecursively(total: Int, current: Int) {
        if (current >= total) return

        val startX = screenWidth * 4 / 5
        val endX = screenWidth / 5
        val centerY = screenHeight / 2
        performSwipe(startX, centerY, endX, centerY, 400)
        delay(randomDelayMs(1400, 1600))
        performHorizontalSwipesRecursively(total, current + 1)
    }

    private fun clickNode(node: AccessibilityNodeInfo) {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        val width = rect.width()
        val height = rect.height()

        val isLargeButton = width >= 150 && height >= 150

        if (node.isClickable) {
            if (isLargeButton) {
                performClickInBounds(rect)
            } else {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        } else {
            val clickableParent = findClickableParent(node)
            if (clickableParent != null && clickableParent.isClickable) {
                val parentRect = Rect()
                clickableParent.getBoundsInScreen(parentRect)
                val parentWidth = parentRect.width()
                val parentHeight = parentRect.height()

                if (parentWidth >= 150 && parentHeight >= 150) {
                    performClickInBounds(parentRect)
                } else {
                    clickableParent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
                clickableParent.recycle()
            } else {
                performClick(rect.centerX(), rect.centerY())
            }
        }
    }

    private fun performClickInBounds(rect: Rect) {
        val width = rect.width()
        val height = rect.height()

        val marginX = (width * 0.1).toInt()
        val marginY = (height * 0.1).toInt()

        val safeLeft = rect.left + marginX
        val safeRight = rect.right - marginX
        val safeTop = rect.top + marginY
        val safeBottom = rect.bottom - marginY

        if (safeRight <= safeLeft || safeBottom <= safeTop) {
            Log.d(TAG, "⚠️ 영역 너무 작음 (${width}x${height}), 중심점 클릭")
            performClick(rect.centerX(), rect.centerY())
            return
        }

        val randomX = Random.nextInt(safeLeft, safeRight + 1)
        val randomY = Random.nextInt(safeTop, safeBottom + 1)

        Log.d(TAG, "🎯 범위 내 랜덤 클릭: ($randomX, $randomY) / 영역: ${width}x${height}")

        performClick(randomX, randomY)
    }

    private fun findNodeByResourceIdRecursive(
        node: AccessibilityNodeInfo,
        resourceId: String,
        depth: Int = 0
    ): AccessibilityNodeInfo? {
        if (depth > 30) return null

        val currentResourceId = node.viewIdResourceName

        if (currentResourceId == resourceId) {
            Log.d(TAG, "🎯 노드 발견: $resourceId (depth: $depth)")
            return node
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            val result = findNodeByResourceIdRecursive(child, resourceId, depth + 1)

            if (result != null) {
                if (result != child) {
                    child.recycle()
                }
                return result
            }

            child.recycle()
        }

        return null
    }

    private fun findNodeByTextExact(
        node: AccessibilityNodeInfo,
        text: String
    ): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString()?.trim() ?: ""

        if (nodeText.equals(text, ignoreCase = true)) {
            return if (node.isClickable) node else findClickableParent(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                val result = findNodeByTextExact(child, text)
                if (result != null) {
                    if (result != child) {
                        child.recycle()
                    }
                    return result
                }
                child.recycle()
            }
        }

        return null
    }

    private fun findNodeByTextContains(
        node: AccessibilityNodeInfo,
        text: String
    ): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString()?.trim() ?: ""

        if (nodeText.contains(text, ignoreCase = true)) return node

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue

            val result = findNodeByTextContains(child, text)

            if (result != null) {
                if (result != child) {
                    child.recycle()
                }
                return result
            }

            child.recycle()
        }

        return null
    }

    private fun findNodeByText(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString()?.lowercase() ?: ""
        if (nodeText.contains(text.lowercase())) {
            return if (node.isClickable) node else findClickableParent(node)
        }
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                val result = findNodeByText(childNode, text)
                if (result != null) {
                    if (result != childNode) {
                        childNode.recycle()
                    }
                    return result
                }
                childNode.recycle()
            }
        }
        return null
    }

    private fun findAllNodesByTextExact(
        node: AccessibilityNodeInfo,
        text: String,
        result: MutableList<AccessibilityNodeInfo>
    ) {
        val nodeText = node.text?.toString()?.trim() ?: ""

        if (nodeText == text) {
            result.add(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                findAllNodesByTextExact(child, text, result)
            }
        }
    }

    private fun findClickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var parent = node.parent
        while (parent != null) {
            if (parent.isClickable) return parent
            val temp = parent
            parent = parent.parent
            temp.recycle()
        }
        return null
    }

    private fun findEditText(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val className = node.className?.toString()

        if (className != null) {
            Log.d(TAG, "  🔍 노드 클래스: $className")
        }

        if (className == "android.widget.EditText") {
            Log.d(TAG, "  ✅✅✅ EditText 발견! ✅✅✅")
            return node
        }

        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                val result = findEditText(childNode)
                if (result != null) {
                    if (result != childNode) {
                        childNode.recycle()
                    }
                    return result
                }
                childNode.recycle()
            }
        }

        return null
    }

    private fun findAndClickByText(text: String): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var targetNode: AccessibilityNodeInfo? = null

        try {
            targetNode = findNodeByText(rootNode, text)

            if (targetNode != null) {
                clickNode(targetNode)

                if (targetNode != rootNode) {
                    targetNode.recycle()
                }

                return true
            }
        } finally {
            rootNode.recycle()
        }

        return false
    }

    private fun findAndClickByTextExact(text: String): Boolean {
        val rootNode = rootInActiveWindow ?: return false

        var targetNode: AccessibilityNodeInfo? = null

        try {
            targetNode = findNodeByTextExact(rootNode, text)

            if (targetNode != null) {
                clickNode(targetNode)

                if (targetNode != rootNode) {
                    targetNode.recycle()
                }

                return true
            }
        } finally {
            rootNode.recycle()
        }

        return false
    }

    // ========== 매크로 완료 ==========

    private fun onMacroComplete() {
        if (!isRunningPumasi) return

        currentQueueIndex++

        if (currentQueueIndex < macroQueue.size) {
            FirebaseManager.updateMacroStatus(
                pumasiRoomCode,
                currentUserId,
                "running",
                currentQueueIndex + 1,
                macroQueue.size,
                macroQueue[currentQueueIndex].second
            )

            Handler(Looper.getMainLooper()).postDelayed({
                processNextTarget()
            }, randomDelayMs(2800, 3200))

        } else {
            // ✅ 모든 타겟 완료
            Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            Log.d(TAG, "🎉 품앗이 모든 타겟 완료!")
            Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

            FirebaseManager.updateMacroStatus(
                pumasiRoomCode,
                currentUserId,
                "completed",
                macroQueue.size,
                macroQueue.size,
                "완료"
            )

            stopHeartbeat()
            stopDisconnectCheck()

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "🎉 품앗이 모두 완료!", Toast.LENGTH_LONG).show()
            }

            // ✅ 방 삭제 추가!
            if (pumasiRoomCode.isNotEmpty()) {
                Log.d(TAG, "🗑️ 품앗이 완료 → 방 삭제")
                deleteRoomSafely(pumasiRoomCode)
            }

            val intent = Intent("com.example.autoairplanemode.PUMASI_COMPLETE")
            sendBroadcast(intent)

            val macroCompleteIntent = Intent("com.example.autoairplanemode.MACRO_COMPLETE")
            sendBroadcast(macroCompleteIntent)

            isRunningPumasi = false
            isRunning = false
            macroQueue.clear()
            currentQueueIndex = 0
            pumasiRoomCode = ""  // ⭐ 추가!
        }
    }

    private suspend fun closeAllAppsAndFinish() {
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        Log.d(TAG, "🏁 매크로 종료 프로세스 시작")
        Log.d(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🏁 네이버 홈 복귀 중...", Toast.LENGTH_SHORT).show()
        }

        // ✅ 품앗이 방 삭제 추가!
        if (isRunningPumasi && pumasiRoomCode.isNotEmpty()) {
            Log.d(TAG, "🗑️ 매크로 종료 → 방 삭제")
            deleteRoomSafely(pumasiRoomCode)
        }

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 네이버 앱에서만 뒤로가기 (최대 10번)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        var naverHomeReached = false

        for (i in 1..10) {
            Log.d(TAG, "🔙 뒤로가기 시도 ${i}/10")

            // ⭐ 현재 앱이 네이버인지 확인
            val rootNode = rootInActiveWindow
            if (rootNode == null) {
                Log.d(TAG, "⚠️ rootNode null (${i}/10)")
                break
            }

            val currentPackage = rootNode.packageName?.toString() ?: ""

            if (currentPackage != "com.nhn.android.search") {
                Log.d(TAG, "⚠️ 네이버 앱 벗어남! (현재: $currentPackage)")
                rootNode.recycle()
                break
            }

            // ⭐ 네이버 홈 화면 확인
            val isNaverHome = findNodeByTextExact(rootNode, "홈") != null &&
                    findNodeByTextExact(rootNode, "투데이") != null

            rootNode.recycle()

            if (isNaverHome) {
                Log.d(TAG, "✅ 네이버 홈 화면 도달! (${i}번째 뒤로가기)")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ 네이버 홈 도달!", Toast.LENGTH_SHORT).show()
                }

                naverHomeReached = true
                break
            }

            // 뒤로가기 실행
            performGlobalAction(GLOBAL_ACTION_BACK)
            delay(800)
        }

        if (!naverHomeReached) {
            Log.d(TAG, "⚠️ 네이버 홈 화면 미도달")
        }

        delay(1000)

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // 홈 버튼 (백그라운드)
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        Log.d(TAG, "🏠 홈 버튼 실행")
        performGlobalAction(GLOBAL_ACTION_HOME)

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "✅ 네이버 앱 백그라운드!", Toast.LENGTH_SHORT).show()
        }

        delay(1000)

        Log.d(TAG, "✅ 네이버 앱 종료 프로세스 완료")

        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        // NOTP 앱 실행
        // ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
        Handler(Looper.getMainLooper()).postDelayed({
            Log.d(TAG, "📱 NOTP 앱 실행")

            val intent = packageManager.getLaunchIntentForPackage("com.example.autoairplanemode")
            intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(intent)

            if (isRunningPumasi) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ 완료! 다음 타겟 준비 중...", Toast.LENGTH_SHORT).show()
                }

                Handler(Looper.getMainLooper()).postDelayed({
                    onMacroComplete()
                }, randomDelayMs(2800, 3200))

            } else {
                if (currentSoloRepeat < soloRepeatCount) {
                    currentSoloRepeat++

                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(
                            this,
                            "✅ ${currentSoloRepeat-1}회 완료!\n10분 후 ${currentSoloRepeat}회 시작",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    Handler(Looper.getMainLooper()).postDelayed({
                        startPlaceTest()
                    }, 600000)

                } else {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "🎉 모두 완료!", Toast.LENGTH_LONG).show()
                    }

                    val intent = Intent("com.example.autoairplanemode.MACRO_COMPLETE")
                    sendBroadcast(intent)
                }
            }
        }, 1000)
    }

    override fun onDestroy() {
        try {
            Log.d(TAG, "🔴 서비스 종료")

            // ✅ 품앗이 방 삭제 추가!
            if (isRunningPumasi && pumasiRoomCode.isNotEmpty()) {
                Log.d(TAG, "🗑️ 서비스 종료 → 방 삭제")
                deleteRoomSafely(pumasiRoomCode)
            }

            macroJob?.cancel()
            macroJob = null
            serviceScope.cancel()

            instance = null
            stopHeartbeat()
            stopDisconnectCheck()

        } catch (e: Exception) {
            Log.e(TAG, "❌ onDestroy 오류: ${e.message}")
        }

        super.onDestroy()
    }
}