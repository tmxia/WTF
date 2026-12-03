package top.easelink.lcg.ui.main.source.remote

import top.easelink.lcg.network.JsoupClient
import top.easelink.lcg.ui.main.follow.model.FollowResult
import top.easelink.lcg.ui.main.source.parseFollowResult




object FollowListRemoteSource {

    suspend fun fetchFollowList(url: String): FollowResult =
        parseFollowResult(JsoupClient.sendGetRequestWithQuery(url))
}
