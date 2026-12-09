package top.easelink.lcg.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.greenrobot.eventbus.EventBus
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import timber.log.Timber
import top.easelink.framework.utils.APP_USER_AGENT
import top.easelink.lcg.BuildConfig
import top.easelink.lcg.account.UserDataRepo
import top.easelink.lcg.ui.main.model.SessionExpiredEvent
import top.easelink.lcg.ui.main.model.WafVerificationEvent
import top.easelink.lcg.ui.main.source.checkMessages
import top.easelink.lcg.ui.main.source.extractFormHash
import top.easelink.lcg.utils.WebsiteConstant
import top.easelink.lcg.utils.WebsiteConstant.SERVER_BASE_URL
import top.easelink.lcg.utils.WafSolver
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object JsoupClient : ApiRequest {
    private val clientScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    var formHash: String? = null
        set(value) { Timber.d("formHash = $value"); field = value }

    private val lastTime = AtomicLong(0L)
    private val CHECK_INTERVAL = if (BuildConfig.DEBUG) 60 * 1000 else 30 * 1000
    private val sessionUserAgent: String = APP_USER_AGENT
    private val sessionExpiredFiredOnce = AtomicBoolean(false)

    private val okHttpClient = OkHttpClient.Builder()
        .cookieJar(LCGCookieJar.jar)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("User-Agent", sessionUserAgent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("Host", WebsiteConstant.SERVER_HOST)
                .header("Referer", SERVER_BASE_URL)
                .header("Upgrade-Insecure-Requests", "1")
                .build()
            chain.proceed(request)
        }
        .build()

    fun completeVerification(cookieHeader: String?) { WafGate.complete(cookieHeader) }

    @Throws(SocketTimeoutException::class, IOException::class)
    override suspend fun sendGetRequestWithQuery(query: String): Document =
        sendGetRequestWithQuery(query, interactive = true)

    /**
     * @param interactive true=前台用户发起的内容加载，遇 WAF 走人机验证闸门；
     * false=后台只读探测（如收藏快照刷新），遇 WAF 直接抛 WafBlocked，不弹窗、不挂起等待。
     */
    suspend fun sendGetRequestWithQuery(query: String, interactive: Boolean): Document {
        val url = when {
            query.startsWith("http://") || query.startsWith("https://") -> query
            query.startsWith("/") -> SERVER_BASE_URL.trimEnd('/') + query
            else -> SERVER_BASE_URL + query
        }
        return sendGetRequestWithUrl(url, enableWafPopup = interactive)
    }

    suspend fun sendAjaxRequest(query: String): String {
        val request = Request.Builder().url("$SERVER_BASE_URL$query").get().build()
        return okHttpClient.newCall(request).execute().use { it.body?.string() ?: "" }
    }

    @Throws(SocketTimeoutException::class, IOException::class)
    override suspend fun sendGetRequestWithUrl(url: String): Document = sendGetRequestWithUrl(url, enableWafPopup = true)

    @Throws(SocketTimeoutException::class, IOException::class)
    suspend fun sendGetRequestWithUrl(url: String, enableWafPopup: Boolean): Document =
        sendGetRequestWithUrl(url, enableWafPopup, silentAttempted = false)

    @Throws(SocketTimeoutException::class, IOException::class)
    private suspend fun sendGetRequestWithUrl(
        url: String,
        enableWafPopup: Boolean,
        silentAttempted: Boolean
    ): Document {
        var retryCount = 0
        var html: String
        while (true) {
            try {
                val request = Request.Builder().url(url).get().build()
                html = okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful && response.code != 200) {
                        if (response.code == 412 || response.code == 403) return@use response.body?.string() ?: ""
                        throw IOException("HTTP ${response.code}")
                    }
                    response.body?.string() ?: ""
                }
                break
            } catch (e: SocketTimeoutException) {
                if (retryCount >= 2) throw e
                retryCount++
                kotlinx.coroutines.delay(1000L * retryCount)
            } catch (e: IOException) {
                if (retryCount >= 1) throw e
                retryCount++
                kotlinx.coroutines.delay(1000L)
            }
        }

        if (WafSolver.isWafPage(html)) {
            // 问答式盾可本地解算：先静默过一次，成功则带新 cookie 重试原请求，全程不打扰用户
            if (!silentAttempted && solveWafSilently(html)) {
                return sendGetRequestWithUrl(url, enableWafPopup, silentAttempted = true)
            }
            if (!enableWafPopup) throw NetworkException.WafBlocked("WAF_VERIFICATION_REQUIRED")
            EventBus.getDefault().post(WafVerificationEvent(url))
            if (WafGate.awaitVerification() != null) return sendGetRequestWithUrl(url, false, silentAttempted = true)
            else throw NetworkException.WafBlocked("验证超时或被取消，无法绕过 WAF")
        }

        val doc = Jsoup.parse(html, url)
        checkResponse(doc)
        return doc
    }

    @Throws(SocketTimeoutException::class, IOException::class)
    override suspend fun sendPostRequestWithUrl(url: String, form: MutableMap<String, String>?): Document = sendPostRequestWithUrl(url, form, enableWafPopup = true)

    suspend fun sendPostRequestWithUrl(url: String, form: MutableMap<String, String>?, enableWafPopup: Boolean): Document =
        sendPostRequestWithUrl(url, form, enableWafPopup, silentAttempted = false)

    private suspend fun sendPostRequestWithUrl(
        url: String,
        form: MutableMap<String, String>?,
        enableWafPopup: Boolean,
        silentAttempted: Boolean
    ): Document {
        val builder = FormBody.Builder(charset("GBK"))
        form?.forEach { (k, v) -> builder.add(k, v) }
        
        var retryCount = 0
        var html: String
        while (true) {
            try {
                val request = Request.Builder().url(url).post(builder.build()).build()
                html = okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful && response.code != 200) {
                        if (response.code == 412 || response.code == 403) return@use response.body?.string() ?: ""
                        throw IOException("HTTP ${response.code}")
                    }
                    response.body?.string() ?: ""
                }
                break
            } catch (e: SocketTimeoutException) {
                if (retryCount >= 2) throw e
                retryCount++
                kotlinx.coroutines.delay(1000L * retryCount)
            } catch (e: IOException) {
                if (retryCount >= 1) throw e
                retryCount++
                kotlinx.coroutines.delay(1000L)
            }
        }

        if (WafSolver.isWafPage(html)) {
            if (!silentAttempted && solveWafSilently(html)) {
                return sendPostRequestWithUrl(url, form, enableWafPopup, silentAttempted = true)
            }
            if (!enableWafPopup) throw NetworkException.WafBlocked("WAF_VERIFICATION_REQUIRED")
            EventBus.getDefault().post(WafVerificationEvent(url))
            if (WafGate.awaitVerification() != null) return sendPostRequestWithUrl(url, form, false, silentAttempted = true)
            else throw NetworkException.WafBlocked("验证超时或被取消，无法绕过 WAF")
        }

        val doc = Jsoup.parse(html, url)
        checkResponse(doc)
        return doc
    }

    /**
     * 本地解算问答式创宇盾：按挑战页参数生成应答并 POST 到校验接口。
     * 校验通过时服务端下发 wzws_sid，由 CookieJar 自动保存，随后重试原请求即可放行。
     */
    private fun solveWafSilently(html: String): Boolean {
        val challenge = WafSolver.parseChallenge(html) ?: run {
            Timber.d("WAF 页面缺少问答参数，跳过静默解算")
            return false
        }
        return runCatching {
            val payload = WafSolver.buildSilentPayload(challenge, System.currentTimeMillis())
            val apiUrl = if (challenge.verifyApi.startsWith("http")) {
                challenge.verifyApi
            } else {
                SERVER_BASE_URL.trimEnd('/') + "/" + challenge.verifyApi.trimStart('/')
            }
            val request = Request.Builder()
                .url(apiUrl)
                .post(payload.toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .build()
            val body = okHttpClient.newCall(request).execute().use { it.body?.string().orEmpty() }
            val solved = WafSolver.isSilentSolveSuccess(body)
            if (solved) Timber.d("WAF 静默解算通过")
            else Timber.w("WAF 静默解算未通过: %s", body.take(32))
            solved
        }.getOrElse {
            Timber.w(it, "WAF 静默解算异常")
            false
        }
    }

    fun forceReleasePendingVerification() { WafGate.forceRelease() }
    fun resetSessionExpiredFlag() { sessionExpiredFiredOnce.set(false) }

    private fun checkResponse(doc: Document) {
        clientScope.launch {
            if (formHash.isNullOrEmpty()) formHash = extractFormHash(doc)
            val now = System.currentTimeMillis()
            if (now - lastTime.get() > CHECK_INTERVAL) {
                lastTime.set(now)
                try { checkLoginState(doc); checkMessages(doc) } catch (e: Exception) { Timber.e(e) }
            }
        }
    }

    private fun checkLoginState(doc: Document) {
        if (!UserDataRepo.isLoggedIn) return
        val hasMessageLogin = doc.getElementById("messagelogin") != null
        val messageText = doc.getElementById("messagetext")?.text().orEmpty()
        val explicitExpired = messageText.contains("您需要先登录") || messageText.contains("请先登录") || messageText.contains("登录已失效") || messageText.contains("尚未登录")
        if (!hasMessageLogin && !explicitExpired) { sessionExpiredFiredOnce.compareAndSet(true, false); return }
        if (sessionExpiredFiredOnce.compareAndSet(false, true)) EventBus.getDefault().post(SessionExpiredEvent())
    }
}
