package top.easelink.lcg.ui.main.articles.source




object ForumQueryRules {

    
    const val SECONDS_PER_DAY = 86400

    
    val allowedOrderby: Set<String> = setOf("dateline", "lastpost")

    
    val allowedDateline: Set<Int> = setOf(1, 2, 7, 30, 90, 365)

    
    fun safeOrderby(orderby: String?): String? = orderby?.takeIf { it in allowedOrderby }

    
    fun safeDateline(days: Int?): Int? = days?.takeIf { it in allowedDateline }

    
    fun orderbyParam(safe: String?): String = if (safe != null) "&orderby=$safe" else ""

    
    fun datelineFilter(days: Int?): String =
        days?.let { "&filter=dateline&dateline=${it * SECONDS_PER_DAY}" } ?: ""
}
