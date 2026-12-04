package top.easelink.lcg.ui.main.source

import timber.log.Timber
import top.easelink.lcg.network.NetworkException
import top.easelink.lcg.ui.main.articles.source.FavoriteDataSource
import top.easelink.lcg.utils.FavoriteKeyRules






object FavoriteSnapshot {
    private const val TTL_MS = 120_000L

    @Volatile
    private var threadIds: Set<String> = emptySet()

    @Volatile
    private var updatedAt: Long = 0L

    fun isFresh(): Boolean = System.currentTimeMillis() - updatedAt < TTL_MS

    fun contains(threadId: String?): Boolean =
        threadId?.let { threadIds.contains(it) } == true

    fun update(urls: Collection<String>) {
        threadIds = urls.mapNotNull { FavoriteKeyRules.threadId(it) }.toSet()
        updatedAt = System.currentTimeMillis()
    }

    fun markAdded(threadId: String?) {
        threadId ?: return
        threadIds = threadIds + threadId
        updatedAt = System.currentTimeMillis()
    }

    fun markRemoved(threadId: String?) {
        threadId ?: return
        threadIds = threadIds - threadId
        updatedAt = System.currentTimeMillis()
    }

    fun reset() {
        threadIds = emptySet()
        updatedAt = 0L
    }

    
    /**
     * 后台只读刷新快照：走非交互请求，遇风控/未登录直接跳过并保留旧快照，
     * 不挂起等待人机验证、不抛警告堆栈；其余异常才按警告记录。
     */
    suspend fun refresh(): Boolean = runCatching {
        update(FavoriteDataSource.getAllRemoteFavorites(interactive = false).map { it.url })
        true
    }.onFailure { e ->
        when (e) {
            is NetworkException.WafBlocked,
            is NetworkException.LoginRequired ->
                // 风控/未登录属预期跳过，只记摘要，不把异常堆栈刷到日志里
                Timber.d("收藏快照本次跳过（风控或未登录），保留旧快照")
            else -> Timber.w(e, "刷新收藏快照失败")
        }
    }.getOrDefault(false)
}
