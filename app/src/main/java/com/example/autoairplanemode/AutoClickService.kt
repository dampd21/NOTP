package com.example.autoairplanemode

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlin.random.Random

class AutoClickService : AccessibilityService() {

    companion object {
        var instance: AutoClickService? = null
    }

    private var currentSearchKeyword: String = ""
    private var currentBusinessName: String = ""
    private var currentUserId: String = ""
    private var screenWidth: Int = 0
    private var screenHeight: Int = 0
    private var swipeAttempts: Int = 0
    private val maxSwipeAttempts: Int = 20

    private var isPaused = false
    private val pauseLock = Object()

    private val macroQueue = mutableListOf<Triple<String, String, String>>()
    private var currentQueueIndex = 0
    private var isRunningPumasi = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        val windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels

        Toast.makeText(this, "접근성 서비스 활성화됨", Toast.LENGTH_SHORT).show()
        android.util.Log.d("AutoClick", "📱 화면 크기: ${screenWidth} x ${screenHeight}")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    fun setSearchInfo(searchKeyword: String, businessName: String) {
        currentSearchKeyword = searchKeyword
        currentBusinessName = businessName
        android.util.Log.d("NaverCache", "검색 키워드: $searchKeyword, 업체명: $businessName")
    }

// ========== 🎯 품앗이 시스템 (자기 자신 먼저) ==========

    fun startPumasi(targets: List<Triple<String, String, String>>, myUserId: String) {
        currentUserId = myUserId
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

        android.util.Log.d("NaverCache", "========================================")
        android.util.Log.d("NaverCache", "🎯 품앗이 시작! (자기 자신 먼저)")
        android.util.Log.d("NaverCache", "총 타겟 수: ${macroQueue.size}")
        android.util.Log.d("NaverCache", "========================================")

        macroQueue.forEachIndexed { index, (keyword, businessName, userId) ->
            val prefix = if (userId == myUserId) "👤 [나]" else "   "
            android.util.Log.d("NaverCache", "$prefix [$index] $keyword - $businessName")
        }

        if (macroQueue.isNotEmpty()) {
            processNextTarget()
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "품앗이 타겟이 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun processNextTarget() {
        if (currentQueueIndex >= macroQueue.size) {
            android.util.Log.d("NaverCache", "========================================")
            android.util.Log.d("NaverCache", "🎉 품앗이 모두 완료!")
            android.util.Log.d("NaverCache", "========================================")

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "🎉 품앗이 모두 완료!", Toast.LENGTH_LONG).show()
            }

            isRunningPumasi = false
            macroQueue.clear()
            currentQueueIndex = 0
            return
        }

        val (keyword, businessName, userId) = macroQueue[currentQueueIndex]
        val isMyself = userId == currentUserId

        android.util.Log.d("NaverCache", "========================================")
        android.util.Log.d("NaverCache", "🔄 타겟 처리 [${currentQueueIndex + 1}/${macroQueue.size}]")
        if (isMyself) {
            android.util.Log.d("NaverCache", "👤 대상: 나 (자기 자신)")
        } else {
            android.util.Log.d("NaverCache", "대상: $userId")
        }
        android.util.Log.d("NaverCache", "키워드: $keyword")
        android.util.Log.d("NaverCache", "업체명: $businessName")
        android.util.Log.d("NaverCache", "========================================")

        Handler(Looper.getMainLooper()).post {
            val targetName = if (isMyself) "나" else userId
            Toast.makeText(
                this,
                "[${currentQueueIndex + 1}/${macroQueue.size}] $targetName 처리 중...",
                Toast.LENGTH_LONG
            ).show()
        }

        setSearchInfo(keyword, businessName)

        Handler(Looper.getMainLooper()).postDelayed({
            startPlaceTest()
        }, randomDelayMs(1800, 2200))
    }

    private fun onMacroComplete() {
        android.util.Log.d("NaverCache", "✅ 매크로 완료")

        if (!isRunningPumasi) {
            android.util.Log.d("NaverCache", "단독 실행 모드 - 종료")
            return
        }

        currentQueueIndex++

        android.util.Log.d("NaverCache", "다음 타겟으로 이동: $currentQueueIndex / ${macroQueue.size}")

        if (currentQueueIndex < macroQueue.size) {
            Handler(Looper.getMainLooper()).postDelayed({
                android.util.Log.d("NaverCache", "다음 타겟 시작")
                processNextTarget()
            }, randomDelayMs(2800, 3200))
        } else {
            android.util.Log.d("NaverCache", "========================================")
            android.util.Log.d("NaverCache", "🎉 품앗이 모두 완료!")
            android.util.Log.d("NaverCache", "========================================")

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "🎉 품앗이 모두 완료!", Toast.LENGTH_LONG).show()
            }

            isRunningPumasi = false
            macroQueue.clear()
            currentQueueIndex = 0
        }
    }

    // ========== 🚀 메인 시작 함수 ==========
    fun startPlaceTest() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "✅ NOTP 매크로 시작!", Toast.LENGTH_SHORT).show()
        }

        android.util.Log.d("NaverCache", "========================================")
        android.util.Log.d("NaverCache", "🚀 NOTP 매크로 시작")
        android.util.Log.d("NaverCache", "========================================")

        toggleAirplaneMode()
    }

// ========== Phase 1: 비행기 모드 ==========

    private fun toggleAirplaneMode() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "📶 Phase 1: 비행기 모드 시작", Toast.LENGTH_SHORT).show()
        }

        val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        startActivity(intent)

        Handler(Looper.getMainLooper()).postDelayed({
            clickAirplaneModeSwitch()
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "🛫 비행기 모드 ON (5%)", Toast.LENGTH_SHORT).show()
            }

            val delay1 = randomDelay(7, 9)
            Handler(Looper.getMainLooper()).postDelayed({
                clickAirplaneModeSwitch()
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "🛬 비행기 모드 OFF (10%)", Toast.LENGTH_SHORT).show()
                }

                Handler(Looper.getMainLooper()).postDelayed({
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✅ Phase 1 완료 (15%)", Toast.LENGTH_SHORT).show()
                    }

                    val delay2 = randomDelay(2, 4)
                    Handler(Looper.getMainLooper()).postDelayed({
                        launchNaverAndClearCache()
                    }, delay2)

                }, randomDelayMs(1800, 2200))

            }, delay1)

        }, randomDelayMs(1800, 2200))
    }

    private fun clickAirplaneModeSwitch() {
        if (findAndClickByText("비행기 모드") ||
            findAndClickByText("비행기모드") ||
            findAndClickByDescription("비행기 모드")) {
            android.util.Log.d("AutoClick", "✅ 비행기 모드 스위치 노드 검색 성공")
        } else {
            val switchX = (screenWidth * 0.5).toInt()
            val switchY = (screenHeight * 0.167).toInt()
            android.util.Log.d("AutoClick", "⚠️ 비행기 모드 스위치 좌표 사용: ($switchX, $switchY)")
            performClick(switchX, switchY)
        }
    }

// ========== Phase 2: 캐시 삭제 ==========

    private fun launchNaverAndClearCache() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🗑️ Phase 2: 캐시 삭제 시작", Toast.LENGTH_SHORT).show()
        }

        try {
            val intent = packageManager.getLaunchIntentForPackage("com.nhn.android.search")
            if (intent != null) {
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                startActivity(intent)
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "📱 네이버 앱 실행 (17%)", Toast.LENGTH_SHORT).show()
                }

                val delay = randomDelay(2, 4)
                Handler(Looper.getMainLooper()).postDelayed({
                    clickDrawer()
                }, delay)
            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "네이버 앱을 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
                }
            }
        } catch (e: Exception) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "네이버 앱 실행 실패: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun clickDrawer() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🏠 바로가기 클릭 (20%)", Toast.LENGTH_SHORT).show()
        }

        if (findAndClickLeftTopImage() ||
            findAndClickByText("확장 영역") ||
            findAndClickByDescription("확장 영역") ||
            findAndClickByDescription("drawer")) {

            val delay = randomDelay(1, 2)
            Handler(Looper.getMainLooper()).postDelayed({
                clickSettings()
            }, delay)
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "바로가기를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun clickSettings() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "⚙️ 설정 클릭 (23%)", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val drawerTextNode = findNodeByText(rootNode, "바로가기")

            if (drawerTextNode != null) {
                val rect = Rect()
                drawerTextNode.getBoundsInScreen(rect)
                val drawerCenterY = rect.centerY()

                val settingsX = if (screenWidth == 1440) {
                    1180
                } else {
                    (screenWidth * 0.819).toInt()
                }

                val settingsY = drawerCenterY

                performClick(settingsX, settingsY)
                rootNode.recycle()

            } else {
                rootNode.recycle()
                val settingsX = (screenWidth * 0.819).toInt()
                val settingsY = (screenHeight * 0.094).toInt()
                performClick(settingsX, settingsY)
            }
        } else {
            val settingsX = (screenWidth * 0.819).toInt()
            val settingsY = (screenHeight * 0.094).toInt()
            performClick(settingsX, settingsY)
        }

        val delay = randomDelay(1, 2)
        Handler(Looper.getMainLooper()).postDelayed({
            findAndClickCacheDelete()
        }, delay)
    }

    private fun findAndClickCacheDelete() {
        logAllText("캐시삭제찾기")

        if (findAndClickByText("캐시 삭제") ||
            findAndClickByText("캐시삭제") ||
            findAndClickByText("캐시 지우기")) {

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "🗑️ 캐시 삭제 클릭 (26%)", Toast.LENGTH_SHORT).show()
            }

            Handler(Looper.getMainLooper()).postDelayed({
                clickCacheDeleteConfirm()
            }, randomDelayMs(900, 1100))
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "캐시 삭제 메뉴를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun clickCacheDeleteConfirm() {
        logAllText("확인버튼찾기")

        if (findAndClickByText("확인") ||
            findAndClickByText("OK") ||
            findAndClickByText("삭제")) {

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅ 확인 클릭 (29%)", Toast.LENGTH_SHORT).show()
            }

            val delay = randomDelay(1, 2)
            Handler(Looper.getMainLooper()).postDelayed({
                clickInternetHistory()
            }, delay)
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "확인 버튼 없음, 다음 단계로", Toast.LENGTH_SHORT).show()
            }
            val delay = randomDelay(1, 2)
            Handler(Looper.getMainLooper()).postDelayed({
                clickInternetHistory()
            }, delay)
        }
    }

    private fun clickInternetHistory() {
        logAllText("인터넷사용기록찾기")

        if (findAndClickByText("인터넷 사용 기록") ||
            findAndClickByText("인터넷사용기록") ||
            findAndClickByText("사용 기록") ||
            findAndClickByText("검색 기록")) {

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "📜 인터넷 기록 클릭 (31%)", Toast.LENGTH_SHORT).show()
            }

            val delay = randomDelay(1, 2)
            Handler(Looper.getMainLooper()).postDelayed({
                clickExternalCookieDelete()
            }, delay)

        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "인터넷 사용 기록을 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun clickExternalCookieDelete() {
        logAllText("외부쿠키찾기")

        if (findAndClickByText("외부 쿠키 삭제") ||
            findAndClickByText("외부 쿠키") ||
            findAndClickByText("쿠키 삭제") ||
            findAndClickByText("쿠키")) {

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "🍪 쿠키 삭제 클릭 (33%)", Toast.LENGTH_SHORT).show()
            }

            Handler(Looper.getMainLooper()).postDelayed({
                clickDeleteButton()
            }, randomDelayMs(900, 1100))

        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "외부 쿠키 삭제를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun clickDeleteButton() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🗑️ 삭제 버튼 클릭", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val deleteButton = findDeleteButtonByCancelButton(rootNode)

            if (deleteButton != null) {
                clickNode(deleteButton)
                rootNode.recycle()
            } else {
                rootNode.recycle()
                val deleteX = (screenWidth * 0.826).toInt()
                val deleteY = (screenHeight * 0.550).toInt()
                performClick(deleteX, deleteY)
            }
        } else {
            val deleteX = (screenWidth * 0.826).toInt()
            val deleteY = (screenHeight * 0.550).toInt()
            performClick(deleteX, deleteY)
        }

        val delay = randomDelay(1, 2)
        Handler(Looper.getMainLooper()).postDelayed({
            performGlobalAction(GLOBAL_ACTION_BACK)

            Handler(Looper.getMainLooper()).postDelayed({
                performGlobalAction(GLOBAL_ACTION_BACK)

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✅ Phase 2 완료 (35%)", Toast.LENGTH_SHORT).show()
                }

                Handler(Looper.getMainLooper()).postDelayed({
                    clickAllTabsOpen()
                }, randomDelayMs(900, 1100))

            }, randomDelayMs(900, 1100))

        }, delay)
    }

    private fun findDeleteButtonByCancelButton(rootNode: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val cancelButton = findNodeByTextExact(rootNode, "취소")

        if (cancelButton == null) {
            return null
        }

        val cancelRect = Rect()
        cancelButton.getBoundsInScreen(cancelRect)
        val cancelCenterY = cancelRect.centerY()
        val cancelCenterX = cancelRect.centerX()

        val deleteButtons = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        findAllDeleteNodes(rootNode, deleteButtons)

        if (deleteButtons.isEmpty()) {
            return null
        }

        for ((node, rect) in deleteButtons) {
            val deleteCenterY = rect.centerY()
            val deleteCenterX = rect.centerX()

            val yDiff = Math.abs(deleteCenterY - cancelCenterY)
            val isSameRow = yDiff < (screenHeight * 0.02)

            val xDistance = deleteCenterX - cancelCenterX
            val isSufficientlyRight = xDistance > (screenWidth * 0.1)

            val isClickable = node.isClickable || node.parent?.isClickable == true

            if (isSameRow && isSufficientlyRight && isClickable) {
                return node
            }
        }

        return null
    }

    private fun findAllDeleteNodes(
        node: AccessibilityNodeInfo,
        result: MutableList<Pair<AccessibilityNodeInfo, Rect>>
    ) {
        val nodeText = node.text?.toString()?.trim() ?: ""

        if (nodeText == "삭제") {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            result.add(Pair(node, rect))
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                findAllDeleteNodes(child, result)
            }
        }
    }

// ========== Phase 3: 탭 정리 ==========

    private fun clickAllTabsOpen() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "📑 Phase 3: 탭 정리 시작", Toast.LENGTH_SHORT).show()
            Toast.makeText(this, "📂 모든 탭 열기 (37%)", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val drawerTextNode = findNodeByText(rootNode, "바로가기")

            if (drawerTextNode != null) {
                val rect = Rect()
                drawerTextNode.getBoundsInScreen(rect)
                val drawerCenterY = rect.centerY()

                val allTabsX = if (screenWidth == 1440) {
                    1040
                } else {
                    (screenWidth * 0.722).toInt()
                }

                val allTabsY = drawerCenterY

                performClick(allTabsX, allTabsY)
                rootNode.recycle()

            } else {
                rootNode.recycle()
                val allTabsX = (screenWidth * 0.722).toInt()
                val allTabsY = (screenHeight * 0.094).toInt()
                performClick(allTabsX, allTabsY)
            }
        } else {
            val allTabsX = (screenWidth * 0.722).toInt()
            val allTabsY = (screenHeight * 0.094).toInt()
            performClick(allTabsX, allTabsY)
        }

        Handler(Looper.getMainLooper()).postDelayed({
            clickCloseAll1()
        }, randomDelayMs(900, 1100))
    }

    private fun clickCloseAll1() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🗑️ 모두 닫기 1 (39%)", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val closeAllNode = findNodeByTextExact(rootNode, "모두 닫기")

            if (closeAllNode != null) {
                clickNode(closeAllNode)
                rootNode.recycle()
            } else {
                rootNode.recycle()
                performClick(255, 2815)
            }
        } else {
            performClick(255, 2815)
        }

        Handler(Looper.getMainLooper()).postDelayed({
            clickCloseAll2()
        }, randomDelayMs(900, 1100))
    }

    private fun clickCloseAll2() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🗑️ 모두 닫기 2 (41%)", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val cancelNode = findNodeByTextExact(rootNode, "취소")

            if (cancelNode != null) {
                val rect = Rect()
                cancelNode.getBoundsInScreen(rect)
                val cancelCenterX = rect.centerX()
                val cancelCenterY = rect.centerY()

                val closeAllX = cancelCenterX + 250
                val closeAllY = cancelCenterY

                performClick(closeAllX, closeAllY)
                rootNode.recycle()

            } else {
                rootNode.recycle()
                performClick(1176, 1651)
            }
        } else {
            performClick(1176, 1651)
        }

        val delay = randomDelay(1, 2)
        Handler(Looper.getMainLooper()).postDelayed({
            clickCloseButton()
        }, delay)
    }

    private fun clickCloseButton() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "✅ 완료 버튼 클릭 (43%)", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val completeNode = findNodeByTextExact(rootNode, "완료")
            if (completeNode != null) {
                clickNode(completeNode)
                rootNode.recycle()
            } else {
                rootNode.recycle()
                performClick(1325, 225)
            }
        } else {
            performClick(1325, 225)
        }

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "✅ Phase 3 완료 (45%)", Toast.LENGTH_SHORT).show()
        }

        val delay = randomDelay(1, 2)
        Handler(Looper.getMainLooper()).postDelayed({
            clickCloseDrawer()
        }, delay)
    }

    private fun clickCloseDrawer() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "❌ X 버튼 클릭", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val drawerTextNode = findNodeByText(rootNode, "바로가기")

            if (drawerTextNode != null) {
                val rect = Rect()
                drawerTextNode.getBoundsInScreen(rect)
                val drawerCenterY = rect.centerY()

                val xButtonX = if (screenWidth == 1440) {
                    1320
                } else {
                    (screenWidth * 0.917).toInt()
                }

                val xButtonY = drawerCenterY

                performClick(xButtonX, xButtonY)
                rootNode.recycle()

            } else {
                rootNode.recycle()
                val xButtonX = (screenWidth * 0.917).toInt()
                val xButtonY = (screenHeight * 0.094).toInt()
                performClick(xButtonX, xButtonY)
            }
        } else {
            val xButtonX = (screenWidth * 0.917).toInt()
            val xButtonY = (screenHeight * 0.094).toInt()
            performClick(xButtonX, xButtonY)
        }

        Handler(Looper.getMainLooper()).postDelayed({
            clickSearchBar()
        }, randomDelayMs(1800, 2200))
    }

// ========== 검색 및 플레이스 체류 시작 ==========

    private fun clickSearchBar() {
        checkPause()

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🔍 검색창 클릭", Toast.LENGTH_SHORT).show()
        }

        val searchBarX = screenWidth / 2
        val searchBarY = (screenHeight * 0.202).toInt()

        performClick(searchBarX, searchBarY)

        waitForPageLoadAndExecute("검색어 또는 URL", {
            typeSearchText()
        }, initialWaitSeconds = 1, maxWaitSeconds = 10)
    }

    private fun typeSearchText() {
        checkPause()
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "검색어 입력: $currentSearchKeyword", Toast.LENGTH_SHORT).show()
        }

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val editTextNode = findEditText(rootNode)
            if (editTextNode != null) {
                editTextNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)

                val arguments = android.os.Bundle()
                arguments.putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    currentSearchKeyword
                )
                editTextNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)

                val rect = Rect()
                editTextNode.getBoundsInScreen(rect)
                val keywordCenterY = rect.centerY()

                Handler(Looper.getMainLooper()).postDelayed({
                    val searchButtonX = if (screenWidth == 1440) {
                        1270
                    } else {
                        (screenWidth * 0.882).toInt()
                    }

                    val searchButtonY = keywordCenterY

                    performClick(searchButtonX, searchButtonY)

                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "🔍 검색 버튼 클릭!", Toast.LENGTH_SHORT).show()
                    }

                    waitForPageLoadAndExecute("플레이스", {
                        findAndClickPlace()
                    }, initialWaitSeconds = 5, maxWaitSeconds = 10)

                }, randomDelayMs(900, 1100))

            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "검색창을 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
                }
            }
            rootNode.recycle()
        }
    }

    private fun findAndClickPlace() {
        checkPause()
        logAllText("플레이스찾기")

        val rootNode = rootInActiveWindow ?: return
        val placeNode = findNodeByTextOnly(rootNode, "플레이스")
            ?: findNodeByTextOnly(rootNode, "PLACE")
            ?: findNodeByTextOnly(rootNode, "Place")

        if (placeNode != null) {
            val placeRect = Rect()
            placeNode.getBoundsInScreen(placeRect)

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "플레이스 발견!", Toast.LENGTH_SHORT).show()
            }
            rootNode.recycle()

            val delay = Random.nextLong(500, 1500)
            Handler(Looper.getMainLooper()).postDelayed({
                val clickY = placeRect.centerY() + 800
                performClick(screenWidth / 2, clickY)
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "플레이스 진입", Toast.LENGTH_SHORT).show()
                }

                waitForPageLoadAndExecute("목록보기", {
                    findAndClickListView()
                }, initialWaitSeconds = 3, maxWaitSeconds = 10)

            }, delay)
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "플레이스를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            }
            rootNode.recycle()
        }
    }

    private fun findAndClickListView() {
        checkPause()
        logAllText("목록보기찾기")

        if (findAndClickByText("목록보기") ||
            findAndClickByText("목록 보기") ||
            findAndClickByText("리스트보기") ||
            findAndClickByText("리스트")) {

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "목록보기 클릭!", Toast.LENGTH_SHORT).show()
            }

            val delay = Random.nextLong(500, 1500)
            Handler(Looper.getMainLooper()).postDelayed({
                swipeAttempts = 0
                findAndClickBusinessName()
            }, delay)
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "목록보기를 찾을 수 없습니다", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun findAndClickBusinessName() {
        checkPause()
        logAllText("업체명찾기_시도${swipeAttempts + 1}")

        val rootNode = rootInActiveWindow ?: return
        val businessNode = findNodeByText(rootNode, currentBusinessName)

        if (businessNode != null) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "업체명 발견: $currentBusinessName", Toast.LENGTH_SHORT).show()
            }
            clickNode(businessNode)
            rootNode.recycle()

            waitForPageLoadAndExecute("홈", {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ 플레이스 페이지 로딩 완료", Toast.LENGTH_SHORT).show()
                }

                val delay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    startPlaceStay()
                }, delay)
            }, initialWaitSeconds = 3, maxWaitSeconds = 10)

        } else {
            rootNode.recycle()

            if (swipeAttempts < maxSwipeAttempts) {
                swipeAttempts++
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "스와이프 중... (${swipeAttempts}/$maxSwipeAttempts)", Toast.LENGTH_SHORT).show()
                }

                val centerX = screenWidth / 2
                val startY = (screenHeight * 2) / 3
                val endY = screenHeight / 3
                performSwipe(centerX, startY, centerX, endY, 400)

                Handler(Looper.getMainLooper()).postDelayed({
                    findAndClickBusinessName()
                }, randomDelayMs(900, 1100))

            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "업체명을 찾을 수 없습니다", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun startPlaceStay() {
        checkPause()
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "🎯 플레이스 체류 시작!", Toast.LENGTH_LONG).show()
        }

        val tabs = mutableListOf("소식", "사진", "지도", "주변", "리뷰", "홈-정보")
        tabs.shuffle()

        val tabOrder = tabs.joinToString(" → ")
        android.util.Log.d("NaverCache", "========================================")
        android.util.Log.d("NaverCache", "📋 탭 순서: $tabOrder")
        android.util.Log.d("NaverCache", "========================================")

        val initialDelay = randomDelay(7, 12)
        Handler(Looper.getMainLooper()).postDelayed({
            executeTabsSequentially(tabs, 0)
        }, initialDelay)
    }

    private fun executeTabsSequentially(tabs: List<String>, index: Int) {
        checkPause()

        if (index >= tabs.size) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅✅✅ 모든 탭 완료! ✅✅✅", Toast.LENGTH_LONG).show()
            }
            android.util.Log.d("NaverCache", "========================================")
            android.util.Log.d("NaverCache", "✅ 플레이스 체류 완료! (100%)")
            android.util.Log.d("NaverCache", "========================================")

            closeAllAppsAndFinish()
            return
        }

        val currentTab = tabs[index]
        android.util.Log.d("NaverCache", "▶▶▶ [${index + 1}/${tabs.size}] $currentTab 탭 시작 ◀◀◀")

        when (currentTab) {
            "소식" -> executeNewsTab {
                val delay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    executeTabsSequentially(tabs, index + 1)
                }, delay)
            }
            "홈-정보" -> executeHomeAndInfoTab {
                val delay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    executeTabsSequentially(tabs, index + 1)
                }, delay)
            }
            "사진" -> executePhotoTab {
                val delay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    executeTabsSequentially(tabs, index + 1)
                }, delay)
            }
            "주변" -> executeAroundTab {
                val delay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    executeTabsSequentially(tabs, index + 1)
                }, delay)
            }
            "지도" -> executeMapTab {
                val delay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    executeTabsSequentially(tabs, index + 1)
                }, delay)
            }
            "리뷰" -> executeReviewTab {
                val delay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    executeTabsSequentially(tabs, index + 1)
                }, delay)
            }
        }
    }

    // ========== 소식 탭 ==========
    private fun executeNewsTab(onComplete: () -> Unit) {
        checkPause()
        android.util.Log.d("NaverCache", "📰 소식 탭 실행")

        Handler(Looper.getMainLooper()).postDelayed({
            var found = false
            for (attempt in 1..3) {
                if (findAndClickByTextExact("소식")) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✓ 소식 탭 클릭", Toast.LENGTH_SHORT).show()
                    }
                    found = true
                    break
                }
                Thread.sleep(1000)
            }

            if (found) {
                waitForPageLoadAndExecute("더보기", {
                    clickRandomMoreButtons(onComplete)
                }, initialWaitSeconds = 2, maxWaitSeconds = 10)
            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 소식 탭 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
        }, randomDelayMs(900, 1100))
    }

    private fun clickRandomMoreButtons(onComplete: () -> Unit) {
        val count = Random.nextInt(2, 4)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "더보기 ${count}개 클릭 예정", Toast.LENGTH_SHORT).show()
        }

        Handler(Looper.getMainLooper()).postDelayed({
            clickMoreButtonsRecursively(count, 0, onComplete)
        }, randomDelayMs(900, 1100))
    }

    private fun clickMoreButtonsRecursively(total: Int, current: Int, onComplete: () -> Unit) {
        checkPause()

        if (current >= total) {
            onComplete()
            return
        }

        if (findAndClickByText("더보기")) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "더보기 ${current + 1}/$total", Toast.LENGTH_SHORT).show()
            }

            Handler(Looper.getMainLooper()).postDelayed({
                clickMoreButtonsRecursively(total, current + 1, onComplete)
            }, randomDelayMs(1800, 2200))
        } else {
            onComplete()
        }
    }

    // ========== 홈 + 정보 탭 ==========
    private fun executeHomeAndInfoTab(onComplete: () -> Unit) {
        checkPause()
        android.util.Log.d("NaverCache", "🏠 홈 탭 실행")

        Handler(Looper.getMainLooper()).postDelayed({
            if (findAndClickByTextExact("홈")) {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "✓ 홈 탭 클릭", Toast.LENGTH_SHORT).show()
                }

                Handler(Looper.getMainLooper()).postDelayed({
                    val scrollCount = Random.nextInt(1, 4)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "홈 스크롤 ${scrollCount}회", Toast.LENGTH_SHORT).show()
                    }

                    for (i in 1..scrollCount) {
                        val randomX = Random.nextInt(screenWidth / 4, screenWidth * 3 / 4)
                        val startY = (screenHeight * 2) / 3
                        val endY = screenHeight / 3
                        performSwipe(randomX, startY, randomX, endY, 400)
                        Thread.sleep(Random.nextLong(450, 550))
                    }

                    Handler(Looper.getMainLooper()).postDelayed({
                        executeHomeActions(onComplete)
                    }, randomDelayMs(900, 1100))
                }, randomDelayMs(1800, 2200))

            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 홈 탭 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
        }, randomDelayMs(900, 1100))
    }

    private fun executeHomeActions(onComplete: () -> Unit) {
        checkPause()
        var addressFound = false
        for (attempt in 1..3) {
            if (findAndClickByText("주소")) {
                addressFound = true
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "주소 클릭", Toast.LENGTH_SHORT).show()
                }
                break
            }
            Thread.sleep(1000)
        }

        if (addressFound) {
            Handler(Looper.getMainLooper()).postDelayed({
                var streetViewFound = false
                for (attempt in 1..3) {
                    if (findAndClickByText("거리뷰")) {
                        streetViewFound = true
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(this, "거리뷰 클릭", Toast.LENGTH_SHORT).show()
                        }
                        break
                    }
                    Thread.sleep(1000)
                }

                if (streetViewFound) {
                    val delay = randomDelay(4, 6)
                    Handler(Looper.getMainLooper()).postDelayed({
                        performGlobalAction(GLOBAL_ACTION_BACK)
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(this, "거리뷰 뒤로가기", Toast.LENGTH_SHORT).show()
                        }

                        Handler(Looper.getMainLooper()).postDelayed({
                            executeInfoTab(onComplete)
                        }, randomDelayMs(1800, 2200))

                    }, delay)
                } else {
                    executeInfoTab(onComplete)
                }
            }, randomDelayMs(1800, 2200))
        } else {
            executeInfoTab(onComplete)
        }
    }

    private fun executeInfoTab(onComplete: () -> Unit) {
        checkPause()
        android.util.Log.d("NaverCache", "ℹ️ 정보 탭 실행")

        Handler(Looper.getMainLooper()).postDelayed({
            var infoFound = false
            for (attempt in 1..3) {
                if (findAndClickByTextExact("정보")) {
                    infoFound = true
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✓ 정보 탭 클릭", Toast.LENGTH_SHORT).show()
                    }
                    break
                }
                Thread.sleep(1000)
            }

            if (infoFound) {
                waitForPageLoadAndExecute("펼쳐보기", {
                    executeInfoActions(onComplete)
                }, initialWaitSeconds = 2, maxWaitSeconds = 10)
            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 정보 탭 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
        }, randomDelayMs(1800, 2200))
    }

    private fun executeInfoActions(onComplete: () -> Unit) {
        checkPause()
        Handler(Looper.getMainLooper()).postDelayed({
            var expandFound = false
            for (attempt in 1..3) {
                if (findAndClickByText("펼쳐보기")) {
                    expandFound = true
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "펼쳐보기 클릭", Toast.LENGTH_SHORT).show()
                    }
                    break
                }
                Thread.sleep(1000)
            }

            val scrollCount = Random.nextInt(1, 4)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "정보 스크롤 ${scrollCount}회", Toast.LENGTH_SHORT).show()
            }

            Handler(Looper.getMainLooper()).postDelayed({
                performScrollsRecursively(scrollCount, 0, onComplete)
            }, randomDelayMs(900, 1100))
        }, randomDelayMs(900, 1100))
    }

    // ========== 사진 탭 ==========
    private fun executePhotoTab(onComplete: () -> Unit) {
        checkPause()
        android.util.Log.d("NaverCache", "📷 사진 탭 실행")

        Handler(Looper.getMainLooper()).postDelayed({
            var found = false
            for (attempt in 1..3) {
                if (findAndClickByTextExact("사진")) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✓ 사진 탭 클릭", Toast.LENGTH_SHORT).show()
                    }
                    found = true
                    break
                }
                Thread.sleep(1000)
            }

            if (found) {
                waitForPageLoadAndExecute("이미지", {
                    executePhotoActions(onComplete)
                }, initialWaitSeconds = 2, maxWaitSeconds = 10)
            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 사진 탭 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
        }, randomDelayMs(900, 1100))
    }

    private fun executePhotoActions(onComplete: () -> Unit) {
        checkPause()
        val scrollCount = Random.nextInt(2, 5)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "사진 스크롤 ${scrollCount}회", Toast.LENGTH_SHORT).show()
        }

        Handler(Looper.getMainLooper()).postDelayed({
            performScrollsRecursively(scrollCount, 0) {
                val clickX = Random.nextInt(screenWidth / 10, screenWidth * 9 / 10)
                val clickY = Random.nextInt(screenHeight * 2 / 5, screenHeight * 4 / 5)

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "이미지 클릭", Toast.LENGTH_SHORT).show()
                }
                performClick(clickX, clickY)

                val loadDelay = randomDelay(3, 6)
                Handler(Looper.getMainLooper()).postDelayed({
                    val swipeCount = Random.nextInt(3, 10)
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "이미지 스와이프 ${swipeCount}회", Toast.LENGTH_SHORT).show()
                    }

                    Handler(Looper.getMainLooper()).postDelayed({
                        performHorizontalSwipesRecursively(swipeCount, 0) {
                            Handler(Looper.getMainLooper()).postDelayed({
                                performGlobalAction(GLOBAL_ACTION_BACK)
                                Handler(Looper.getMainLooper()).post {
                                    Toast.makeText(this, "사진 뒤로가기", Toast.LENGTH_SHORT).show()
                                }

                                Handler(Looper.getMainLooper()).postDelayed({
                                    onComplete()
                                }, randomDelayMs(1800, 2200))
                            }, randomDelayMs(900, 1100))
                        }
                    }, randomDelayMs(900, 1100))
                }, loadDelay)
            }
        }, randomDelayMs(900, 1100))
    }

    // ========== 주변 탭 ==========
    private fun executeAroundTab(onComplete: () -> Unit) {
        checkPause()
        android.util.Log.d("NaverCache", "🗺️ 주변 탭 실행")

        Handler(Looper.getMainLooper()).postDelayed({
            var found = false
            for (attempt in 1..3) {
                if (findAndClickByTextExact("주변")) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✓ 주변 탭 클릭", Toast.LENGTH_SHORT).show()
                    }
                    found = true
                    break
                }
                Thread.sleep(1000)
            }

            if (found) {
                Handler(Looper.getMainLooper()).postDelayed({
                    val options = listOf("놀거리", "명소")
                    val selected = options.random()

                    var optionFound = false
                    for (attempt in 1..3) {
                        if (findAndClickByText(selected)) {
                            Handler(Looper.getMainLooper()).post {
                                Toast.makeText(this, "✓ $selected 클릭", Toast.LENGTH_SHORT).show()
                            }
                            optionFound = true
                            break
                        }
                        Thread.sleep(1000)
                    }

                    val delay = randomDelay(2, 5)
                    Handler(Looper.getMainLooper()).postDelayed({
                        onComplete()
                    }, delay)

                }, randomDelayMs(1400, 1600))

            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 주변 탭 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
        }, randomDelayMs(900, 1100))
    }

    // ========== 지도 탭 ==========
    private fun executeMapTab(onComplete: () -> Unit) {
        checkPause()
        android.util.Log.d("NaverCache", "🗺️ 지도 탭 실행")

        Handler(Looper.getMainLooper()).postDelayed({
            var found = false
            for (attempt in 1..3) {
                if (findAndClickMapTabOnly()) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✓ 지도 탭 클릭", Toast.LENGTH_SHORT).show()
                    }
                    found = true
                    break
                }
                Thread.sleep(1000)
            }

            if (found) {
                val delay1 = randomDelay(1, 3)
                Handler(Looper.getMainLooper()).postDelayed({
                    findAndClickByText("정류장")
                    val delay2 = randomDelay(1, 3)
                    Handler(Looper.getMainLooper()).postDelayed({
                        findAndClickByText("주차장")
                        val delay3 = randomDelay(1, 3)
                        Handler(Looper.getMainLooper()).postDelayed({
                            if (findAndClickByText("업체 위치")) {
                                Handler(Looper.getMainLooper()).postDelayed({
                                    for (i in 1..3) {
                                        if (findAndClickByText("복사")) break
                                        Thread.sleep(500)
                                    }
                                    val delay4 = randomDelay(1, 3)
                                    Handler(Looper.getMainLooper()).postDelayed({
                                        onComplete()
                                    }, delay4)
                                }, randomDelayMs(2300, 2700))
                            } else {
                                onComplete()
                            }
                        }, delay3)
                    }, delay2)
                }, delay1)
            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 지도 탭 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
        }, randomDelayMs(900, 1100))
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
            if (childNode != null) findAllMapNodes(childNode, result)
        }
    }

    // ========== 리뷰 탭 ========== ⭐ Step N 적용!
    private fun executeReviewTab(onComplete: () -> Unit) {
        checkPause()
        android.util.Log.d("NaverCache", "⭐ 리뷰 탭 실행")

        Handler(Looper.getMainLooper()).postDelayed({
            var found = false
            for (attempt in 1..3) {
                if (findAndClickReviewTabOnly()) {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✓ 리뷰 탭 클릭", Toast.LENGTH_SHORT).show()
                    }
                    found = true
                    break
                }
                Thread.sleep(1000)
            }

            if (found) {
                Handler(Looper.getMainLooper()).postDelayed({
                    Handler(Looper.getMainLooper()).postDelayed({
                        executeReviewActions(onComplete)
                    }, randomDelayMs(2800, 3200))
                }, randomDelayMs(1800, 2200))
            } else {
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 리뷰 탭 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
        }, randomDelayMs(900, 1100))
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
            if (childNode != null) findAllReviewNodes(childNode, result)
        }
    }

    private fun executeReviewActions(onComplete: () -> Unit) {
        checkPause()
        val repeatCount = Random.nextInt(4, 7)
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this, "리뷰 스크롤+펼쳐서더보기 ${repeatCount}회", Toast.LENGTH_SHORT).show()
        }

        performReviewScrollAndMore(repeatCount, 0) {
            Handler(Looper.getMainLooper()).postDelayed({
                clickReaction(onComplete)
            }, randomDelayMs(900, 1100))
        }
    }

    private fun performReviewScrollAndMore(total: Int, current: Int, onComplete: () -> Unit) {
        checkPause()

        if (current >= total) {
            onComplete()
            return
        }

        val scrollCount = Random.nextInt(2, 7)
        performScrollsRecursively(scrollCount, 0) {
            Handler(Looper.getMainLooper()).postDelayed({
                findAndClickByText("펼쳐서 더보기") || findAndClickByText("펼쳐서더보기")
                val delay = randomDelay(2, 5)
                Handler(Looper.getMainLooper()).postDelayed({
                    performReviewScrollAndMore(total, current + 1, onComplete)
                }, delay)
            }, randomDelayMs(2300, 2700))
        }
    }

    // ⭐ Step N: 반응 남기기 (완전 변경)
    private fun clickReaction(onComplete: () -> Unit) {
        checkPause()

        android.util.Log.d("AutoClick", "━━━━━━━━━━━━━━━━━━━━━━")
        android.util.Log.d("AutoClick", "💚 반응 남기기 검색 시작")

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val allReactionNodes = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
            findAllReactionNodes(rootNode, allReactionNodes)

            android.util.Log.d("AutoClick", "전체 '반응 남기기' 개수: ${allReactionNodes.size}")

            if (allReactionNodes.isEmpty()) {
                android.util.Log.d("AutoClick", "⚠️ 반응 남기기 없음")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 반응 남기기 없음", Toast.LENGTH_SHORT).show()
                }
                rootNode.recycle()
                onComplete()
                return
            }

            val unreactedNodes = allReactionNodes.filter { (node, rect) ->
                val hasReacted = hasAlreadyReacted(rootNode, rect)
                if (hasReacted) {
                    android.util.Log.d("AutoClick", "  [제외] Y=${rect.top} (이미 반응함)")
                } else {
                    android.util.Log.d("AutoClick", "  [유효] Y=${rect.top} (반응 안함)")
                }
                !hasReacted
            }

            android.util.Log.d("AutoClick", "유효한 '반응 남기기' 개수: ${unreactedNodes.size}")

            if (unreactedNodes.isEmpty()) {
                android.util.Log.d("AutoClick", "⚠️ 모두 반응함")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 이미 모든 리뷰에 반응함", Toast.LENGTH_SHORT).show()
                }
                rootNode.recycle()
                onComplete()
                return
            }

            val sortedNodes = unreactedNodes.sortedBy { (_, rect) -> rect.top }
            val (selectedNode, selectedRect) = sortedNodes.first()

            android.util.Log.d("AutoClick", "✅ 선택: Y=${selectedRect.top}")
            android.util.Log.d("AutoClick", "━━━━━━━━━━━━━━━━━━━━━━")

            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this, "✅ 반응 남기기 발견!", Toast.LENGTH_SHORT).show()
            }

            clickNode(selectedNode)
            rootNode.recycle()

            Handler(Looper.getMainLooper()).postDelayed({
                clickEmoticonByNode(onComplete)
            }, randomDelayMs(1800, 2200))
        } else {
            onComplete()
        }
    }

    private fun findAllReactionNodes(
        node: AccessibilityNodeInfo,
        result: MutableList<Pair<AccessibilityNodeInfo, Rect>>
    ) {
        val nodeText = node.text?.toString()?.trim() ?: ""

        if (nodeText == "반응 남기기") {
            val rect = Rect()
            node.getBoundsInScreen(rect)

            val clickableNode = if (node.isClickable) {
                node
            } else {
                findClickableParent(node)
            }

            if (clickableNode != null) {
                result.add(Pair(clickableNode, rect))
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                findAllReactionNodes(child, result)
            }
        }
    }

    private fun hasAlreadyReacted(rootNode: AccessibilityNodeInfo, reactionRect: Rect): Boolean {
        val searchMargin = 500
        val verticalMargin = 200

        return findNimOiNearby(
            rootNode,
            reactionRect.left - searchMargin,
            reactionRect.top - verticalMargin,
            reactionRect.right + searchMargin,
            reactionRect.bottom + verticalMargin
        )
    }

    private fun findNimOiNearby(
        node: AccessibilityNodeInfo,
        leftBound: Int,
        topBound: Int,
        rightBound: Int,
        bottomBound: Int
    ): Boolean {
        val nodeText = node.text?.toString() ?: ""

        if (nodeText.contains("님 외")) {
            val rect = Rect()
            node.getBoundsInScreen(rect)

            if (rect.left >= leftBound && rect.top >= topBound &&
                rect.right <= rightBound && rect.bottom <= bottomBound) {

                android.util.Log.d("AutoClick", "  '님 외' 발견: 위치=(${rect.left}, ${rect.top})")
                return true
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i)
            if (child != null) {
                if (findNimOiNearby(child, leftBound, topBound, rightBound, bottomBound)) {
                    return true
                }
            }
        }

        return false
    }

    private fun clickEmoticonByNode(onComplete: () -> Unit) {
        checkPause()

        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            val emoticonNames = listOf("도움돼요", "싶어요", "멋져요", "재밌어요")
            val selectedName = emoticonNames.random()

            android.util.Log.d("AutoClick", "━━━━━━━━━━━━━━━━━━━━━━")
            android.util.Log.d("AutoClick", "💚 이모티콘 검색: $selectedName")

            val emoticonNode = findNodeByText(rootNode, selectedName)
            if (emoticonNode != null) {
                android.util.Log.d("AutoClick", "✅ $selectedName 버튼 발견!")
                android.util.Log.d("AutoClick", "━━━━━━━━━━━━━━━━━━━━━━")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "💚 $selectedName 클릭!", Toast.LENGTH_SHORT).show()
                }

                clickNode(emoticonNode)

                Handler(Looper.getMainLooper()).postDelayed({
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(this, "✅ $selectedName 반응 완료!", Toast.LENGTH_SHORT).show()
                    }
                    Handler(Looper.getMainLooper()).postDelayed({
                        onComplete()
                    }, randomDelayMs(900, 1100))
                }, randomDelayMs(2800, 3200))
            } else {
                android.util.Log.d("AutoClick", "⚠️ 이모티콘 버튼 못 찾음")
                android.util.Log.d("AutoClick", "━━━━━━━━━━━━━━━━━━━━━━")

                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "⚠️ 이모티콘 못 찾음", Toast.LENGTH_SHORT).show()
                }
                onComplete()
            }
            rootNode.recycle()
        } else {
            onComplete()
        }
    }

// ========== 유틸리티 함수 ==========

    private fun randomDelay(minSeconds: Int, maxSeconds: Int): Long {
        return Random.nextLong(minSeconds * 1000L, (maxSeconds + 1) * 1000L)
    }

    private fun randomDelayMs(minMs: Int, maxMs: Int): Long {
        return Random.nextLong(minMs.toLong(), maxMs.toLong() + 1)
    }

    private fun performClick(x: Int, y: Int) {
        // ±10px 랜덤 오차 추가
        val randomX = (x + Random.nextInt(-10, 11)).coerceIn(0, screenWidth)
        val randomY = (y + Random.nextInt(-10, 11)).coerceIn(0, screenHeight)

        // 클릭 지속 시간 랜덤화 (80~120ms)
        val duration = Random.nextLong(80, 121)

        val path = Path()
        path.moveTo(randomX.toFloat(), randomY.toFloat())
        val gestureDescription = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        dispatchGesture(gestureDescription, null, null)

        android.util.Log.d("AutoClick", "클릭: ($x, $y) → 실제: ($randomX, $randomY)")
    }

    private fun performSwipe(startX: Int, startY: Int, endX: Int, endY: Int, duration: Long = 300) {
        // 시작/끝점 ±10px 랜덤화
        val randomStartX = (startX + Random.nextInt(-10, 11)).coerceIn(0, screenWidth)
        val randomStartY = (startY + Random.nextInt(-10, 11)).coerceIn(0, screenHeight)
        val randomEndX = (endX + Random.nextInt(-10, 11)).coerceIn(0, screenWidth)
        val randomEndY = (endY + Random.nextInt(-10, 11)).coerceIn(0, screenHeight)

        // 지속시간 랜덤화 (±50ms)
        val randomDuration = (duration + Random.nextLong(-50, 51)).coerceAtLeast(100)

        val path = Path()
        path.moveTo(randomStartX.toFloat(), randomStartY.toFloat())
        path.lineTo(randomEndX.toFloat(), randomEndY.toFloat())
        val gestureDescription = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, randomDuration))
            .build()
        dispatchGesture(gestureDescription, null, null)
    }

    private fun performScrollsRecursively(total: Int, current: Int, onComplete: () -> Unit) {
        checkPause()
        if (current >= total) {
            onComplete()
            return
        }
        val centerX = screenWidth / 2
        val startY = (screenHeight * 2) / 3
        val endY = screenHeight / 3
        performSwipe(centerX, startY, centerX, endY, 400)
        Handler(Looper.getMainLooper()).postDelayed({
            performScrollsRecursively(total, current + 1, onComplete)
        }, randomDelayMs(1400, 1600))
    }

    private fun performHorizontalSwipesRecursively(total: Int, current: Int, onComplete: () -> Unit) {
        checkPause()
        if (current >= total) {
            onComplete()
            return
        }
        val startX = screenWidth * 4 / 5
        val endX = screenWidth / 5
        val centerY = screenHeight / 2
        performSwipe(startX, centerY, endX, centerY, 400)
        Handler(Looper.getMainLooper()).postDelayed({
            performHorizontalSwipesRecursively(total, current + 1, onComplete)
        }, randomDelayMs(1400, 1600))
    }

    private fun waitForPageLoadAndExecute(
        checkElement: String,
        onLoaded: () -> Unit,
        initialWaitSeconds: Int = 5,
        maxWaitSeconds: Int = 15,
        checkIntervalMs: Long = 500
    ) {
        Handler(Looper.getMainLooper()).postDelayed({
            var attempts = 0
            val maxAttempts = (maxWaitSeconds * 1000) / checkIntervalMs.toInt()

            fun checkAndExecute() {
                attempts++
                val rootNode = rootInActiveWindow
                if (rootNode != null) {
                    val found = findNodeByTextOnly(rootNode, checkElement) != null ||
                            findNodeByText(rootNode, checkElement) != null
                    rootNode.recycle()

                    if (found) {
                        val delay = Random.nextLong(500, 1500)
                        Handler(Looper.getMainLooper()).postDelayed({
                            onLoaded()
                        }, delay)
                        return
                    }
                }

                if (attempts < maxAttempts) {
                    Handler(Looper.getMainLooper()).postDelayed({
                        checkAndExecute()
                    }, checkIntervalMs)
                } else {
                    onLoaded()
                }
            }
            checkAndExecute()
        }, initialWaitSeconds * 1000L)
    }

    private fun findEditText(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val className = node.className?.toString()
        if (className == "android.widget.EditText") return node
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                val result = findEditText(childNode)
                if (result != null) return result
            }
        }
        return null
    }

    private fun findNodeByTextOnly(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString()?.lowercase() ?: ""
        val nodeDesc = node.contentDescription?.toString()?.lowercase() ?: ""

        if (nodeText.contains(text.lowercase()) || nodeDesc.contains(text.lowercase())) {
            return node
        }

        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                val result = findNodeByTextOnly(childNode, text)
                if (result != null) return result
            }
        }
        return null
    }

    private fun findAndClickByText(text: String): Boolean {
        val rootNode = rootInActiveWindow ?: return false
        val targetNode = findNodeByText(rootNode, text)
        if (targetNode != null) {
            clickNode(targetNode)
            rootNode.recycle()
            return true
        }
        rootNode.recycle()
        return false
    }

    private fun findAndClickByTextExact(text: String): Boolean {
        val rootNode = rootInActiveWindow ?: return false
        val targetNode = findNodeByTextExact(rootNode, text)
        if (targetNode != null) {
            clickNode(targetNode)
            rootNode.recycle()
            return true
        }
        rootNode.recycle()
        return false
    }

    private fun findAndClickByDescription(description: String): Boolean {
        val rootNode = rootInActiveWindow ?: return false
        val targetNode = findNodeByDescription(rootNode, description)
        if (targetNode != null) {
            clickNode(targetNode)
            rootNode.recycle()
            return true
        }
        rootNode.recycle()
        return false
    }

    private fun findAndClickLeftTopImage(): Boolean {
        val rootNode = rootInActiveWindow ?: return false
        val images = mutableListOf<Pair<AccessibilityNodeInfo, Rect>>()
        findAllImages(rootNode, images)

        for ((node, rect) in images) {
            if (rect.left < 200 && rect.top < 300) {
                clickNode(node)
                rootNode.recycle()
                return true
            }
        }
        rootNode.recycle()
        return false
    }

    private fun findAllImages(node: AccessibilityNodeInfo, result: MutableList<Pair<AccessibilityNodeInfo, Rect>>) {
        val className = node.className?.toString()
        if ((className == "android.widget.ImageView" || className == "android.widget.ImageButton") &&
            (node.isClickable || node.parent?.isClickable == true)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            result.add(Pair(node, rect))
        }
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) findAllImages(childNode, result)
        }
    }

    private fun logAllText(stage: String) {
        val rootNode = rootInActiveWindow
        if (rootNode != null) {
            android.util.Log.d("NaverCache", "========== $stage ==========")
            getAllText(rootNode)
            rootNode.recycle()
        }
    }

    private fun getAllText(node: AccessibilityNodeInfo) {
        val text = node.text?.toString()
        val desc = node.contentDescription?.toString()
        if (!text.isNullOrEmpty()) {
            android.util.Log.d("NaverCache", "텍스트: $text")
        }
        if (!desc.isNullOrEmpty()) {
            android.util.Log.d("NaverCache", "설명: $desc")
        }
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) getAllText(childNode)
        }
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
                if (result != null) return result
            }
        }
        return null
    }

    private fun findNodeByTextExact(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        val nodeText = node.text?.toString()?.trim() ?: ""
        if (nodeText.equals(text, ignoreCase = true)) {
            return if (node.isClickable) node else findClickableParent(node)
        }
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                val result = findNodeByTextExact(childNode, text)
                if (result != null) return result
            }
        }
        return null
    }

    private fun findNodeByDescription(node: AccessibilityNodeInfo, description: String): AccessibilityNodeInfo? {
        val nodeDesc = node.contentDescription?.toString()?.lowercase() ?: ""
        if (nodeDesc.contains(description.lowercase())) {
            return if (node.isClickable) node else findClickableParent(node)
        }
        for (i in 0 until node.childCount) {
            val childNode = node.getChild(i)
            if (childNode != null) {
                val result = findNodeByDescription(childNode, description)
                if (result != null) return result
            }
        }
        return null
    }

    private fun findClickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var parent = node.parent
        while (parent != null) {
            if (parent.isClickable) return parent
            parent = parent.parent
        }
        return node
    }

    private fun clickNode(node: AccessibilityNodeInfo) {
        if (node.isClickable) {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } else {
            val clickableParent = findClickableParent(node)
            if (clickableParent != null && clickableParent.isClickable) {
                clickableParent.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } else {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                performClick(rect.centerX(), rect.centerY())
            }
        }
    }

    // ========== 일시정지/재개 기능 ==========
    fun pauseMacro() {
        isPaused = true
        android.util.Log.d("NaverCache", "⏸️ 매크로 일시정지")
    }

    fun resumeMacro() {
        isPaused = false
        synchronized(pauseLock) {
            pauseLock.notifyAll()
        }
        android.util.Log.d("NaverCache", "▶️ 매크로 재개")
    }

    private fun checkPause() {
        while (isPaused) {
            synchronized(pauseLock) {
                try {
                    pauseLock.wait()
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
            }
        }
    }

    // ========== 매크로 종료 (NOTP 앱으로 복귀) ==========
    fun closeAllAppsAndFinish() {
        android.util.Log.d("NaverCache", "✅ 매크로 완료! 네이버 앱 종료")

        val closeX = (screenWidth * 0.083).toInt()
        val closeY = (screenHeight * 0.907).toInt()

        performClick(closeX, closeY)

        Handler(Looper.getMainLooper()).postDelayed({
            performGlobalAction(GLOBAL_ACTION_BACK)

            Handler(Looper.getMainLooper()).postDelayed({
                performGlobalAction(GLOBAL_ACTION_BACK)

                Handler(Looper.getMainLooper()).postDelayed({
                    returnToNOTPApp()

                    if (isRunningPumasi) {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(this, "✅ 완료! 다음 타겟 준비 중...", Toast.LENGTH_SHORT).show()
                        }

                        Handler(Looper.getMainLooper()).postDelayed({
                            onMacroComplete()
                        }, randomDelayMs(2800, 3200))
                    } else {
                        Handler(Looper.getMainLooper()).post {
                            Toast.makeText(this, "✅ 매크로 완료!", Toast.LENGTH_LONG).show()
                        }
                    }
                }, randomDelayMs(900, 1100))
            }, randomDelayMs(450, 550))
        }, randomDelayMs(1400, 1600))
    }

    private fun returnToNOTPApp() {
        try {
            val intent = packageManager.getLaunchIntentForPackage("com.example.autoairplanemode")
            if (intent != null) {
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                startActivity(intent)
                android.util.Log.d("AutoClick", "✅ NOTP 앱으로 복귀")
            }
        } catch (e: Exception) {
            android.util.Log.e("AutoClick", "❌ NOTP 앱 복귀 실패: ${e.message}")
        }
    }
}