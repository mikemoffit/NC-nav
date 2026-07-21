package com.mikemoffit.ncnav

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.WebView

/**
 * Phone-side screen: the original HTML design concept, served from assets.
 * The car screen is native — see [com.mikemoffit.ncnav.car.NcNavCarAppService].
 */
class MainActivity : Activity() {

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val webView = WebView(this).apply {
            setBackgroundColor(0xFF050709.toInt())
            settings.javaScriptEnabled = true
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(webView)
    }
}
