package top.easelink.lcg.network







object CredentialRules {

    
    const val CREDENTIAL_AUTH = "auth"
    const val CREDENTIAL_SALTKEY = "saltkey"

    
    /**
     * 风控盾凭证外的噪声 cookie。
     * wzws_sid 是盾校验通过凭证（问答盾解算成功后下发），必须随 jar/WebView 保留，
     * 否则每次过盾后都被丢弃，会导致重复过盾甚至被判定风控。
     */
    private val NON_CREDENTIAL_EXACT = setOf("hmaccount")

    
    private val NON_CREDENTIAL_PREFIX = listOf("hm_lvt_", "hm_lpvt_")

    
    private val NON_CREDENTIAL_SUFFIX = listOf("_lastvisit", "_lastact", "_viewid", "_lastip")

    
    fun baseName(name: String): String {
        val lower = name.lowercase()
        val idx = lower.lastIndexOf('_')
        return if (idx >= 0) lower.substring(idx + 1) else lower
    }

    
    fun isNonCredential(name: String): Boolean {
        val lower = name.lowercase()
        if (lower in NON_CREDENTIAL_EXACT) return true
        if (NON_CREDENTIAL_PREFIX.any { lower.startsWith(it) }) return true
        return NON_CREDENTIAL_SUFFIX.any { lower.endsWith(it) }
    }

    
    fun hasLoginPair(auth: String?, saltkey: String?): Boolean =
        !auth.isNullOrBlank() && !saltkey.isNullOrBlank()
}
