package com.example.pocketnt.ui.components

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.pocketnt.R
import com.example.pocketnt.data.PreferencesRepository
import java.nio.charset.StandardCharsets

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SoftKeysOverlay(
    prefs: PreferencesRepository,
    onClose: () -> Unit,
    onKeyPress: (vk: Int, mask: Int) -> Unit,
    onTextCommit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val htmlContent = remember {
        context.resources.openRawResource(R.raw.omta).use { it.readBytes().toString(StandardCharsets.UTF_8) }
    }
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    settings.apply {
                        allowFileAccess = false
                        allowContentAccess = false
                        blockNetworkLoads = true
                        domStorageEnabled = true
                        javaScriptEnabled = true
                    }
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean = true
                    }
                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun bounds(docked: Float, landscape: Boolean, l: Float, t: Float, r: Float, b: Float) {
                            // handled gracefully by overlay layout
                        }

                        @JavascriptInterface
                        fun press(vk: Int, mask: Int) {
                            if (vk in 1..254 && mask in 0..15) {
                                post { onKeyPress(vk, mask) }
                            }
                        }

                        @JavascriptInterface
                        fun text(text: String?) {
                            if (text != null) post { onTextCommit(text) }
                        }

                        @JavascriptInterface
                        fun ime() {
                            post { onClose() }
                        }

                        @JavascriptInterface
                        fun autoOpen(): Boolean = prefs.portraitSoftKeyboard

                        @JavascriptInterface
                        fun setAutoOpen(on: Boolean) {
                            prefs.portraitSoftKeyboard = on
                        }

                        @JavascriptInterface
                        fun preferred(): Boolean = prefs.preferBuiltInKeyboard

                        @JavascriptInterface
                        fun setPreferred(on: Boolean) {
                            prefs.preferBuiltInKeyboard = on
                        }

                        @JavascriptInterface
                        fun readClipboard(): String {
                            val clip = clipboard?.primaryClip ?: return ""
                            if (clip.itemCount == 0) return ""
                            return clip.getItemAt(0).text?.toString()?.take(100_000) ?: ""
                        }

                        @JavascriptInterface
                        fun paste(text: String?) {
                            if (text.isNullOrEmpty()) return
                            clipboard?.setPrimaryClip(ClipData.newPlainText("PocketNT", text))
                            post { onTextCommit(text) }
                        }

                        @JavascriptInterface
                        fun about() {
                            // optional credit dialog
                        }
                    }, "Phone")
                    loadDataWithBaseURL(
                        "https://keyboard.invalid/",
                        htmlContent,
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            }
        )
    }
}
