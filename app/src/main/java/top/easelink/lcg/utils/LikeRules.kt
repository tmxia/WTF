package top.easelink.lcg.utils





object LikeRules {

    private val PID_REGEX = Regex("(?:^|[?&])pid=([0-9]+)")

    
    fun pidFromUrl(url: String?): String? {
        val text = url?.trim().orEmpty()
        if (text.isEmpty()) return null
        return PID_REGEX.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    private val ALREADY_LIKED_HINTS = listOf("已经赞", "已赞", "赞过", "已经支持", "已支持")

    private val FAILURE_HINTS = listOf(
        "失败", "不能", "无权", "无权限", "抱歉", "错误", "非法", "不存在",
        "请先登录", "需要先登录", "登录后", "余额", "间隔", "频繁"
    )

    private val SUCCESS_HINTS = listOf("成功", "感谢", "支持", "赞")

    
    fun isAlreadyLiked(message: String?): Boolean {
        val text = message?.trim().orEmpty()
        if (text.isEmpty()) return false
        return ALREADY_LIKED_HINTS.any { text.contains(it) }
    }

    
    fun isSuccessMessage(message: String?): Boolean {
        val text = message?.trim().orEmpty()
        if (text.isEmpty() || text.contains("Error")) return false
        if (isAlreadyLiked(text)) return true
        if (FAILURE_HINTS.any { text.contains(it) }) return false
        return SUCCESS_HINTS.any { text.contains(it) }
    }

    
    fun isFailureMessage(message: String?): Boolean {
        val text = message?.trim().orEmpty()
        if (text.isEmpty() || text.contains("Error")) return true
        if (isAlreadyLiked(text)) return false
        return FAILURE_HINTS.any { text.contains(it) }
    }

    private val HASH_REGEX = Regex("([?&])hash=[^&]*")

    /**
     * 用当前会话的最新 formhash 覆盖链接里的 hash。
     * 楼层里的支持链接带的是渲染时的 formhash，会话刷新后旧值会被判「提交无效」，
     * 因此请求前统一换成最新值。
     */
    fun withFreshHash(url: String?, freshHash: String?): String {
        val text = url?.trim().orEmpty()
        val hash = freshHash?.trim().orEmpty()
        if (text.isEmpty() || hash.isEmpty()) return text
        return if (HASH_REGEX.containsMatchIn(text)) {
            HASH_REGEX.replace(text) { match -> "${match.groupValues[1]}hash=$hash" }
        } else if (text.contains("?")) {
            "$text&hash=$hash"
        } else {
            "$text?hash=$hash"
        }
    }

    /** 站点盾/风控拦截的响应特征，这类失败与「已赞」无关，需要单独提示。 */
    fun isBlockedBody(body: String?): Boolean {
        val text = body?.trim().orEmpty()
        if (text.isEmpty()) return false
        return text.contains("Access Denied", ignoreCase = true) ||
            text.contains("安全拦截") ||
            text.contains("waf_zw_verify") ||
            text.contains("wzws")
    }

    /**
     * 点赞状态的持久化键：优先楼层 pid，其次链接里的 pid，最后退回原链接。
     * 统一用 pid 可以避免链接中轮换的 hash 造成「已赞」回显丢失。
     */
    fun likeKey(url: String?, pid: String?): String? =
        pid?.takeIf { it.isNotBlank() } ?: pidFromUrl(url) ?: url?.trim()?.takeIf { it.isNotBlank() }
}
