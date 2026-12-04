package top.easelink.lcg.ui.main.articles.source

import timber.log.Timber
import top.easelink.lcg.network.JsoupClient
import top.easelink.lcg.ui.main.model.LoginRequiredException
import top.easelink.lcg.ui.main.source.model.ArticleEntity
import top.easelink.lcg.ui.main.source.parseFavorites
import top.easelink.lcg.utils.WebsiteConstant.GET_FAVORITE_QUERY

object FavoriteDataSource {
    suspend fun getAllRemoteFavorites(interactive: Boolean = true): List<ArticleEntity> {
        val favorites = mutableListOf<ArticleEntity>()
        var nextPageUrl: String? = GET_FAVORITE_QUERY
        var firstPage = true
        while (nextPageUrl != null) {
            val doc = try {
                JsoupClient.sendGetRequestWithQuery(nextPageUrl, interactive)
            } catch (e: Throwable) {
                // 后续页读取失败（风控/未登录/网络抖动）时，保留已解析的首页收藏，不整批丢弃；
                // 首页即失败则原样抛出，由上层按风控/未登录/异常分别收口。
                if (favorites.isNotEmpty()) {
                    Timber.w(e, "收藏后续页读取失败，保留已解析 %d 条", favorites.size)
                    break
                }
                throw e
            }
            if (firstPage) {
                firstPage = false
                
                
                val message = doc.getElementById("messagetext")?.text().orEmpty()
                val needLogin = doc.getElementById("messagelogin") != null ||
                    message.contains("请先登录") || message.contains("您需要先登录") ||
                    message.contains("登录已失效") || message.contains("尚未登录")
                if (needLogin) throw LoginRequiredException()
                if (doc.select(".alert_error").isNotEmpty()) {
                    throw IllegalStateException("读取网站收藏失败: $message")
                }
                
                
                val looksLikeFavoritePage = doc.getElementById("favorite_ul") != null ||
                    doc.select("a.y[href*=favorite]").isNotEmpty() ||
                    doc.text().contains("收藏")
                if (!looksLikeFavoritePage) {
                    throw IllegalStateException("网站收藏页无法识别，可能被拦截，请稍后重试")
                }
            }
            val pageItems = parseFavorites(doc)
            Timber.d("【收藏】第 %d 页解析到 %d 条", favorites.size + 1, pageItems.size)
            favorites.addAll(pageItems)
            nextPageUrl = doc.selectFirst("a.nxt")?.attr("href")
        }
        return favorites
    }
}
