package top.easelink.lcg.utils

/**
 * 创宇盾（WZWS）问答式挑战的本地解算器。
 *
 * 应答算法与挑战页内联脚本一致：answer 由 wzwsquestion / wzwsfactor 推出；
 * 指纹载荷的每一项数值、顺序都对齐实测能过盾的样本，
 * 并复刻脚本的 verify 规则（段内数值/字符串长度累加 × 时间种子，
 * 其中脚本里取值为 undefined 的字段虽然不会被序列化，但仍按一个对象计入累加）。
 */
object WafSolver {

    private const val ANSWER_PREFIX = "WZWS_CONFIRM_PREFIX_LABEL"

    private const val DEFAULT_VERIFY_API = "/waf_zw_verify"

    private const val FP_ROOT = "bd5db91d97ce71f00bf0b3eb63790c74"
    private const val FP_PLUGINS = "9772d5556d57fcc8177f76029bfd92ef"
    private const val FP_FONTS = "f730c0cc627b3b3d7db9f459836db692"
    private const val FP_WEBGL = "9631a557b3fdf1c28cfbd6500ad35bc8"
    private const val FP_CANVAS = "da766c3ea7221c96d06cf280d3a4e60a"
    private const val AUDIO_VALUE = "35.749968223273754"
    private const val WEBGL_VERSION = "WebGL 1.0"
    private const val WEBGL_VENDOR_RENDERER =
        "Google Inc. (Intel)~ANGLE (Intel, Intel(R) HD Graphics Direct3D11 vs_5_0 ps_5_0), or similar"
    private const val WEBGL_UNMASKED_RENDERER =
        "ANGLE (Intel, Intel(R) HD Graphics Direct3D11 vs_5_0 ps_5_0), or similar"
    private const val WEBGL_UNMASKED_VENDOR = "Google Inc. (Intel)"
    private const val FP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:123.0) Gecko/20100101 Firefox/123.0"

    private val PLUGIN_NAMES = listOf(
        "PDF Viewer", "Chrome PDF Viewer", "Chromium PDF Viewer",
        "Microsoft Edge PDF Viewer", "WebKit built-in PDF"
    )

    /** 顺序敏感：该排列直接参与 verify 计算，按实测样本原样保留。 */
    private val PLUGIN_NAME_ORDER = listOf(
        "Chrome PDF Viewer", "Chromium PDF Viewer", "Microsoft Edge PDF Viewer",
        "PDF Viewer", "WebKit built-in PDF"
    )

    private val FONT_NAMES = listOf(
        "Arial", "Arial Black", "Arial Narrow", "Calibri", "Cambria", "Cambria Math",
        "Comic Sans MS", "Consolas", "Courier", "Courier New", "Georgia", "Helvetica",
        "Impact", "Lucida Console", "Lucida Sans Unicode", "Microsoft Sans Serif",
        "MS Gothic", "MS PGothic", "MS Sans Serif", "MS Serif", "Palatino Linotype",
        "Segoe Print", "Segoe Script", "Segoe UI", "Segoe UI Light", "Segoe UI Semibold",
        "Segoe UI Symbol", "Tahoma", "Times", "Times New Roman", "Trebuchet MS",
        "Verdana", "Wingdings"
    )

    private val LANGUAGES = listOf("zh-CN", "zh", "zh-TW", "zh-HK", "en-US", "en")

    /** 挑战页参数：question / factor / 自定义 base64 字符表 / 校验接口。 */
    data class WafChallenge(
        val question: String,
        val factor: Int,
        val base64Chars: String,
        val verifyApi: String
    )

    fun isWafPage(text: String?): Boolean {
        if (text.isNullOrBlank()) return false

        return text.contains("wzwsquestion") ||
               text.contains("wzws-waf-cgi") ||
               text.contains("waf_zw_verify") ||
               text.contains("captcha") ||
               text.contains("waf_slider_verify") ||
               text.contains("waf_slider_captcha") ||
               text.contains("slidercaptcha") ||
               text.contains("wzws_reurl") ||
               text.contains("wzws-ray") ||
               (text.contains("LZ=") && text.contains("waf_zw_verify"))
    }

    /** 问答式挑战（可本地静默解算）；滑块/瑞数盾不返回挑战参数。 */
    fun parseChallenge(html: String?): WafChallenge? {
        val params = extractWafParams(html ?: return null) ?: return null
        val factor = params[1].toIntOrNull() ?: return null
        if (params[2].length < 64) return null
        return WafChallenge(params[0], factor, params[2], params[3])
    }

    fun calcAnswer(question: String, factor: Int): String {
        var d = 0
        var s = 1
        for ((p, char) in question.withIndex()) {
            d = 2 * (d + char.code)
            s = 2 * (s + p + 1)
        }
        d = d * factor + s
        return "$ANSWER_PREFIX$d"
    }

    fun encodeCustomBase64(dataBytes: ByteArray, base64Chars: String): String {
        val p = StringBuilder()
        val length = dataBytes.size
        var q = 0
        while (q < length) {
            val f = dataBytes[q].toInt() and 0xFF
            q++
            if (q == length) {
                p.append(base64Chars[f ushr 2])
                p.append(base64Chars[(f and 3) shl 4])
                p.append("==")
                break
            }
            val u = dataBytes[q].toInt() and 0xFF
            q++
            if (q == length) {
                p.append(base64Chars[f ushr 2])
                p.append(base64Chars[((f and 3) shl 4) or ((u and 0xF0) ushr 4)])
                p.append(base64Chars[(u and 0xF) shl 2])
                p.append("=")
                break
            }
            val z = dataBytes[q].toInt() and 0xFF
            q++
            p.append(base64Chars[f ushr 2])
            p.append(base64Chars[((f and 3) shl 4) or ((u and 0xF0) ushr 4)])
            p.append(base64Chars[((u and 0xF) shl 2) or ((z and 0xC0) ushr 6)])
            p.append(base64Chars[z and 0x3F])
        }
        return p.toString()
    }

    /** 生成可直接 POST 给校验接口的请求体。 */
    fun buildSilentPayload(challenge: WafChallenge, timestamp: Long): String {
        val json = buildFpPayload(timestamp, calcAnswer(challenge.question, challenge.factor))
        return encodeCustomBase64(json.toByteArray(Charsets.UTF_8), challenge.base64Chars)
    }

    fun buildFpPayload(timestamp: Long, answer: String): String {
        val y = (timestamp % 10).toInt().takeIf { it != 0 } ?: 10

        val pluginNameJson = PLUGIN_NAME_ORDER.joinToString(",", "[", "]") { it.jsonString() }
        val pluginDetailJson = PLUGIN_NAMES.joinToString(",", "[", "]") { name ->
            "{\"name\":${name.jsonString()},\"description\":\"Portable Document Format\"," +
                "\"filename\":\"internal-pdf-viewer\",\"mimetypes\":[" +
                "{\"type\":\"application/pdf\",\"suffixes\":\"pdf\"}," +
                "{\"type\":\"text/pdf\",\"suffixes\":\"pdf\"}]}"
        }

        val plugins = Section(y)
            .array("details", pluginDetailJson)
            .array("names", pluginNameJson)
            .str("fp", FP_PLUGINS)
            .build()

        val fonts = Section(y)
            .array("names", FONT_NAMES.joinToString(",", "[", "]") { it.jsonString() })
            .str("fp", FP_FONTS)
            .build()

        val screenObject = Section(y)
            .numArray("screenResolution", 1920, 1080)
            .numArray("availableScreenResolution", 1920, 1050)
            .num("colorDepth", 24)
            .undefined("isExtended")
            .num("availTop", 0)
            .num("availLeft", 0)
            .num("pixelDepth", 24)
            .num("top", 0)
            .num("left", 0)
            .obj("orientation", "{\"angle\":0,\"type\":\"landscape-primary\"}")
            .build()

        val intlObject = Section(y)
            .str("locale", "zh-Hans-CN")
            .str("calendar", "gregory")
            .str("numberingSystem", "latn")
            .str("timeZone", "Asia/Shanghai")
            .str("year", "numeric")
            .str("month", "numeric")
            .str("day", "numeric")
            .num("timezoneOffset", -480)
            .build()

        val webgl = Section(y)
            .str("webgl_version", WEBGL_VERSION)
            .str("webgl_vendor_and_renderer", WEBGL_VENDOR_RENDERER)
            .str("webgl_unmasked_renderer", WEBGL_UNMASKED_RENDERER)
            .str("webgl_unmasked_vendor", WEBGL_UNMASKED_VENDOR)
            .numArray("webgl_aliased_point_size_range", 1, 1024)
            .num("webgl_fragment_shader_medium_int_precision_rangeMax", 30)
            .num("webgl_fragment_shader_medium_int_precision_rangeMin", 31)
            .str("fp", FP_WEBGL)
            .build()

        val canvas = Section(y)
            .bool("canvas_winding", true)
            .str("fp", FP_CANVAS)
            .build()

        val deviceInfos = Section(y)
            .undefined("deviceMemory")
            .num("hardwareConcurrency", 8)
            .build()

        val storageObject = Section(y)
            .bool("localStorage", true)
            .bool("openDatabase", false)
            .bool("indexedDb", true)
            .bool("sessionStorage", true)
            .bool("addBehavior", false)
            .build()

        val navigatorObject = Section(y)
            .str("userAgent", FP_USER_AGENT)
            .str("platform", "Win32")
            .str("vendor", "")
            .str("language", "zh-CN")
            .array("languages", LANGUAGES.joinToString(",", "[", "]") { it.jsonString() })
            .str("productSub", "20100101")
            .str("oscpu", "Windows NT 10.0; Win64; x64")
            .build()

        val functions = Section(y)
            .num("eval_tostring_length", 37)
            .build()

        val dateTime = Section(y)
            .numLong("timestamp", timestamp)
            .build()

        val fpInfos = buildString(4096) {
            append("{\"errors\":{}")
            append(",\"plugins\":").append(plugins)
            append(",\"fonts\":").append(fonts)
            append(",\"screenObject\":").append(screenObject)
            append(",\"intlObject\":").append(intlObject)
            append(",\"touchSupport\":[0,false,false]")
            append(",\"audio\":").append(AUDIO_VALUE.jsonString())
            append(",\"webdriver\":false")
            append(",\"webGL\":").append(webgl)
            append(",\"canvas\":").append(canvas)
            append(",\"deviceInfos\":").append(deviceInfos)
            append(",\"storageObject\":").append(storageObject)
            append(",\"navigatorObject\":").append(navigatorObject)
            append(",\"functions\":").append(functions)
            append(",\"dateTime\":").append(dateTime)
            append(",\"fp\":").append(FP_ROOT.jsonString())
            append(",\"protocol\":\"https\"")
            append("}")
        }

        return "{\"fp_infos\":$fpInfos,\"answer\":${answer.jsonString()}," +
            "\"hostname\":\"www.52pojie.cn\",\"scheme\":\"https\"}"
    }

    /** 校验接口成功时返回纯文本 ok。 */
    fun isSilentSolveSuccess(body: String?): Boolean {
        val text = body?.trim() ?: return false
        return text.equals("ok", ignoreCase = true)
    }

    fun extractWafParams(html: String): List<String>? {
        val qMatch = Regex("""wzwsquestion\s*=\s*['"]?(\d+)['"]?""").find(html) ?: Regex("""LZ\s*=\s*['"]?(\d+)['"]?""").find(html)
        val fMatch = Regex("""wzwsfactor\s*=\s*['"]?(\d+)['"]?""").find(html) ?: Regex("""LJ\s*=\s*['"]?(\d+)['"]?""").find(html)
        val bMatch = Regex("""base64_chars\s*=\s*['"]?([^'"]+)['"]?""").find(html) ?: Regex("""LE\s*=\s*['"]?([^'"]+)['"]?""").find(html)

        val apiMatch = Regex("""dynamicapi\s*=\s*['"]?([^'"]+)['"]?""").find(html)

        if (qMatch != null && fMatch != null && bMatch != null) {
            val api = apiMatch?.groupValues?.get(1) ?: DEFAULT_VERIFY_API
            return listOf(qMatch.groupValues[1], fMatch.groupValues[1], bMatch.groupValues[1], api)
        }
        return null
    }

    /**
     * 单个指纹段的拼装器：一边拼 JSON，一边按站点脚本口径累计 verify。
     * 对象/数组/布尔在脚本里都按一个时间种子计入，数值取原值，字符串取长度。
     */
    private class Section(private val y: Int) {
        private val parts = ArrayList<String>()
        private var sum = 0L

        fun str(name: String, value: String) = apply { parts += "${name.jsonString()}:${value.jsonString()}"; sum += value.length }
        fun num(name: String, value: Int) = apply { parts += "${name.jsonString()}:$value"; sum += value }
        fun numLong(name: String, value: Long) = apply { parts += "${name.jsonString()}:$value"; sum += value }
        fun bool(name: String, value: Boolean) = apply { parts += "${name.jsonString()}:$value"; sum += y }
        fun array(name: String, json: String) = apply { parts += "${name.jsonString()}:$json"; sum += y }
        fun obj(name: String, json: String) = apply { parts += "${name.jsonString()}:$json"; sum += y }
        fun numArray(name: String, vararg values: Int) = array(name, values.joinToString(",", "[", "]"))

        /** 脚本中该字段为 undefined：不参与序列化，但累加时按一个对象计。 */
        fun undefined(@Suppress("UNUSED_PARAMETER") name: String) = apply { sum += y }

        fun build(): String {
            if (sum != 0L) parts += "\"verify\":${sum * y}"
            return parts.joinToString(",", "{", "}")
        }
    }

    private fun String.jsonString(): String {
        val sb = StringBuilder(length + 2)
        sb.append('"')
        for (c in this) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append("\\u").append(String.format("%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}