package top.easelink.lcg.ui.main.source

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import top.easelink.lcg.ui.main.source.model.ArticleEntity
import top.easelink.lcg.utils.toTimeStamp






fun parseFavorites(doc: Document): List<ArticleEntity> {
    val rows: List<Element> = doc.getElementById("favorite_ul")?.children()
        ?.takeIf { it.isNotEmpty() }
        ?: doc.select("li").filter { li ->
            li.selectFirst("a.y[href*=favorite]") != null ||
                li.selectFirst("a[href*=op=delete][href*=ac=favorite]") != null
        }
    return rows.mapNotNull { row -> row.toFavoriteEntity() }
}

private fun Element.toFavoriteEntity(): ArticleEntity? {
    val delUrl = (selectFirst("a.y") ?: selectFirst("a[href*=op=delete][href*=ac=favorite]"))
        ?.attr("href")
        .orEmpty()
    val dateAdded = selectFirst("span.xg1")?.text().orEmpty()

    val target = getElementsByAttribute("target").firstOrNull { it.tagName() == "a" }
        ?: selectFirst("a[href*=thread-]")
        ?: selectFirst("a[href*=showthread]")
    val title = target?.text().orEmpty()
    val articleUrl = target?.attr("href").orEmpty()
    if (title.isBlank() || articleUrl.isBlank()) return null

    return ArticleEntity(
        title = title,
        author = "",
        url = articleUrl,
        content = "",
        timestamp = toTimeStamp(dateAdded),
        delUrl = delUrl
    )
}
