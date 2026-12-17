package com.on3dmr.app.browser

import android.annotation.SuppressLint
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.on3dmr.app.AppContainer
import com.on3dmr.app.data.net.DEFAULT_USER_AGENT
import com.on3dmr.app.data.net.DESKTOP_USER_AGENT
import com.on3dmr.app.data.net.DownloadSpec
import com.on3dmr.app.data.net.FileNames
import com.on3dmr.app.data.net.Http
import com.on3dmr.app.data.net.MediaProbe
import com.on3dmr.app.data.net.StreamProbe
import com.on3dmr.app.data.net.StreamType
import com.on3dmr.app.data.prefs.AppSettings
import com.on3dmr.app.data.prefs.SettingsKeys
import com.on3dmr.app.data.repo.Suggestion
import com.on3dmr.app.util.isDownloadableUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

private const val MAX_DETECTED = 50

class BrowserViewModel(app: Application, private val container: AppContainer) : AndroidViewModel(app) {

    private val appContext: Context = app.applicationContext
    private val settings = container.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val tabs = mutableStateListOf<BrowserTab>()
    var activeTabId by mutableStateOf(0L)
        private set
    val activeTab: BrowserTab? get() = tabs.firstOrNull { it.id == activeTabId }

    var omniboxText by mutableStateOf("")
    var omniboxFocused by mutableStateOf(false)
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
    var isTabSwitcherOpen by mutableStateOf(false)
    var contextMenu by mutableStateOf<LinkContextMenu?>(null)
    val detectedMedia = mutableStateListOf<SniffedMedia>()
    var showMediaSheet by mutableStateOf(false)
    var captureMedia by mutableStateOf(true)
    private val probingStreams = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val probingFiles = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    var jsDialog by mutableStateOf<JsDialogState?>(null)
    var showFindBar by mutableStateOf(false)
    var findQuery by mutableStateOf("")
    var findMatches by mutableStateOf(0)
    var zoomPercent by mutableStateOf(100)
    var showZoomDialog by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var desktopMode by mutableStateOf(false)
        private set
    var adBlockEnabled by mutableStateOf(true)
        private set

    private var nextTabId = 1L
    private var suggestJob: Job? = null

    init {
        desktopMode = settings.value.desktopMode
        captureMedia = settings.value.captureMedia
        adBlockEnabled = settings.value.adBlock
        container.adBlocker.enabled = settings.value.adBlock
        viewModelScope.launch {
            settings.collect { current ->
                val uaChanged = current.desktopMode != desktopMode
                desktopMode = current.desktopMode
                captureMedia = current.captureMedia
                adBlockEnabled = current.adBlock
                if (!captureMedia) {
                    detectedMedia.clear()
                    showMediaSheet = false
                }
                container.adBlocker.enabled = current.adBlock
                if (uaChanged) {
                    tabs.forEach { tab ->
                        tab.webView.settings.userAgentString =
                            if (current.desktopMode) DESKTOP_USER_AGENT else DEFAULT_USER_AGENT
                    }
                }
            }
        }
        viewModelScope.launch {
            val current = settings.first()
            if (tabs.isEmpty()) newTab(url = current.homepage, incognito = current.incognitoDefault)
        }
    }

    fun newTab(url: String? = null, incognito: Boolean = false, select: Boolean = true): BrowserTab {
        val tab = createTab(incognito)
        tabs.add(tab)
        if (select) selectTab(tab.id)
        val target = url ?: settings.value.homepage
        tab.webView.loadUrl(target)
        omniboxText = target
        return tab
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTab(incognito: Boolean): BrowserTab {
        val id = nextTabId++
        val webView = WebView(appContext)
        val tab = BrowserTab(id, webView, incognito)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            cacheMode = if (incognito) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            userAgentString = if (settings.value.desktopMode) DESKTOP_USER_AGENT else DEFAULT_USER_AGENT
        }
        webView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        webView.addJavascriptInterface(MediaBridge(tab), "On3DmrMedia")
        webView.webViewClient = createWebViewClient(tab)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                tab.progress.value = newProgress
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                tab.title.value = title?.takeIf { it.isNotBlank() } ?: tab.url.value.ifBlank { "New tab" }
            }

            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                jsDialog = JsDialogState(message, null, false, result)
                return true
            }

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                jsDialog = JsDialogState(message, null, true, result)
                return true
            }

            override fun onJsPrompt(
                view: WebView,
                url: String,
                message: String,
                defaultValue: String?,
                result: JsPromptResult
            ): Boolean {
                jsDialog = JsDialogState(message, defaultValue ?: "", true, result)
                return true
            }
        }
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            onDownloadDetected(tab, url, userAgent, contentDisposition, mimeType, contentLength)
        }
        webView.setOnLongClickListener { handleLongPress(webView) }
        webView.setFindListener { _, numberOfMatches, _ -> findMatches = numberOfMatches }
        return tab
    }

    private fun createWebViewClient(tab: BrowserTab): WebViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val scheme = request.url.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") return false
            if (scheme == "magnet") {
                message = "Torrent/magnet downloads are not supported yet"
                return true
            }
            return runCatching {
                appContext.startActivity(
                    Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                true
            }.getOrDefault(true)
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (container.adBlocker.shouldBlock(url)) return blockedResponse()
            if (captureMedia) {
                StreamType.detect(url)?.let { detectStream(tab, url, it) }
            }
            if (request.isForMainFrame && isDownloadableUrl(url) && StreamType.detect(url) == null) {
                postSniff(tab, url, "download")
            }
            return null
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            tab.loading.value = true
            tab.progress.value = 0
            tab.url.value = url
            if (url.startsWith("http")) omniboxText = url
        }

        override fun onPageFinished(view: WebView, url: String) {
            tab.loading.value = false
            tab.url.value = url
            updateNavigation(tab)
            if (url.startsWith("http")) omniboxText = url
            if (!tab.incognito && url.startsWith("http")) {
                recordHistory(url, view.title ?: url)
            }
            injectMediaProbe(view)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            tab.url.value = url
            updateNavigation(tab)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) tab.loading.value = false
        }
    }

    private fun blockedResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private fun updateNavigation(tab: BrowserTab) {
        tab.canGoBack.value = tab.webView.canGoBack()
        tab.canGoForward.value = tab.webView.canGoForward()
    }

    private fun handleLongPress(webView: WebView): Boolean {
        val result = webView.hitTestResult ?: return false
        val extra = result.extra
        return when (result.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                contextMenu = LinkContextMenu(linkUrl = extra, imageUrl = null, text = extra)
                true
            }
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                contextMenu = LinkContextMenu(linkUrl = extra, imageUrl = null, text = extra)
                true
            }
            WebView.HitTestResult.IMAGE_TYPE -> {
                contextMenu = LinkContextMenu(linkUrl = null, imageUrl = extra, text = null)
                true
            }
            else -> false
        }
    }

    private fun onDownloadDetected(
        tab: BrowserTab,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long
    ) {
        if (!captureMedia) return
        val type = StreamType.detect(url)
        if (type != null) {
            detectStream(tab, url, type)
            return
        }
        viewModelScope.launch(Dispatchers.Main) {
            val name = FileNames.fromContentDisposition(contentDisposition) ?: FileNames.fromUrl(url)
            val media = SniffedMedia(
                url = url,
                pageUrl = tab.url.value,
                fileName = name,
                mimeType = mimeType,
                sizeBytes = contentLength.takeIf { it > 0 },
                kind = "download",
                userAgent = userAgent,
                cookies = CookieManager.getInstance().getCookie(url)
            )
            addDetected(media)
            if (media.sizeBytes == null || media.mimeType == null) probeDetected(media)
        }
    }

    private fun postSniff(
        tab: BrowserTab,
        url: String,
        kind: String,
        mimeType: String? = null,
        sizeBytes: Long? = null,
        resolution: String? = null,
        durationSeconds: Long? = null
    ) {
        if (!captureMedia || !url.startsWith("http")) return
        viewModelScope.launch(Dispatchers.Main) {
            val media = SniffedMedia(
                url = url,
                pageUrl = tab.url.value,
                fileName = FileNames.fromUrl(url),
                mimeType = mimeType,
                sizeBytes = sizeBytes,
                kind = kind,
                userAgent = tab.webView.settings.userAgentString,
                cookies = CookieManager.getInstance().getCookie(url),
                resolution = resolution,
                durationSeconds = durationSeconds
            )
            addDetected(media)
            if (media.sizeBytes == null || media.mimeType == null) probeDetected(media)
        }
    }

    private fun detectStream(tab: BrowserTab, url: String, type: StreamType) {
        if (!captureMedia) return
        val probeKey = "${type.name}|$url"
        viewModelScope.launch(Dispatchers.Main) {
            if (!probingStreams.add(probeKey)) return@launch
            val pageUrl = tab.url.value
            val userAgent = tab.webView.settings.userAgentString
            val cookies = CookieManager.getInstance().getCookie(url)
            val variants = StreamProbe.probe(
                Http.client,
                DownloadSpec(
                    url = url,
                    referer = pageUrl,
                    userAgent = userAgent,
                    cookies = cookies
                ),
                type
            )
            if (variants.isEmpty()) {
                addDetected(
                    SniffedMedia(
                        url = url,
                        pageUrl = pageUrl,
                        fileName = if (type == StreamType.HLS) "HLS_video.ts" else "DASH_video.mp4",
                        mimeType = if (type == StreamType.HLS) "video/mp2t" else "video/mp4",
                        sizeBytes = null,
                        kind = "stream",
                        userAgent = userAgent,
                        cookies = cookies,
                        streamType = type.name
                    )
                )
            } else {
                variants.forEach { variant ->
                    addDetected(
                        SniffedMedia(
                            url = variant.url,
                            pageUrl = pageUrl,
                            fileName = variant.fileName,
                            mimeType = variant.mimeType,
                            sizeBytes = variant.estimatedBytes,
                            kind = "stream",
                            userAgent = userAgent,
                            cookies = CookieManager.getInstance().getCookie(variant.url) ?: cookies,
                            streamType = variant.type.name,
                            resolution = variant.resolution,
                            durationSeconds = variant.durationSeconds,
                            segmentCount = variant.segmentCount,
                            bandwidth = variant.bandwidth,
                            streamMeta = variant.streamMeta,
                            audioOnly = variant.audioOnly
                        )
                    )
                }
            }
        }
    }

    private fun addDetected(media: SniffedMedia) {
        if (!captureMedia) return
        val existing = detectedMedia.indexOfFirst { it.key == media.key }
        if (existing >= 0) {
            val old = detectedMedia[existing]
            detectedMedia[existing] = old.copy(
                fileName = old.fileName ?: media.fileName,
                mimeType = old.mimeType ?: media.mimeType,
                sizeBytes = old.sizeBytes ?: media.sizeBytes,
                resolution = old.resolution ?: media.resolution,
                durationSeconds = old.durationSeconds ?: media.durationSeconds,
                segmentCount = old.segmentCount ?: media.segmentCount,
                bandwidth = old.bandwidth ?: media.bandwidth,
                streamMeta = old.streamMeta ?: media.streamMeta,
                audioOnly = old.audioOnly || media.audioOnly
            )
        } else {
            if (detectedMedia.size >= MAX_DETECTED) detectedMedia.removeAt(0)
            detectedMedia.add(media)
        }
        showMediaSheet = true
    }

    private fun injectMediaProbe(view: WebView) {
        val script = "(function(){try{" +
            "function report(u,k,w,h,d){if(u&&window.On3DmrMedia){window.On3DmrMedia.reportMedia(u,k||'',w||0,h||0,d||0);}}" +
            "document.querySelectorAll('video,audio,source').forEach(function(el){" +
            "var u=el.currentSrc||el.src;if(u){report(u,el.tagName.toLowerCase(),el.videoWidth||0,el.videoHeight||0,el.duration||0);}});" +
            "try{performance.getEntriesByType('resource').forEach(function(e){" +
            "if(/\\.(m3u8|mpd)(\\?|$)/i.test(e.name)){report(e.name,'stream',0,0,0);}});}catch(e){}" +
            "}catch(e){}})();"
        view.evaluateJavascript(script, null)
    }

    inner class MediaBridge(private val tab: BrowserTab) {
        @JavascriptInterface
        fun reportMedia(url: String, kind: String, width: Int, height: Int, duration: Double) {
            if (!url.startsWith("http", true)) return
            val type = StreamType.detect(url)
            if (type != null) {
                detectStream(tab, url, type)
                return
            }
            if (!isDownloadableUrl(url)) return
            val resolution = if (width > 0 && height > 0) "${width}x$height" else null
            postSniff(
                tab,
                url,
                "media",
                resolution = resolution,
                durationSeconds = duration.toLong().takeIf { it > 0 }
            )
        }
    }

    fun selectTab(id: Long) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        activeTabId = id
        if (tab.url.value.isNotBlank()) omniboxText = tab.url.value
        CookieManager.getInstance().setAcceptCookie(!tab.incognito)
        updateNavigation(tab)
        applyZoom()
    }

    fun closeTab(id: Long) {
        val index = tabs.indexOfFirst { it.id == id }
        if (index < 0) return
        val tab = tabs.removeAt(index)
        runCatching { tab.webView.stopLoading() }
        tab.webView.post { runCatching { tab.webView.destroy() } }
        if (tabs.isEmpty()) {
            newTab(incognito = settings.value.incognitoDefault)
            return
        }
        if (activeTabId == id) selectTab(tabs[index.coerceAtMost(tabs.lastIndex)].id)
    }

    fun closeAllTabs() {
        val old = tabs.toList()
        tabs.clear()
        old.forEach { tab -> tab.webView.post { runCatching { tab.webView.destroy() } } }
        isTabSwitcherOpen = false
        newTab(incognito = settings.value.incognitoDefault)
    }

    fun toggleTabSwitcher(open: Boolean = !isTabSwitcherOpen) {
        isTabSwitcherOpen = open
    }

    fun onOmniboxChange(text: String) {
        omniboxText = text
        suggestJob?.cancel()
        if (text.isBlank()) {
            suggestions = emptyList()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(150)
            suggestions = container.library.suggest(text)
        }
    }

    fun clearOmnibox() {
        omniboxText = ""
        suggestions = emptyList()
    }

    fun submitOmnibox(input: String) {
        val url = normalize(input)
        suggestions = emptyList()
        omniboxFocused = false
        loadUrl(url)
    }

    private fun looksLikeUrl(text: String): Boolean {
        if (text.contains("://")) return true
        if (text.startsWith("localhost")) return true
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$").matches(text)) return true
        return Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(/\\S*)?$").matches(text)
    }

    fun normalize(input: String): String {
        val text = input.trim()
        if (text.isEmpty()) return settings.value.homepage
        if (looksLikeUrl(text)) return if (text.contains("://")) text else "https://$text"
        return settings.value.searchEngine.searchUrl(text)
    }

    fun loadUrl(url: String) {
        if (container.stubs.torrent.isMagnetLink(url)) {
            message = "Torrent/magnet downloads are not supported yet"
            return
        }
        val tab = activeTab
        if (tab == null) {
            newTab(url = url)
            return
        }
        tab.webView.loadUrl(url)
        omniboxText = url
    }

    fun goBack() {
        val tab = activeTab ?: return
        if (tab.webView.canGoBack()) tab.webView.goBack()
    }

    fun goForward() {
        val tab = activeTab ?: return
        if (tab.webView.canGoForward()) tab.webView.goForward()
    }

    fun reload() {
        activeTab?.webView?.reload()
    }

    fun stopLoading() {
        activeTab?.webView?.stopLoading()
    }

    fun reloadOrStop() {
        val tab = activeTab ?: return
        if (tab.loading.value) tab.webView.stopLoading() else tab.webView.reload()
    }

    fun goHome() {
        loadUrl(settings.value.homepage)
    }

    fun openExternalUrl(url: String) {
        if (url.startsWith("http", true)) loadUrl(url)
    }

    fun toggleAdBlock() {
        val next = !adBlockEnabled
        adBlockEnabled = next
        container.adBlocker.enabled = next
        viewModelScope.launch {
            container.settings.put(SettingsKeys.adBlock, next)
        }
        message = if (next) "Ad blocking enabled" else "Ad blocking disabled"
    }

    fun toggleDesktopMode() {
        viewModelScope.launch {
            val next = !settings.value.desktopMode
            container.settings.put(SettingsKeys.desktopMode, next)
            tabs.forEach { tab ->
                tab.webView.settings.userAgentString =
                    if (next) DESKTOP_USER_AGENT else DEFAULT_USER_AGENT
            }
            activeTab?.webView?.reload()
            message = if (next) "Desktop mode enabled" else "Desktop mode disabled"
        }
    }

    fun showFindBar() {
        showFindBar = true
    }

    fun updateFindQuery(query: String) {
        findQuery = query
        if (query.isBlank()) {
            activeTab?.webView?.clearMatches()
            findMatches = 0
        } else {
            activeTab?.webView?.findAllAsync(query)
        }
    }

    fun findNext() {
        if (findQuery.isNotBlank()) activeTab?.webView?.findNext(true)
    }

    fun findPrevious() {
        if (findQuery.isNotBlank()) activeTab?.webView?.findNext(false)
    }

    fun closeFindBar() {
        activeTab?.webView?.clearMatches()
        showFindBar = false
        findQuery = ""
        findMatches = 0
    }

    fun openZoomDialog() {
        showZoomDialog = true
    }

    fun closeZoomDialog() {
        showZoomDialog = false
    }

    fun setZoom(percent: Int) {
        zoomPercent = percent.coerceIn(50, 200)
        applyZoom()
    }

    fun zoomIn() = setZoom(zoomPercent + 10)

    fun zoomOut() = setZoom(zoomPercent - 10)

    private fun applyZoom() {
        activeTab?.webView?.settings?.textZoom = zoomPercent
    }

    fun addCurrentBookmark(folder: String = "") {
        val tab = activeTab ?: return
        val url = tab.url.value
        if (!url.startsWith("http")) {
            message = "Nothing to bookmark yet"
            return
        }
        viewModelScope.launch {
            container.library.addBookmark(tab.title.value, url, folder)
            message = "Bookmark added"
        }
    }

    fun downloadLink(url: String, mimeType: String? = null) {
        if (container.stubs.torrent.isMagnetLink(url)) {
            message = "Torrent/magnet downloads are not supported yet"
            return
        }
        if (!url.startsWith("http", true)) {
            message = "Unsupported link"
            return
        }
        StreamType.detect(url)?.let { type ->
            activeTab?.let { detectStream(it, url, type) }
            contextMenu = null
            return
        }
        val tab = activeTab
        viewModelScope.launch {
            container.downloadEngine.enqueue(
                DownloadSpec(
                    url = url,
                    fileName = FileNames.fromUrl(url),
                    mimeType = mimeType,
                    referer = tab?.url?.value,
                    userAgent = tab?.webView?.settings?.userAgentString ?: DEFAULT_USER_AGENT,
                    cookies = CookieManager.getInstance().getCookie(url)
                )
            )
            contextMenu = null
            message = "Download queued"
        }
    }

    fun openMediaSheet() {
        showMediaSheet = true
    }

    fun dismissMediaSheet() {
        showMediaSheet = false
    }

    fun clearDetectedMedia() {
        detectedMedia.clear()
        probingStreams.clear()
        probingFiles.clear()
        showMediaSheet = false
    }

    fun downloadDetected(items: List<SniffedMedia>) {
        if (items.isEmpty()) {
            message = "Select at least one file"
            return
        }
        viewModelScope.launch {
            val queuedItems = mutableListOf<SniffedMedia>()
            items.forEach { media ->
                runCatching {
                    container.downloadEngine.enqueue(
                        DownloadSpec(
                            url = media.url,
                            fileName = media.fileName ?: FileNames.fromUrl(media.url),
                            mimeType = media.mimeType,
                            referer = media.pageUrl,
                            userAgent = media.userAgent ?: DEFAULT_USER_AGENT,
                            cookies = media.cookies,
                            streamType = StreamType.from(media.streamType),
                            streamMeta = media.streamMeta,
                            totalBytes = media.sizeBytes
                        )
                    )
                }.onSuccess { queuedItems += media }
            }
            detectedMedia.removeAll(queuedItems)
            if (detectedMedia.isEmpty()) showMediaSheet = false
            message = "Queued ${queuedItems.size} of ${items.size} download(s)"
        }
    }

    fun toggleCaptureMedia(enabled: Boolean) {
        captureMedia = enabled
        viewModelScope.launch {
            container.settings.put(SettingsKeys.captureMedia, enabled)
        }
        if (!enabled) {
            detectedMedia.clear()
            probingStreams.clear()
            probingFiles.clear()
            showMediaSheet = false
        }
    }

    fun probeDetected(media: SniffedMedia) {
        if (media.streamType != "FILE") return
        if (media.sizeBytes != null && media.mimeType != null) return
        val probeKey = media.url
        if (!probingFiles.add(probeKey)) return
        viewModelScope.launch {
            val probe = runCatching {
                MediaProbe.probe(
                    Http.client,
                    DownloadSpec(
                        url = media.url,
                        referer = media.pageUrl,
                        userAgent = media.userAgent,
                        cookies = media.cookies
                    )
                )
            }.getOrNull() ?: return@launch
            val index = detectedMedia.indexOfFirst { it.key == media.key }
            if (index >= 0) {
                val current = detectedMedia[index]
                detectedMedia[index] = current.copy(
                    fileName = current.fileName ?: probe.fileName,
                    mimeType = current.mimeType ?: probe.mimeType,
                    sizeBytes = current.sizeBytes ?: probe.totalBytes.takeIf { it > 0 }
                )
            }
        }
    }

    fun copyText(text: String) {
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("on3dmr", text))
        message = "Copied to clipboard"
    }

    fun shareText(text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(Intent.createChooser(intent, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun dismissContextMenu() {
        contextMenu = null
    }

    fun confirmJsDialog(value: String?) {
        val dialog = jsDialog ?: return
        when (val result = dialog.result) {
            is JsPromptResult -> result.confirm(value ?: "")
            else -> result.confirm()
        }
        jsDialog = null
    }

    fun cancelJsDialog() {
        jsDialog?.result?.cancel()
        jsDialog = null
    }

    fun clearBrowsingData() {
        tabs.forEach { tab ->
            runCatching {
                tab.webView.clearCache(true)
                tab.webView.clearHistory()
                tab.webView.clearFormData()
            }
        }
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
    }

    fun consumeMessage() {
        message = null
    }

    private fun recordHistory(url: String, title: String) {
        viewModelScope.launch {
            container.library.recordVisit(url, title)
        }
    }

    override fun onCleared() {
        tabs.forEach { runCatching { it.webView.destroy() } }
        tabs.clear()
        super.onCleared()
    }
}
