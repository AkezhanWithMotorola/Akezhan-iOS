package com.lormusic.app

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lormusic.app.model.LocalStrings
import com.lormusic.app.ui.components.FullWindowDialog
import com.lormusic.app.ui.components.LocalDialogBottomInset
import com.lormusic.app.ui.components.LocalDialogTopInset

private val HTML = Regex("<!doctype html|<html[\\s>]", RegexOption.IGNORE_CASE)
/** Whether a piece of code from Lorraine is a page which can be opened. */
internal fun isPage(type: String, code: String) = code.isNotBlank() && (type.trim().lowercase() in setOf("html", "htm") || HTML.containsMatchIn(code))

/** A page which Lorraine has written. It runs by itself: it sees neither files nor anything of the app, and links open in the browser. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun LorrainePage(html: String, close: () -> Unit) = FullWindowDialog(onDismissRequest = close, whole = true) {
    var page by remember { mutableStateOf<WebView?>(null) }; val ground = MaterialTheme.colorScheme.background
    // An address of its own instead of none: pages which keep something, games above all, stop without it.
    fun WebView.open() = loadDataWithBaseURL("https://page.akehook.invalid/", html, "text/html", "utf-8", null)
    Column(Modifier.fillMaxSize().background(ground).padding(top = LocalDialogTopInset.current, bottom = LocalDialogBottomInset.current)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Icons.Filled.Close, LocalStrings.current.close, tint = MaterialTheme.colorScheme.onBackground) }
            Text(beta190Text("Страница от Lorraine", "A page by Lorraine", "Сторінка від Lorraine", "Eine Seite von Lorraine", "Strona od Lorraine"), Modifier.weight(1f).padding(horizontal = 8.dp), MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            IconButton({ page?.open() }) { Icon(Icons.Filled.Refresh, beta190Text("Обновить", "Reload", "Оновити", "Neu laden", "Odśwież"), tint = MaterialTheme.colorScheme.onBackground) }
        }
        AndroidView({ context -> WebView(context).apply {
            settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; loadWithOverviewMode = true; useWideViewPort = true }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.hasGesture() && request.url.scheme?.lowercase() in setOf("http", "https")) runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }
            }
            page = this; open()
        } }, Modifier.weight(1f).fillMaxWidth(), onRelease = { page = null; it.destroy() })
    }
}
