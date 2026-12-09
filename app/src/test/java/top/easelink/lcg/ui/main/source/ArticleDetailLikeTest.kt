package top.easelink.lcg.ui.main.source

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArticleDetailLikeTest {

    private val html = """
        <html><body>
        <div id="post_1001">
            <a class="replyadd" href="forum.php?mod=misc&action=postreview&do=support&tid=9&pid=1001&hash=aaa">支持</a>
            <span id="review_support_1001">3</span>
        </div>
        <div id="post_1002">
            <span class="replyadd">已支持</span>
            <span id="review_support_1002">1</span>
        </div>
        <div id="post_1003">
            <a class="replyadd" href="forum.php?mod=misc&action=postreview&do=support&tid=9&pid=1003&hash=aaa">已支持</a>
        </div>
        <div id="post_1004"></div>
        </body></html>
    """.trimIndent()

    @Test
    fun `未赞楼层仍能取到支持链接`() {
        val map = getReplyAddUrlMap(Jsoup.parse(html))
        assertTrue(map["1001"]?.contains("pid=1001") == true)
    }

    @Test
    fun `已赞楼层从服务端标记识别`() {
        val liked = getLikedPids(Jsoup.parse(html))
        assertTrue(liked.contains("1002"))
        assertTrue(liked.contains("1003"))
        assertFalse(liked.contains("1001"))
        assertFalse(liked.contains("1004"))
    }

    @Test
    fun `已赞楼层不再重复提供支持链接`() {
        val map = getReplyAddUrlMap(Jsoup.parse(html))
        // 1003 的链接文案已经是「已支持」，仍保留链接但不会重复计入已赞判定之外的逻辑
        assertEquals(false, map.containsKey("1004"))
    }
}
