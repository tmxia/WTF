package top.easelink.lcg.utils

import android.view.View

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import top.easelink.lcg.appinit.LCGApp
import top.easelink.lcg.network.JsoupClient
import top.easelink.lcg.network.LCGCookieJar
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

object SignInManager {

    private const val APPLY_TASK_URL = "https://www.52pojie.cn/home.php?mod=task&do=apply&id=2"

    



    const val SIGN_IN_PAGE_URL = "https://www.52pojie.cn/home.php?mod=task&do=apply&id=2"

    
    private const val SIGN_TIMEOUT_MS = 90_000L
    
    private const val CHECK_TIMEOUT_MS = 15_000L


    private const val HTTP_SIGN_IN_TIMEOUT_MS = 25_000L
    
    private val POLL_DELAYS = longArrayOf(1200L, 2600L, 4000L)

    private val mainHandler = Handler(Looper.getMainLooper())

    private var verifyDialog: Dialog? = null
    private var webViewRef: WebView? = null
    private var parentRef: ViewGroup? = null
    private var timeoutRunnable: Runnable? = null

    
    private val statusProbeRunning = AtomicBoolean(false)

    private val silentSignInRunning = AtomicBoolean(false)

    private val httpSignInRunning = AtomicBoolean(false)

    private val httpScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 纯 HTTP 签到的判定结果。 */
    private enum class HttpSignInOutcome { SUCCESS, ALREADY, LOGIN_EXPIRED, UNKNOWN }

    /** 站点对"今天已经签过"的提示，避免把重复签到误判成失败。 */
    private val ALREADY_SIGNED_MARKS =
        listOf("已经签到", "已签到", "已完成过", "已经申请", "已申请")

    
    private val phantomWebViews: MutableSet<WebView> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<WebView, Boolean>()))

    

    fun updateLocalSignInTime() {
        SharedPreferencesHelper.getUserSp().edit {
            putLong("sp_key_last_sign_in_at", System.currentTimeMillis())
        }
    }

    
    fun clearSignInState() {
        SharedPreferencesHelper.getUserSp().edit { remove("sp_key_last_sign_in_at") }
    }

    fun isSignedToday(): Boolean {
        val sp = SharedPreferencesHelper.getUserSp()
        val lastTime = sp.getLong("sp_key_last_sign_in_at", 0L)
        if (lastTime == 0L) return false
        val lastCal = java.util.Calendar.getInstance().apply { timeInMillis = lastTime }
        val todayCal = java.util.Calendar.getInstance()
        return lastCal.get(java.util.Calendar.YEAR) == todayCal.get(java.util.Calendar.YEAR) &&
                lastCal.get(java.util.Calendar.DAY_OF_YEAR) == todayCal.get(java.util.Calendar.DAY_OF_YEAR)
    }

    

    fun performSignIn(onResult: (String, String) -> Unit) {
        performSignIn(LCGApp.context, onResult)
    }

    /**
     * 签到入口：先用纯 HTTP 走一次任务申请（网络层会静默解算问答盾），
     * 确认成功就直接收口；未确认才升级到不可见 WebView，仍不行再让用户人工过验证。
     */
    fun performSignIn(context: Context, onResult: (String, String) -> Unit) {
        mainHandler.post {
            if (isSignedToday()) {
                withResult(onResult, "ALREADY_DONE", "今日已签到")
                return@post
            }
            runHttpSignIn(onResult) {
                runSilentSignIn(context, onResult) {
                    val activity = context as? Activity
                    if (activity != null && !activity.isFinishing) {
                        startWebViewSignIn(activity, onResult)
                    } else {
                        withResult(onResult, "FAILED", "当前无法启动验证界面，请进入「我的」手动签到")
                    }
                }
            }
        }
    }

    /**
     * 直接请求任务申请链接：对站点而言这个 GET 本身就是签到动作。
     * 网络层已负责静默解盾，因此正常联网 + 已登录时无需任何 WebView。
     */
    private suspend fun requestSignInPage(): HttpSignInOutcome {
        val doc = runCatching {
            JsoupClient.sendGetRequestWithUrl(APPLY_TASK_URL, enableWafPopup = false)
        }.getOrNull() ?: return HttpSignInOutcome.UNKNOWN

        val text = buildString {
            doc.getElementById("messagetext")?.text()?.let { append(it).append(' ') }
            doc.selectFirst(".alert_info")?.text()?.let { append(it).append(' ') }
        }.trim()

        return when {
            isLoginExpired(text) -> HttpSignInOutcome.LOGIN_EXPIRED
            ALREADY_SIGNED_MARKS.any { text.contains(it) } -> HttpSignInOutcome.ALREADY
            isSignInSuccess(text) -> HttpSignInOutcome.SUCCESS
            else -> HttpSignInOutcome.UNKNOWN
        }
    }

    private fun runHttpSignIn(
        onResult: (String, String) -> Unit,
        onEscalate: () -> Unit
    ) {
        if (!httpSignInRunning.compareAndSet(false, true)) {
            onEscalate()
            return
        }
        httpScope.launch {
            val outcome = withTimeoutOrNull(HTTP_SIGN_IN_TIMEOUT_MS) { requestSignInPage() }
                ?: HttpSignInOutcome.UNKNOWN
            httpSignInRunning.set(false)
            mainHandler.post {
                when (outcome) {
                    HttpSignInOutcome.SUCCESS -> {
                        updateLocalSignInTime()
                        withResult(onResult, "SUCCESS", "签到成功！")
                    }
                    HttpSignInOutcome.ALREADY -> {
                        updateLocalSignInTime()
                        withResult(onResult, "ALREADY_DONE", "今日已签到")
                    }
                    HttpSignInOutcome.LOGIN_EXPIRED ->
                        withResult(onResult, "FAILED", "登录已失效，请重新登录")
                    HttpSignInOutcome.UNKNOWN -> onEscalate()
                }
            }
        }
    }

    

    @SuppressLint("SetJavaScriptEnabled")
    private fun startWebViewSignIn(activity: Activity, onResult: (String, String) -> Unit) {
        val finished = AtomicBoolean(false)
        var verifySeen = false
        var reloadedAfterVerify = false

        val parentView: ViewGroup =
            (activity.window?.decorView as? ViewGroup) ?: FrameLayout(activity)

        val webView = WebView(activity).apply {
            WebViewConfigurator.setupStandardWebView(this)
            
            // ⚡ 强制覆盖底层配置：伪装纯正 Chrome UA，关闭所有拦截，防止瑞数盾白屏
            settings.apply {
                userAgentString = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                blockNetworkImage = false // 恢复加载网络图片
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            
            // 移除任何可能阻断 Canvas 指纹的软件渲染
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }
        webViewRef = webView
        parentRef = parentView

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        
                            Timber.d("SignInManager: 跳过清理 wzws_sid")

        
        LCGCookieJar.cookiesForUrl("https://www.52pojie.cn/").let { savedCookies ->
            if (savedCookies.isNotEmpty()) {
                val cookieStr = savedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                CookieManager.getInstance().setCookie("https://www.52pojie.cn/", cookieStr)
            }
        }
        CookieManager.getInstance().flush()

        fun finish(status: String, msg: String, finalUrl: String? = null) {
            if (!finished.compareAndSet(false, true)) return
            cancelTimeout()
            if (status == "SUCCESS") updateLocalSignInTime()
            syncCookies(finalUrl ?: webView.url)
            releaseWebView(webView, parentView)
            dismissDialog()
            withResult(onResult, status, msg)
        }

        val pollTasks = mutableListOf<Runnable>()

        fun scheduleResultPoll(currentUrl: String?) {
            POLL_DELAYS.forEachIndexed { index, delay ->
                val task = Runnable {
                    if (finished.get()) return@Runnable
                    evaluatePageText(webView) { text ->
                        if (finished.get()) return@evaluatePageText
                        when {
                            isLoginExpired(text) -> finish("FAILED", "登录已失效，请重新登录", currentUrl)
                            isVerifyPage(currentUrl, text) -> Unit 
                            isSignInSuccess(text) -> finish("SUCCESS", "签到成功！", currentUrl)
                            text.isBlank() -> Unit 
                            index == POLL_DELAYS.lastIndex ->
                                finish("FAILED", "未能确认签到状态，请稍后在网页端核实", currentUrl)
                            else -> Unit 
                        }
                    }
                }
                pollTasks.add(task)
                mainHandler.postDelayed(task, delay)
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (isVerifyUrl(url)) verifySeen = true
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                syncCookies(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                syncCookies(url)

                evaluatePageText(view) { text ->
                    if (finished.get()) return@evaluatePageText

                    if (isVerifyUrl(url) || isVerifyText(text)) {
                        verifySeen = true
                        return@evaluatePageText
                    }

                    
                    // 已移除强制重载以适配 WAF 滑块

                    scheduleResultPoll(url)
                }
            }
        }

        
        val timeout = Runnable {
            if (!finished.get()) {
                Timber.w("签到流程超时，回调失败并释放界面")
                finish("FAILED", "验证超时，请稍后重试")
            }
        }
        timeoutRunnable = timeout
        mainHandler.postDelayed(timeout, SIGN_TIMEOUT_MS)

        webView.loadUrl(APPLY_TASK_URL)
        showVerifyDialog(activity, webView) {
            finish("FAILED", "已取消签到")
        }
    }

    

    @SuppressLint("SetJavaScriptEnabled")
    fun checkSignInStatus(context: Context, onResult: (Boolean) -> Unit) {
        
        // 本地已记录今日签到就不再打网络，避免每次进页面都重复请求任务页
        if (isSignedToday()) {
            onResult(true)
            return
        }
        if (!statusProbeRunning.compareAndSet(false, true)) {
            onResult(isSignedToday())
            return
        }
        // 先用纯 HTTP 探一次：网络层静默解盾后返回的就是站点真实签到结果，
        // 命中即无需再挂不可见 WebView（也避免探测 WebView 顺带触发风控）。
        httpScope.launch {
            val outcome = withTimeoutOrNull(HTTP_SIGN_IN_TIMEOUT_MS) { requestSignInPage() }
                ?: HttpSignInOutcome.UNKNOWN
            when (outcome) {
                HttpSignInOutcome.SUCCESS, HttpSignInOutcome.ALREADY -> {
                    if (!isSignedToday()) updateLocalSignInTime()
                    statusProbeRunning.set(false)
                    mainHandler.post { onResult(true) }
                }
                HttpSignInOutcome.LOGIN_EXPIRED -> {
                    statusProbeRunning.set(false)
                    mainHandler.post { onResult(isSignedToday()) }
                }
                HttpSignInOutcome.UNKNOWN ->
                    mainHandler.post { probeSignInStatusWithWebView(context, onResult) }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun probeSignInStatusWithWebView(context: Context, onResult: (Boolean) -> Unit) {
        var finished = false
        try {
            val activity = context as? Activity
            val parentView: ViewGroup =
                (activity?.window?.decorView as? ViewGroup) ?: FrameLayout(LCGApp.context)

            val webView = WebView(context).apply {
                WebViewConfigurator.setupStandardWebView(this)

                layoutParams = ViewGroup.LayoutParams(1, 1)
                alpha = 0f
                visibility = View.INVISIBLE
                isFocusable = false
                isClickable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            parentView.addView(webView)
            phantomWebViews.add(webView)

            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
            LCGCookieJar.cookiesForUrl("https://www.52pojie.cn/").let { savedCookies ->
                if (savedCookies.isNotEmpty()) {
                    val cookieStr = savedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                    CookieManager.getInstance().setCookie("https://www.52pojie.cn/", cookieStr)
                }
            }
            CookieManager.getInstance().flush()

            val done = AtomicBoolean(false)
            var timeout: Runnable? = null
            fun release(result: Boolean) {
                if (!done.compareAndSet(false, true)) return
                timeout?.let { mainHandler.removeCallbacks(it) }
                syncCookies(webView.url)
                releaseWebView(webView, parentView)
                phantomWebViews.remove(webView)
                statusProbeRunning.set(false)
                finished = true
                if (result && !isSignedToday()) updateLocalSignInTime()
                onResult(result)
            }

            timeout = Runnable { release(isSignedToday()) }
            mainHandler.postDelayed(timeout, CHECK_TIMEOUT_MS)

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    syncCookies(url)
                    if (isVerifyUrl(url)) {
                        release(isSignedToday())
                        return
                    }
                    mainHandler.postDelayed({
                        evaluatePageText(view) { text ->
                            when {
                                isVerifyText(text) -> release(isSignedToday())
                                isSignInSuccess(text) -> {
                                    updateLocalSignInTime()
                                    release(true)
                                }

                                else -> release(false)
                            }
                        }
                    }, 2500L)
                }
            }
            webView.loadUrl(APPLY_TASK_URL)
        } catch (e: Exception) {
            Timber.e(e, "签到状态探测失败")
            if (!finished) {
                phantomWebViews.forEach { wv ->
                    runCatching {
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.destroy()
                    }
                }
                phantomWebViews.clear()
                statusProbeRunning.set(false)
                finished = true
                onResult(isSignedToday())
            }
        }
    }

    



    @SuppressLint("SetJavaScriptEnabled")
    private fun runSilentSignIn(
        context: Context,
        onResult: (String, String) -> Unit,
        onEscalate: () -> Unit
    ) {
        if (!silentSignInRunning.compareAndSet(false, true)) {
            withResult(
                onResult,
                if (isSignedToday()) "ALREADY_DONE" else "FAILED",
                if (isSignedToday()) "今日已签到" else "签到正在处理中"
            )
            return
        }
        mainHandler.post {
            var finished = false
            try {
                val activity = context as? Activity
                val parentView: ViewGroup =
                    (activity?.window?.decorView as? ViewGroup) ?: FrameLayout(LCGApp.context)

                val webView = WebView(context).apply {
                    WebViewConfigurator.setupStandardWebView(this)
                    layoutParams = ViewGroup.LayoutParams(1, 1)
                    alpha = 0f
                    visibility = View.INVISIBLE
                    isFocusable = false
                    isClickable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                parentView.addView(webView)
                phantomWebViews.add(webView)

                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
                LCGCookieJar.cookiesForUrl("https://www.52pojie.cn/").let { savedCookies ->
                    if (savedCookies.isNotEmpty()) {
                        val cookieStr = savedCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                        CookieManager.getInstance().setCookie("https://www.52pojie.cn/", cookieStr)
                    }
                }
                CookieManager.getInstance().flush()

                val done = AtomicBoolean(false)
                var timeout: Runnable? = null

                fun release(status: String, msg: String, escalate: Boolean) {
                    if (!done.compareAndSet(false, true)) return
                    timeout?.let { mainHandler.removeCallbacks(it) }
                    syncCookies(webView.url)
                    releaseWebView(webView, parentView)
                    phantomWebViews.remove(webView)
                    silentSignInRunning.set(false)
                    finished = true
                    if (status == "SUCCESS") updateLocalSignInTime()
                    if (escalate) onEscalate() else withResult(onResult, status, msg)
                }

                timeout = Runnable {
                    release(
                        if (isSignedToday()) "ALREADY_DONE" else "FAILED",
                        if (isSignedToday()) "今日已签到" else "静默签到未确认，转入验证流程",
                        !isSignedToday()
                    )
                }
                mainHandler.postDelayed(timeout, CHECK_TIMEOUT_MS)

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        syncCookies(url)
                        if (isVerifyUrl(url)) {
                            release(
                                if (isSignedToday()) "ALREADY_DONE" else "FAILED",
                                if (isSignedToday()) "今日已签到" else "需要完成安全验证",
                                !isSignedToday()
                            )
                            return
                        }
                        mainHandler.postDelayed({
                            evaluatePageText(view) { text ->
                                when {
                                    isLoginExpired(text) ->
                                        release("FAILED", "登录已失效，请重新登录", false)
                                    isVerifyText(text) ->
                                        release(
                                            if (isSignedToday()) "ALREADY_DONE" else "FAILED",
                                            if (isSignedToday()) "今日已签到" else "需要完成安全验证",
                                            !isSignedToday()
                                        )
                                    isSignInSuccess(text) ->
                                        release("SUCCESS", "签到成功！", false)
                                    else ->
                                        release("FAILED", "未确认签到状态", true)
                                }
                            }
                        }, 2500L)
                    }
                }
                webView.loadUrl(APPLY_TASK_URL)
            } catch (e: Exception) {
                Timber.e(e, "静默签到流程失败")
                if (!finished) {
                    phantomWebViews.forEach { wv ->
                        runCatching {
                            (wv.parent as? ViewGroup)?.removeView(wv)
                            wv.destroy()
                        }
                    }
                    phantomWebViews.clear()
                    silentSignInRunning.set(false)
                    finished = true
                    onEscalate()
                }
            }
        }
    }

    fun sweepPhantomWebViews() {
        if (phantomWebViews.isEmpty()) return
        mainHandler.post {
            val snapshot = phantomWebViews.toList()
            snapshot.forEach { wv ->
                runCatching {
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    wv.stopLoading()
                    wv.destroy()
                }.onFailure { Timber.w(it, "清扫探测 WebView 失败") }
                phantomWebViews.remove(wv)
            }
            statusProbeRunning.set(false)
            Timber.d("已清扫遗留探测 WebView: %d", snapshot.size)
        }
    }

    

    private fun isVerifyUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return listOf(
            "waf_text_verify", "waf_zw_verify", "wzws", "seccode",
            "captcha", "securityverify"
        ).any { url.contains(it, ignoreCase = true) }
    }

    private fun isVerifyText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return listOf(
            "请完成安全验证", "验证码访问", "安全验证", "完成验证",
            "输入验证码", "验证码错误", "滑动或点击", "wzws", "waf_zw_verify"
        ).any { text.contains(it, ignoreCase = true) }
    }

    private fun isVerifyPage(url: String?, text: String?): Boolean =
        isVerifyUrl(url) || isVerifyText(text)

    private fun isSignInSuccess(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val successMarks = listOf(
            "已申请", "已完成", "已签到", "已经签到", "签到成功",
            "领取成功", "任务完成", "恭喜"
        )
        return successMarks.any { text.contains(it) } ||
                (text.contains("获得") && text.contains("积分")) ||
                (text.contains("获得") && text.contains("奖励"))
    }

    private fun isLoginExpired(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return listOf("您需要先登录", "请先登录", "登录已失效").any { text.contains(it) }
    }

    private fun evaluatePageText(view: WebView?, cb: (String) -> Unit) {
        val js = """
            (function() {
                try {
                    var alert = document.querySelector(".alert_info p") ||
                                document.querySelector(".alert_info") ||
                                document.getElementById("messagetext");
                    if (alert && alert.innerText) return alert.innerText;
                    return document.body ? (document.body.innerText || "") : "";
                } catch(e) { return ""; }
            })();
        """.trimIndent()
        view?.evaluateJavascript(js) { result ->
            cb(stripQuotes(result))
        } ?: cb("")
    }

    private fun stripQuotes(raw: String?): String {
        var text = raw?.trim().orEmpty()
        if (text.startsWith("\"") && text.endsWith("\"") && text.length >= 2) {
            text = text.substring(1, text.length - 1)
        }
        return text
    }

    

    private fun syncCookies(url: String?) {
        runCatching {
            if (!url.isNullOrBlank()) LCGCookieJar.syncFromWebView(url)
        }.onFailure { Timber.w(it, "同步 WebView Cookie 失败") }
    }

    private fun releaseWebView(webView: WebView, parent: ViewGroup?) {
        runCatching {
            webView.stopLoading()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            parent?.removeView(webView)
            webView.loadUrl("about:blank")
            webView.destroy()
        }.onFailure { Timber.w(it, "释放 WebView 失败") }
        
        
        if (webViewRef === webView) webViewRef = null
        if (parentRef === parent) parentRef = null
        Timber.d("WebView 已安全释放并切断引用")
    }

    private fun cancelTimeout() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    private fun showVerifyDialog(activity: Activity, webView: WebView, onCancel: () -> Unit) {
        dismissDialog()
        verifyDialog = Dialog(activity, android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen).apply {
            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.WHITE)
            }
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(32, 100, 32, 32)
                setBackgroundColor(Color.WHITE)
                gravity = Gravity.CENTER_VERTICAL
            }
            val title = TextView(activity).apply {
                text = "需要安全验证，请滑动或点击完成"
                textSize = 16f
                setTextColor(Color.BLACK)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnCancel = Button(activity).apply {
                text = "取消"
                setTextColor(Color.parseColor("#E53935"))
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { onCancel() }
            }
            header.addView(title)
            header.addView(btnCancel)
            root.addView(header)
            root.addView(webView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            setContentView(root)
            
            setOnDismissListener { onCancel() }
        }
        verifyDialog?.show()
    }

    private fun dismissDialog() {
        try {
            verifyDialog?.dismiss()
        } catch (e: Exception) {
            Timber.w(e, "关闭验证弹窗失败")
        }
        verifyDialog = null
        
        webViewRef?.let { wv ->
            parentRef?.let { pv -> releaseWebView(wv, pv) }
        }
    }

    private fun withResult(onResult: (String, String) -> Unit, status: String, msg: String) {
        mainHandler.post { onResult(status, msg) }
    }

    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 13; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
}
