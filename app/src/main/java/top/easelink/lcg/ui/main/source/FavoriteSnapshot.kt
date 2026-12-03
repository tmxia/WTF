package top.easelink.lcg.ui.main.source

import timber.log.Timber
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

    
    suspend fun refresh(): Boolean = runCatching {
        update(FavoriteDataSource.getAllRemoteFavorites().map { it.url })
        true
    }.onFailure { Timber.w(it, "刷新收藏快照失败") }.getOrDefault(false)
}
