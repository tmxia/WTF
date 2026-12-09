package top.easelink.lcg.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class WafSolverTest {

    private val standardAlphabet =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private val challengeHtml = """
        <html><script>
        var wzwsquestion='90863', wzwsfactor='7', base64_chars='$standardAlphabet',
            dynamicapi='/waf_zw_verify';
        </script></html>
    """.trimIndent()

    private fun md5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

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
        assertTrue(WafSolver.isWafPage("var wzwsquestion='90863';dynamicapi='/waf_zw_verify'"))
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

    @Test
    fun `从挑战页解析问答参数`() {
        val challenge = WafSolver.parseChallenge(challengeHtml)
        assertNotNull(challenge)
        assertEquals("90863", challenge!!.question)
        assertEquals(7, challenge.factor)
        assertEquals(64, challenge.base64Chars.length)
        assertEquals("/waf_zw_verify", challenge.verifyApi)
    }

    @Test
    fun `滑块盾页面不产生问答参数`() {
        assertNull(WafSolver.parseChallenge("<div class=\"slidercaptcha\"></div>"))
        assertNull(WafSolver.parseChallenge(""))
        assertNull(WafSolver.parseChallenge(null))
    }

    /** 与站点内联脚本一致：e=2*(e+c)、a=2*(a+i+1)、answer=e*factor+a。 */
    @Test
    fun `应答值与站点脚本一致`() {
        assertEquals("WZWS_CONFIRM_PREFIX_LABEL23652", WafSolver.calcAnswer("90863", 7))
        assertEquals("WZWS_CONFIRM_PREFIX_LABEL1", WafSolver.calcAnswer("", 1))
    }

    /** 自定义字符表的 base64 必须逐字节等价于标准 base64。 */
    @Test
    fun `自定义base64编码与标准实现一致`() {
        val samples = listOf(
            byteArrayOf(),
            "a".toByteArray(),
            "ab".toByteArray(),
            "abc".toByteArray(),
            "{\"k\":\"中文内容\"}".toByteArray(),
            ByteArray(257) { (it % 256).toByte() }
        )
        samples.forEach { bytes ->
            val expected = Base64.getEncoder().encodeToString(bytes)
            assertEquals(expected, WafSolver.encodeCustomBase64(bytes, standardAlphabet))
        }
    }

    /**
     * 指纹载荷必须与站点内联脚本在同一固定时间戳下逐字节一致
     * （黄金指纹来自脚本实测输出，改任何常量/顺序都会让摘要变化）。
     */
    @Test
    fun `指纹载荷与站点脚本输出逐字节一致`() {
        // 时间种子 y = timestamp % 10，覆盖两种取值
        val y10 = WafSolver.buildFpPayload(1_700_000_000_000L, WafSolver.calcAnswer("90863", 7))
        assertEquals("4584d1ac845b9f0785ab4827fbb61ec3", md5(y10))
        val y3 = WafSolver.buildFpPayload(1_700_000_000_003L, WafSolver.calcAnswer("90863", 7))
        assertEquals("152e64ba059cdc5a0011f806b1e741fd", md5(y3))
    }

    @Test
    fun `指纹载荷关键字段与实测样本一致`() {
        val payload = WafSolver.buildFpPayload(1_700_000_000_000L, "WZWS_CONFIRM_PREFIX_LABEL23652")

        assertTrue(payload.contains("\"answer\":\"WZWS_CONFIRM_PREFIX_LABEL23652\""))
        assertTrue(payload.contains("\"hostname\":\"www.52pojie.cn\""))
        assertTrue(payload.contains("\"scheme\":\"https\""))
        assertTrue(payload.contains("\"errors\":{}"))
        assertTrue(payload.contains("\"touchSupport\":[0,false,false]"))
        assertTrue(payload.contains("\"audio\":\"35.749968223273754\""))
        assertTrue(payload.contains("\"webdriver\":false"))
        assertTrue(payload.contains("\"screenResolution\":[1920,1080]"))
        assertTrue(payload.contains("\"availableScreenResolution\":[1920,1050]"))
        assertTrue(payload.contains("\"locale\":\"zh-Hans-CN\""))
        assertTrue(payload.contains("\"fp\":\"bd5db91d97ce71f00bf0b3eb63790c74\""))
        assertTrue(payload.contains("Firefox/123.0"))
        assertTrue(payload.contains("\"oscpu\":\"Windows NT 10.0; Win64; x64\""))
        assertTrue(payload.contains("\"eval_tostring_length\":37"))
        // 脚本里 undefined 的字段不落盘
        assertFalse(payload.contains("isExtended"))
        assertFalse(payload.contains("deviceMemory"))

        // verify：段内累加 × 时间种子，数值与脚本输出一致
        assertTrue(payload.contains("\"plugins\":{"))
        assertTrue(payload.contains("\"verify\":520"))
        assertTrue(payload.contains("\"verify\":420"))
        assertTrue(payload.contains("\"verify\":880"))
        assertTrue(payload.contains("\"verify\":-4250"))
        assertTrue(payload.contains("\"verify\":2950"))
        assertTrue(payload.contains("\"verify\":180"))
        assertTrue(payload.contains("\"verify\":500"))
        assertTrue(payload.contains("\"verify\":1350"))
        assertTrue(payload.contains("\"verify\":370"))
        assertTrue(payload.contains("\"verify\":17000000000000"))
    }

    /** 生成的请求体必须能用挑战页给出的字符表还原成原始 JSON。 */
    @Test
    fun `静默解算请求体可被还原`() {
        val challenge = WafSolver.parseChallenge(challengeHtml)!!
        val timestamp = 1_700_000_000_000L
        val body = WafSolver.buildSilentPayload(challenge, timestamp)

        val decoded = String(Base64.getDecoder().decode(body), Charsets.UTF_8)
        assertEquals(WafSolver.buildFpPayload(timestamp, "WZWS_CONFIRM_PREFIX_LABEL23652"), decoded)
    }

    @Test
    fun `校验接口成功判定`() {
        assertTrue(WafSolver.isSilentSolveSuccess("ok"))
        assertTrue(WafSolver.isSilentSolveSuccess(" OK \n"))
        assertFalse(WafSolver.isSilentSolveSuccess("wrong"))
        assertFalse(WafSolver.isSilentSolveSuccess(""))
        assertFalse(WafSolver.isSilentSolveSuccess(null))
        assertFalse(WafSolver.isSilentSolveSuccess("<html>挑战页</html>"))
    }
}