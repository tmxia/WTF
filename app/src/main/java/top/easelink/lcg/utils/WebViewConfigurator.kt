package top.easelink.lcg.utils

import android.annotation.SuppressLint
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import top.easelink.framework.utils.APP_USER_AGENT




object WebViewConfigurator {
    @SuppressLint("SetJavaScriptEnabled")
    fun setupStandardWebView(webView: WebView) {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowContentAccess = true
            allowFileAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            
            userAgentString = APP_USER_AGENT
            
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        
        
        webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        webView.isScrollbarFadingEnabled = true
        
        
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
    }
}
