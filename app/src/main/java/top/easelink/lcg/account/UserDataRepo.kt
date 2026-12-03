package top.easelink.lcg.account

import androidx.core.content.edit
import timber.log.Timber
import top.easelink.lcg.network.LCGCookieJar
import top.easelink.lcg.utils.SharedPreferencesHelper
import top.easelink.lcg.utils.clearCookies

object UserDataRepo {
    var avatar: String
        get() = get(SP_KEY_USER_AVATAR, "")
        set(value) = put(SP_KEY_USER_AVATAR, value)

    var group: String
        get() = get(SP_KEY_USER_GROUP, "")
        set(value) = put(SP_KEY_USER_GROUP, value)

    var coin: String
        get() = get(SP_KEY_USER_COIN, "")
        set(value) = put(SP_KEY_USER_COIN, value)

    var credit: String
        get() = get(SP_KEY_USER_CREDIT, "")
        set(value) = put(SP_KEY_USER_CREDIT, value)

    var enthusiasticValue: String
        get() = get(SP_KEY_USER_ENTHUSIASTIC, "")
        set(value) = put(SP_KEY_USER_ENTHUSIASTIC, value)

    var answerRate: String
        get() = get(SP_KEY_USER_ANSWER_RATE, "")
        set(value) = put(SP_KEY_USER_ANSWER_RATE, value)

    var username: String
        get() = get(SP_KEY_USER_NAME, "")
        set(value) = put(SP_KEY_USER_NAME, value)

    var signInState: String
        get() = get(SP_KEY_SIGN_IN_STATE, "")
        set(value) {
            put(SP_KEY_SIGN_IN_STATE, value)
            AccountManager.setSignedToday(true)
        }

    var isLoggedIn: Boolean
        get() = get(SP_KEY_LOGGED_IN, false)
        set(value) {
            put(SP_KEY_LOGGED_IN, value)
            AccountManager.setLoggedIn(value)
            Timber.d("【状态层】登录状态变更: isLoggedIn=$value")
        }

    fun updateUserInfo(userInfo: UserInfo) {
        UserDataRepo.apply {
            username = userInfo.userName.toString()
            avatar = userInfo.avatarUrl.orEmpty()
            coin = userInfo.wuaiCoin.orEmpty()
            credit = userInfo.credit.orEmpty()
            group = userInfo.groupInfo.orEmpty()
            enthusiasticValue = userInfo.enthusiasticValue.orEmpty()
            answerRate = userInfo.answerRate.orEmpty()
            signInState = userInfo.signInStateUrl.orEmpty()
        }
        AccountManager.setUserInfo(userInfo)
    }

    




    fun reconcileWithJar() {
        if (!LCGCookieJar.hasLoginCredential() && isLoggedIn) {
            isLoggedIn = false
            Timber.w("【状态层】本地登录标记与凭证不一致，已按无有效会话校正为未登录")
        }
    }

    fun clearAll() {
        Timber.w("【状态层】执行清空用户数据与Cookie (clearAll)")
        
        clearCookies()
        
        top.easelink.lcg.ui.main.source.local.LikeStateStore.clear()
        
        top.easelink.lcg.ui.main.source.FavoriteSnapshot.reset()
        SharedPreferencesHelper.getUserSp().edit { clear() }
        
        
        updateUserInfo(UserInfo.getDefaultUserInfo())
        isLoggedIn = false
        AccountManager.setSignedToday(false) 
    }

    @Suppress("UNCHECKED_CAST", "IMPLICIT_CAST_TO_ANY")
    private fun <T : Any> get(key: String, default: T): T {
        SharedPreferencesHelper.getUserSp().let {
            val res = when (default) {
                is String -> it.getString(key, default as String)
                is Int -> it.getInt(key, default as Int)
                is Boolean -> it.getBoolean(key, default as Boolean)
                else -> null
            }
            return res as? T ?: default
        }
    }

    private fun <T : Any?> put(key: String, value: T) {
        SharedPreferencesHelper
            .getUserSp()
            .edit()
            .apply {
                when (value) {
                    is String -> putString(key, value as String)
                    is Int -> putInt(key, value as Int)
                    is Boolean -> putBoolean(key, value as Boolean)
                    else -> return
                }
            }
            .apply()
    }
}
