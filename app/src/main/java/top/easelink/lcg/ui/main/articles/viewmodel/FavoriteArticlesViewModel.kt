package top.easelink.lcg.ui.main.articles.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import top.easelink.lcg.R
import top.easelink.lcg.base.PageUiState
import top.easelink.lcg.config.AppConfig
import top.easelink.lcg.network.LCGCookieJar
import top.easelink.lcg.ui.main.source.model.ArticleEntity
import top.easelink.lcg.ui.main.source.repository.ArticlesRepository
import top.easelink.lcg.utils.ErrorHandler
import top.easelink.lcg.utils.showMessage

class FavoriteArticlesViewModel : ViewModel(), ArticleFetcher {
    private val _articles = MutableStateFlow<List<ArticleEntity>>(emptyList())
    val articles: StateFlow<List<ArticleEntity>> = _articles.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _uiState = MutableStateFlow<PageUiState<List<ArticleEntity>>>(PageUiState.Loading)
    val uiState: StateFlow<PageUiState<List<ArticleEntity>>> = _uiState.asStateFlow()

    private val _hasMore = MutableStateFlow(false)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    
    private fun canReadWeb(): Boolean = LCGCookieJar.hasLoginCredential()

    
    private fun canWriteWeb(): Boolean = AppConfig.syncFavorites && LCGCookieJar.hasLoginCredential()

    override fun fetchArticles(fetchType: ArticleFetcher.FetchType, callback: (Boolean) -> Unit) {
        when (fetchType) {
            ArticleFetcher.FetchType.FETCH_MORE -> {
                
                _hasMore.value = false
                callback.invoke(false)
                return
            }

            ArticleFetcher.FetchType.FETCH_INIT -> Unit
        }

        _isLoading.value = true
        _uiState.value = PageUiState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            try {
                
                val local = ArticlesRepository.getAllLocalFavorites()
                publish(local)

                
                if (canReadWeb()) {
                    runCatching { ArticlesRepository.syncRemoteFavorites() }
                        .onSuccess { synced ->
                            publish(synced)
                            callback.invoke(synced.isNotEmpty())
                        }
                        .onFailure {
                            
                            Timber.w(it, "同步网站收藏失败，保留本地缓存")
                            showMessage(
                                "网站收藏同步失败：" +
                                    ErrorHandler.getFriendlyMessage(it)
                            )
                        }
                }
            } catch (e: Exception) {
                Timber.e(e)
                _uiState.value = PageUiState.Error(e, ErrorHandler.getFriendlyMessage(e))
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun publish(list: List<ArticleEntity>) {
        _articles.value = list
        _uiState.value = if (list.isEmpty()) PageUiState.Empty else PageUiState.Success(list)
    }

    fun removeAllFavorites() {
        _isLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val local = ArticlesRepository.getAllLocalFavorites()
                if (canWriteWeb() && local.isNotEmpty()) {
                    
                    
                    val failed = local.count { entity ->
                        entity.delUrl.isNotBlank() &&
                            !ArticlesRepository.removeFavoriteByDelUrl(entity.delUrl)
                    }
                    if (failed > 0) {
                        showMessage(R.string.favorite_remote_remove_failed)
                        return@launch
                    }
                }
                if (ArticlesRepository.delAllLocalFavorites()) {
                    _articles.value = emptyList()
                    _uiState.value = PageUiState.Empty
                    showMessage(R.string.remove_all_favorites_successfully)
                } else {
                    showMessage(R.string.remove_all_favorites_failed)
                }
            } catch (e: Exception) {
                Timber.e(e)
                showMessage(R.string.remove_all_favorites_failed)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun removeFavorite(articleEntity: ArticleEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (canWriteWeb() && articleEntity.delUrl.isNotBlank()) {
                    if (!ArticlesRepository.removeFavoriteByDelUrl(articleEntity.delUrl)) {
                        showMessage(R.string.favorite_remote_remove_failed)
                        return@launch
                    }
                }
                if (ArticlesRepository.delLocalFavorite(articleEntity.id)) {
                    val currentList = _articles.value.orEmpty().toMutableList()
                    currentList.remove(articleEntity)
                    publish(currentList)
                    showMessage(R.string.remove_favorite_successfully)
                } else {
                    showMessage(R.string.remove_all_favorites_failed)
                }
            } catch (e: Exception) {
                Timber.e(e)
                showMessage(R.string.remove_all_favorites_failed)
            }
        }
    }

    fun syncFavorites() {
        if (!canReadWeb()) {
            showMessage(R.string.sync_favorite_failed)
            return
        }
        _isLoading.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val synced = ArticlesRepository.syncRemoteFavorites()
                publish(synced)
                showMessage(
                    if (synced.isEmpty()) R.string.favorite_sync_empty_remote
                    else R.string.sync_favorite_successfully
                )
            } catch (e: Exception) {
                Timber.e(e, "手动同步收藏失败")
                showMessage(R.string.sync_favorite_failed)
            } finally {
                _isLoading.value = false
            }
        }
    }
}
