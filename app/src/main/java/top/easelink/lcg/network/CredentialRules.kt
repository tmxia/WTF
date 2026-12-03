package top.easelink.lcg.network







object CredentialRules {

    
    const val CREDENTIAL_AUTH = "auth"
    const val CREDENTIAL_SALTKEY = "saltkey"

    
    private val NON_CREDENTIAL_EXACT = setOf("wzws_sid", "hmaccount")

    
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
