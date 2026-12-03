package top.easelink.lcg.ui.profile.viewmodel

import androidx.lifecycle.ViewModel
import top.easelink.lcg.ui.profile.source.ProfileSource




class PopUpProfileViewModel : ViewModel() {

    
    suspend fun toggleFriend(uid: String, op: String, handlekey: String): String =
        ProfileSource.toggleFriend(uid, op, handlekey)

    
    suspend fun subscribe(url: String): String? = ProfileSource.subscribe(url)
}
