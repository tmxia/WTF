package top.easelink.lcg.ui.main.source.model

/**
 * @param blocked 站点盾/风控直接拒绝了请求（例如 403 Access Denied），
 * 与「重复点赞」「网络失败」不同，需要给用户不同的提示。
 */
data class LikeActionResult(
    val success: Boolean,
    val message: String,
    val blocked: Boolean = false
)
