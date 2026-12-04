package com.twsvn.satools

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.Bundle
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale

class MainActivity : Activity() {

    private lateinit var webView: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this)
        webView.setBackgroundColor(0xFF000000.toInt())
        setContentView(webView)

        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? = serve(request)

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                if (request.url.host == HOST) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                } catch (_: ActivityNotFoundException) {
                }
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    startActivityForResult(params.createIntent(), REQ_FILE)
                    true
                } catch (_: ActivityNotFoundException) {
                    filePathCallback = null
                    false
                }
            }
        }

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(START_URL)
        }
    }

    private fun serve(request: WebResourceRequest): WebResourceResponse? {
        val url = request.url
        if (url.host != HOST) return null
        val path = url.path ?: return notFound()
        if (!path.startsWith(ASSET_PREFIX)) return notFound()

        var name = path.substring(ASSET_PREFIX.length)
        if (name.isEmpty()) name = "index.html"

        val mime = mimeOf(name)
        val encoding = if (isText(mime)) "utf-8" else null
        val rangeHeader = request.requestHeaders["Range"] ?: request.requestHeaders["range"]

        val fd = try {
            assets.openFd(name)
        } catch (_: IOException) {
            null
        }

        if (fd == null) {
            val stream = try {
                assets.open(name)
            } catch (_: IOException) {
                return notFound()
            }
            return WebResourceResponse(mime, encoding, 200, "OK", mapOf("Cache-Control" to "no-cache"), stream)
        }

        val total = fd.length
        val range = if (rangeHeader != null) parseRange(rangeHeader, total) else null
        val channel = FileInputStream(fd.fileDescriptor).channel

        return if (range != null) {
            val length = range[1] - range[0] + 1
            val headers = mapOf(
                "Accept-Ranges" to "bytes",
                "Content-Length" to length.toString(),
                "Content-Range" to "bytes ${range[0]}-${range[1]}/$total",
                "Cache-Control" to "no-cache"
            )
            WebResourceResponse(
                mime, encoding, 206, "Partial Content", headers,
                SliceStream(fd, channel, fd.startOffset + range[0], length)
            )
        } else {
            val headers = mapOf(
                "Accept-Ranges" to "bytes",
                "Content-Length" to total.toString(),
                "Cache-Control" to "no-cache"
            )
            WebResourceResponse(
                mime, encoding, 200, "OK", headers,
                SliceStream(fd, channel, fd.startOffset, total)
            )
        }
    }

    private fun notFound(): WebResourceResponse =
        WebResourceResponse(
            "text/plain", "utf-8", 404, "Not Found",
            mapOf("Cache-Control" to "no-cache"),
            ByteArrayInputStream(ByteArray(0))
        )

    private fun parseRange(header: String, total: Long): LongArray? {
        if (!header.startsWith("bytes=")) return null
        val spec = header.substring(6).substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val first = spec.substring(0, dash)
        val second = spec.substring(dash + 1)
        val start: Long
        var end: Long
        if (first.isEmpty()) {
            val n = second.toLongOrNull() ?: return null
            start = (total - n).coerceAtLeast(0L)
            end = total - 1
        } else {
            start = first.toLongOrNull() ?: return null
            end = if (second.isEmpty()) total - 1 else (second.toLongOrNull() ?: return null)
        }
        if (end >= total) end = total - 1
        if (start > end) return null
        return longArrayOf(start, end)
    }

    private fun isText(mime: String): Boolean =
        mime.startsWith("text/") || mime == "application/json" || mime == "image/svg+xml"

    private fun mimeOf(name: String): String =
        when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "html", "htm" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "css" -> "text/css"
            "json" -> "application/json"
            "txt" -> "text/plain"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "ico" -> "image/x-icon"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            else -> "application/octet-stream"
        }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_FILE) {
            val callback = filePathCallback
            filePathCallback = null
            callback?.onReceiveValue(
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            )
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    private companion object {
        const val HOST = "appassets.androidplatform.net"
        const val ASSET_PREFIX = "/assets/"
        const val START_URL = "https://$HOST/assets/index.html"
        const val REQ_FILE = 1001
    }
}

private class SliceStream(
    private val fd: AssetFileDescriptor,
    private val channel: FileChannel,
    private var position: Long,
    private var remaining: Long
) : InputStream() {

    private val single = ByteArray(1)

    override fun read(): Int {
        val n = read(single, 0, 1)
        return if (n <= 0) -1 else single[0].toInt() and 0xFF
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (remaining <= 0L) return -1
        if (length == 0) return 0
        val want = minOf(length.toLong(), remaining).toInt()
        val n = channel.read(ByteBuffer.wrap(buffer, offset, want), position)
        if (n <= 0) return -1
        position += n
        remaining -= n
        return n
    }

    override fun available(): Int = minOf(remaining, 65536L).toInt()

    override fun close() {
        try {
            fd.close()
        } catch (_: IOException) {
        }
    }
}
