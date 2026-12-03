package top.easelink.lcg.ui.main.article.source

import org.jsoup.Jsoup




object DownloadLinkRules {

    
    private val linkRegex = Regex(
        """https?://(?:pan\.baidu\.com/s/|pan\.quark\.cn/s/|www\.aliyundrive\.com/s/|aliyundrive\.com/s/|cloud\.189\.cn/t/|pan\.xunlei\.com/s/|(?:[a-zA-Z0-9.]{0,20})lanzou[a-z]{1}\.com/)[^\s<>"']+"""
    )

    
    private val codeRegex = Regex("""(?:提取码|密码|访问码|口令)[\s:：]*([a-zA-Z0-9]{4})""")

    


    fun extract(html: String?): List<String> {
        if (html.isNullOrBlank()) return emptyList()

        val doc = Jsoup.parse(html)
        val plainText = doc.text()

        val hrefLinks = doc.select("a[href]").mapNotNull { element ->
            val href = element.attr("href").trim()
            if (linkRegex.containsMatchIn(href)) href else null
        }

        val textLinks = linkRegex.findAll(plainText).map { it.value }.toList()

        val allLinks = (hrefLinks + textLinks).distinct()

        val codeMatches = codeRegex.findAll(plainText).map { it.groupValues[1].trim() }.toList()

        if (allLinks.isEmpty() && codeMatches.isEmpty()) {
            return emptyList()
        }

        val resultList = ArrayList<String>()
        val maxCount = maxOf(allLinks.size, codeMatches.size)

        for (i in 0 until maxCount) {
            val link = allLinks.getOrNull(i)?.trim() ?: ""
            val code = codeMatches.getOrNull(i)?.trim() ?: ""

            var combined = ""
            if (link.isNotEmpty() && code.isNotEmpty()) {
                if (link.contains("pwd=$code") || link.contains("password=$code") ||
                    link.contains("code=$code") || link.contains("提取码")
                ) {
                    combined = link
                } else {
                    combined = "$link 提取码: $code"
                }
            } else if (link.isNotEmpty()) {
                combined = link
            } else if (code.isNotEmpty()) {
                combined = "提取码: $code"
            }

            if (combined.isNotEmpty() && !resultList.contains(combined)) {
                resultList.add(combined)
            }
        }

        return resultList
    }
}
