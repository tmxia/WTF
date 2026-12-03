package top.easelink.lcg.utils


object FavoriteKeyRules {
    private val THREAD = Regex("thread-(\\d+)")
    private val TID = Regex("(?:^|[?&])tid=(\\d+)")

    fun threadId(url: String?): String? {
        val text = url?.trim().orEmpty()
        if (text.isEmpty()) return null
        THREAD.find(text)?.groupValues?.getOrNull(1)?.let { return it }
        return TID.find(text)?.groupValues?.getOrNull(1)
    }
}
