package top.easelink.lcg.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WafSolverTest {

    @Test
    fun `识别滑块盾页面特征`() {
        val sliderPage = """
            <html><body>
              <div class="slidercaptcha card"><div id="captcha"></div></div>
              <script src="/wzws-waf-cgi/jquery.js"></script>
            </body></html>
        """.trimIndent()
        assertTrue(WafSolver.isWafPage(sliderPage))
        assertTrue(WafSolver.isWafPage("GET /waf_slider_verify.html?captcha=12.3&trace=[]"))
        assertTrue(WafSolver.isWafPage("GET /waf_slider_captcha XHR"))
        assertTrue(WafSolver.isWafPage("wzws-ray: 1129-1796379584.622-waf03zzst"))
        assertTrue(WafSolver.isWafPage("wzws_reurl=L2ZvcnVtLTItMS5odG1s"))
    }

    @Test
    fun `正常帖子页面不被判为盾页`() {
        val normalPage = """
            <html><body>
              <div id="post_123456">正常帖子内容</div>
              <a class="replyadd" href="forum.php?mod=mirror&aid=1"></a>
            </body></html>
        """.trimIndent()
        assertFalse(WafSolver.isWafPage(normalPage))
        assertFalse(WafSolver.isWafPage(""))
        assertFalse(WafSolver.isWafPage(null))
    }
}
