package top.easelink.lcg.ui.main.me.viewmodel

import androidx.lifecycle.ViewModel
import top.easelink.lcg.account.UserInfo
import top.easelink.lcg.ui.main.me.source.UserInfoRepo





class MeProfileViewModel : ViewModel() {

    
    suspend fun fetchRemoteUserInfo(): UserInfo? = UserInfoRepo.requestUserInfo()
}
