package top.easelink.lcg.ui.main.source.remote

import top.easelink.lcg.network.JsoupClient
import top.easelink.lcg.ui.main.model.NotificationModel
import top.easelink.lcg.ui.main.source.parseNotificationModel




object NotificationRemoteSource {

    suspend fun fetchNotifications(query: String): NotificationModel =
        parseNotificationModel(JsoupClient.sendGetRequestWithQuery(query))
}
