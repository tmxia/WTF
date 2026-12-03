package top.easelink.lcg.ui.main.source.repository

import top.easelink.lcg.ui.main.articles.source.FavoriteDataSource
import top.easelink.lcg.ui.main.source.local.ArticlesLocalDataSource
import top.easelink.lcg.ui.main.source.model.Article
import top.easelink.lcg.ui.main.source.model.ArticleDetail
import top.easelink.lcg.ui.main.source.model.ArticleEntity
import top.easelink.lcg.ui.main.source.model.LikeActionResult
import top.easelink.lcg.ui.main.source.model.ForumPage
import top.easelink.lcg.ui.main.source.model.PreviewPost
import top.easelink.lcg.ui.main.source.remote.ArticlesRemoteDataSource
import top.easelink.lcg.ui.main.source.FavoriteSnapshot





object ArticlesRepository {

    

    suspend fun getForumArticles(query: String, processThreadList: Boolean): ForumPage? =
        ArticlesRemoteDataSource.getForumArticles(query, processThreadList)

    suspend fun getHomePageArticles(param: String, pageNum: Int): List<Article> =
        ArticlesRemoteDataSource.getHomePageArticles(param, pageNum)

    suspend fun getArticleDetail(query: String, isFirstFetch: Boolean): ArticleDetail? =
        ArticlesRemoteDataSource.getArticleDetail(query, isFirstFetch)

    suspend fun getPostPreview(query: String): PreviewPost? =
        ArticlesRemoteDataSource.getPostPreview(query)

    suspend fun replyAdd(url: String): LikeActionResult =
        ArticlesRemoteDataSource.replyAdd(url)

    

    suspend fun addFavoriteRemote(threadId: String, formHash: String): Boolean =
        ArticlesRemoteDataSource.addFavorites(threadId, formHash)

    suspend fun removeFavoriteRemote(threadId: String, formHash: String): Boolean =
        ArticlesRemoteDataSource.removeFavorites(threadId, formHash)

    suspend fun getRemoteFavorites(): List<ArticleEntity> =
        FavoriteDataSource.getAllRemoteFavorites().also { list ->
            
            FavoriteSnapshot.update(list.map { it.url })
        }

    

    suspend fun getAllLocalFavorites(): List<ArticleEntity> =
        ArticlesLocalDataSource.getAllFavoriteArticles()

    suspend fun addAllLocalFavorites(entities: List<ArticleEntity>): Boolean =
        ArticlesLocalDataSource.addAllArticleToFavorite(entities)

    suspend fun addLocalFavorite(entity: ArticleEntity): Boolean =
        ArticlesLocalDataSource.addArticleToFavorite(entity)

    suspend fun delLocalFavorite(id: String): Boolean =
        ArticlesLocalDataSource.delArticleFromFavorite(id)

    suspend fun delAllLocalFavorites(): Boolean =
        ArticlesLocalDataSource.delAllArticlesFromFavorite()

    suspend fun isLocalFavorite(id: String): Boolean =
        ArticlesLocalDataSource.isArticleInFavorites(id)

    



    suspend fun syncRemoteFavorites(): List<ArticleEntity> {
        val remote = getRemoteFavorites()
        val localOnly = getAllLocalFavorites()
            .filter { it.delUrl.isBlank() && remote.none { r -> r.url == it.url } }
        delAllLocalFavorites()
        val merged = remote + localOnly
        if (merged.isNotEmpty()) {
            addAllLocalFavorites(merged)
        }
        return getAllLocalFavorites()
    }

    
    suspend fun removeFavoriteByDelUrl(delUrl: String): Boolean =
        ArticlesRemoteDataSource.removeFavoriteByUrl(delUrl)
}
