package top.easelink.lcg.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LikeRulesTest {

    @Test
    fun `pid 从支持链接中精确提取`() {
        val url = "forum.php?mod=misc&action=postreview&do=support&tid=2117334&pid=55542666&hash=abc"
        assertEquals("55542666", LikeRules.pidFromUrl("https://www.52pojie.cn/$url"))
    }

    @Test
    fun `pid 缺失或空链接返回 null`() {
        assertNull(LikeRules.pidFromUrl(null))
        assertNull(LikeRules.pidFromUrl(""))
        assertNull(LikeRules.pidFromUrl("forum.php?mod=misc&action=postreview&do=support&tid=1"))
    }

    @Test
    fun `成功文案判定`() {
        assertTrue(LikeRules.isSuccessMessage("支持成功"))
        assertTrue(LikeRules.isSuccessMessage("感谢您的支持"))
        assertTrue(LikeRules.isSuccessMessage("已赞过该楼层"))
        assertTrue(LikeRules.isAlreadyLiked("您已经赞过该楼层了"))
    }

    @Test
    fun `失败文案判定`() {
        assertTrue(LikeRules.isFailureMessage("抱歉，您不能给自己点赞"))
        assertTrue(LikeRules.isFailureMessage("操作失败"))
        assertTrue(LikeRules.isFailureMessage("Error"))
        assertTrue(LikeRules.isFailureMessage(""))
        assertFalse(LikeRules.isSuccessMessage("抱歉，您不能给自己点赞"))
        assertFalse(LikeRules.isSuccessMessage("Error"))
    }

    @Test
    fun `formhash 覆盖链接中的旧 hash`() {
        val url = "https://www.52pojie.cn/forum.php?mod=misc&action=postreview&do=support&tid=1&pid=2&hash=old12345"
        assertEquals(
            "https://www.52pojie.cn/forum.php?mod=misc&action=postreview&do=support&tid=1&pid=2&hash=new67890",
            LikeRules.withFreshHash(url, "new67890")
        )
    }

    @Test
    fun `链接缺少 hash 时追加新 hash`() {
        val url = "https://www.52pojie.cn/forum.php?mod=misc&action=recommend&tid=1&pid=2"
        assertEquals(
            "https://www.52pojie.cn/forum.php?mod=misc&action=recommend&tid=1&pid=2&hash=abc",
            LikeRules.withFreshHash(url, "abc")
        )
    }

    @Test
    fun `hash 为空时保持原链接`() {
        val url = "forum.php?mod=misc&action=postreview&do=support&pid=2&hash=old"
        assertEquals(url, LikeRules.withFreshHash(url, null))
        assertEquals(url, LikeRules.withFreshHash(url, "  "))
    }

    @Test
    fun `风控拦截响应可识别`() {
        assertTrue(LikeRules.isBlockedBody("Access Denied"))
        assertTrue(LikeRules.isBlockedBody("<html>触发安全拦截，请稍后重试</html>"))
        assertFalse(LikeRules.isBlockedBody("感谢您的支持"))
        assertFalse(LikeRules.isBlockedBody(null))
    }

    @Test
    fun `点赞状态键优先使用 pid`() {
        val url = "forum.php?mod=misc&action=postreview&do=support&pid=55542666&hash=abc"
        assertEquals("55542666", LikeRules.likeKey(url, "55542666"))
        assertEquals("55542666", LikeRules.likeKey(url, null))
        assertEquals("post_999", LikeRules.likeKey("forum.php?mod=misc&action=recommend&tid=1", "post_999"))
        assertNull(LikeRules.likeKey(null, null))
    }

    @Test
    fun `hash 轮换不影响点赞键`() {
        val a = "forum.php?mod=misc&action=postreview&do=support&tid=9&pid=123&hash=aaa"
        val b = "forum.php?mod=misc&action=postreview&do=support&tid=9&pid=123&hash=bbb"
        assertEquals(LikeRules.likeKey(a, null), LikeRules.likeKey(b, null))
    }
}
