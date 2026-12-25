package com.example.rustbrowser

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ComponentCallbacks2
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.print.PrintAttributes
import android.print.PrintManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** A tab holds only light data. A background tab has no WebView, to save RAM. */
private class Tab {
    @Volatile var url = ""
    var title = "New tab"
    var icon: Bitmap? = null
    var state: Bundle? = null
    var desktop = false
    val blocked = AtomicInteger()
}

class MainActivity : Activity() {
    private val tabs = mutableListOf<Tab>()
    private var current = 0
    private var live: WebView? = null
    private lateinit var store: Store
    private lateinit var root: LinearLayout
    private lateinit var pages: FrameLayout
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabButton: TextView
    private lateinit var shield: ImageView
    private lateinit var badge: TextView
    private var fullscreen: View? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    @Volatile private var adsOn = true
    @Volatile private var allowed = emptySet<String>()
    private var dark = false
    private var applied = ""
    private var scripts = emptyList<Script>()
    private val closed = mutableListOf<Page>()

    private val tab get() = tabs[current]
    private val surface get() = Color.parseColor(if (dark) "#202124" else "#FFFFFF")
    private val pill get() = Color.parseColor(if (dark) "#303134" else "#F1F3F4")
    private val ink get() = Color.parseColor(if (dark) "#E8EAED" else "#3C4043")
    private val blue = Color.parseColor("#1A73E8")

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    private fun host(url: String) = Uri.parse(url).host ?: ""
    private fun settingsKey() =
        listOf("js", "images", "desktop", "block3p", "ads").joinToString { store.flag(it, true).toString() } +
            store.flag("low_ram", false) +
            store.number("zoom", 100) + store.number("engine", 0) + store.number("bg", 0) + allowed

    override fun onCreate(savedInstanceState: Bundle?) {
        store = Store(this)
        dark = store.flag("dark", false)
        setTheme(
            if (dark) android.R.style.Theme_Material_NoActionBar
            else android.R.style.Theme_Material_Light_NoActionBar
        )
        super.onCreate(savedInstanceState)
        window.statusBarColor = surface
        window.navigationBarColor = surface
        @Suppress("DEPRECATION")
        if (!dark) window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        readBlocker()
        scripts = store.scripts
        buildInterface()

        if (store.flag("restore", true)) {
            store.pages("tabs").forEach { page ->
                tabs.add(Tab().apply { url = page.url; title = page.title })
            }
        }
        val link = intent?.dataString
        if (link != null) newTab(link)
        else if (tabs.isEmpty()) newTab()
        else open(store.number("current", 0).coerceIn(0, tabs.lastIndex))
    }

    private fun readBlocker() {
        adsOn = store.flag("ads", true)
        allowed = store.allowedSites
    }

    private fun buildInterface() {
        address = EditText(this).apply {
            hint = "Search or type web address"
            setSingleLine()
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setTextColor(ink)
            setHintTextColor(Color.GRAY)
            setPadding(dp(16), 0, dp(16), 0)
            compoundDrawablePadding = dp(10)
            background = GradientDrawable().apply {
                setColor(pill)
                cornerRadius = dp(21).toFloat()
            }
            setOnEditorActionListener { _, _, _ -> go(); true }
        }

        shield = ImageView(this).apply {
            setImageResource(R.drawable.ic_shield)
            setPadding(dp(9), dp(9), dp(9), dp(9))
            contentDescription = "Ad blocker"
        }
        badge = TextView(this).apply {
            textSize = 9f
            setTextColor(Color.WHITE)
            setPadding(dp(4), 0, dp(4), 0)
            background = GradientDrawable().apply {
                setColor(blue)
                cornerRadius = dp(8).toFloat()
            }
        }
        val shieldBox = FrameLayout(this).apply {
            addView(shield, FrameLayout.LayoutParams(-1, -1))
            addView(badge, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
            setOnClickListener { showBlocker() }
        }

        tabButton = TextView(this).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(ink)
            background = GradientDrawable().apply {
                setStroke(dp(2), ink)
                cornerRadius = dp(5).toFloat()
            }
        }
        val tabBox = FrameLayout(this).apply {
            addView(tabButton, FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER))
            setOnClickListener { showTabs() }
        }

        val toolbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(6))
            addView(glyph("⌂", "Home") { goHome() }, LinearLayout.LayoutParams(dp(40), dp(42)))
            addView(address, LinearLayout.LayoutParams(0, dp(42), 1f))
            addView(shieldBox, LinearLayout.LayoutParams(dp(40), dp(42)))
            addView(tabBox, LinearLayout.LayoutParams(dp(36), dp(42)))
            addView(glyph("⋮", "Menu") { showMenu(it) }, LinearLayout.LayoutParams(dp(36), dp(42)))
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(blue)
        }
        pages = FrameLayout(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(surface)
            addView(toolbar, LinearLayout.LayoutParams(-1, -2))
            addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
            addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        setContentView(root)
    }

    private fun glyph(label: String, name: String, action: (View) -> Unit) = TextView(this).apply {
        text = label
        contentDescription = name
        textSize = 23f
        gravity = Gravity.CENTER
        setTextColor(ink)
        setOnClickListener { action(it) }
    }

    private fun createWebView(owner: Tab): WebView {
        val view = WebView(this)
        view.settings.domStorageEnabled = true
        view.settings.builtInZoomControls = true
        view.settings.displayZoomControls = false
        view.setBackgroundColor(surface)
        applySettings(view, owner)
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) {
                val home = url.startsWith("about:") || url.startsWith("data:")
                owner.url = if (home) "" else url
                owner.icon = null
                owner.blocked.set(0)
                if (home) owner.title = "New tab"
                if (v === live) showAddress()
            }

            override fun onPageFinished(v: WebView, url: String) {
                runScripts(v, url)
                if (owner.url.isNotEmpty() && store.flag("history_on", true)) {
                    store.addHistory(Page(v.title ?: owner.url, owner.url))
                }
            }

            // Only web links load; other schemes are ignored.
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                if (request.url.scheme !in listOf("http", "https")) return true
                // A tapped link to a .user.js file offers to install it.
                if (request.isForMainFrame && request.hasGesture() && isScriptLink(request.url.toString())) {
                    fetchScript(request.url.toString())
                    return true
                }
                return false
            }

            // Runs off the main thread. Pages the user opens still load.
            override fun shouldInterceptRequest(
                v: WebView, request: WebResourceRequest
            ): WebResourceResponse? {
                if (request.url.host == "appbg.invalid") return background(owner.url.isEmpty())
                if (!adsOn || request.isForMainFrame || host(owner.url) in allowed) return null
                if (!Core.isBlocked(request.url.toString())) return null
                owner.blocked.incrementAndGet()
                v.post { if (v === live) showBadge() }
                return WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, value: Int) {
                if (v === live) showProgress(value)
            }

            override fun onReceivedTitle(v: WebView, title: String) {
                if (owner.url.isNotEmpty()) owner.title = title
            }

            override fun onReceivedIcon(v: WebView, icon: Bitmap) {
                if (owner.url.isEmpty()) return
                owner.icon = Bitmap.createScaledBitmap(icon, dp(20), dp(20), true)
                if (v === live) showAddress()
            }

            override fun onShowCustomView(video: View, callback: CustomViewCallback) {
                fullscreen = video
                root.visibility = View.GONE
                addContentView(video, ViewGroup.LayoutParams(-1, -1))
            }

            override fun onHideCustomView() {
                fullscreen?.let { (it.parent as ViewGroup).removeView(it) }
                fullscreen = null
                root.visibility = View.VISIBLE
            }

            override fun onShowFileChooser(
                v: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    startActivityForResult(params.createIntent(), 1)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }
        }
        view.setDownloadListener { url, agent, disposition, mime, _ -> download(url, agent, disposition, mime) }
        return view
    }

    private fun background(onHome: Boolean): WebResourceResponse {
        val file = java.io.File(filesDir, "background")
        val data = if (onHome && file.exists()) file.inputStream() else "".byteInputStream()
        return WebResourceResponse("image/*", null, data).apply {
            responseHeaders = mapOf("Cache-Control" to "no-store")
        }
    }

    private fun applySettings(view: WebView, owner: Tab) {
        // Android 13 and newer can darken sites that have no dark style of their own.
        if (Build.VERSION.SDK_INT >= 33) view.settings.isAlgorithmicDarkeningAllowed = dark
        val desktop = owner.desktop || store.flag("desktop", false)
        view.settings.apply {
            javaScriptEnabled = store.flag("js", true)
            loadsImagesAutomatically = store.flag("images", true) && !store.flag("low_ram", false)
            textZoom = store.number("zoom", 100)
            useWideViewPort = true
            loadWithOverviewMode = desktop
            userAgentString = if (desktop) {
                WebSettings.getDefaultUserAgent(this@MainActivity)
                    .replaceFirst(Regex("\\(.*?\\)"), "(X11; Linux x86_64)")
                    .replace("Version/4.0 ", "")
                    .replace("Mobile ", "")
            } else {
                // Identify as a mobile browser rather than an app's embedded page.
                WebSettings.getDefaultUserAgent(this@MainActivity)
                    .replace("; wv", "")
                    .replace("Version/4.0 ", "")
            }
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, !store.flag("block3p", true))
    }

    private fun download(url: String, agent: String, disposition: String?, mime: String?) {
        if (!url.startsWith("http")) return toast("This download type is not supported")
        val name = URLUtil.guessFileName(url, disposition, mime)
        val request = DownloadManager.Request(Uri.parse(url))
            .addRequestHeader("User-Agent", agent)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
        if (Build.VERSION.SDK_INT >= 29) {
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        } else {
            request.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name)
        }
        getSystemService(DownloadManager::class.java).enqueue(request)
        toast("Downloading $name")
    }

    private fun newTab(url: String = "") {
        suspendLive()
        tabs.add(Tab().also { it.url = url })
        open(tabs.lastIndex)
    }

    private fun suspendLive() {
        val view = live ?: return
        tab.state = Bundle().also { view.saveState(it) }
        destroyLive()
    }

    private fun destroyLive() {
        live?.let {
            pages.removeView(it)
            it.destroy()
        }
        live = null
    }

    private fun open(index: Int) {
        current = index
        val view = createWebView(tab)
        live = view
        pages.addView(view, FrameLayout.LayoutParams(-1, -1))
        val state = tab.state
        val url = tab.url
        if (url.isEmpty()) goHome()
        else if (state == null || view.restoreState(state) == null) view.loadUrl(url)
        tabButton.text = tabs.size.toString()
        applied = settingsKey()
        showAddress()
        showProgress(view.progress)
    }

    private fun closeTab(index: Int) {
        if (index == current) {
            destroyLive()
            remember(tabs.removeAt(index))
            if (tabs.isEmpty()) newTab() else open(minOf(index, tabs.lastIndex))
        } else {
            remember(tabs.removeAt(index))
            if (index < current) current--
            tabButton.text = tabs.size.toString()
        }
    }

    private fun drawable(icon: Bitmap?) = icon?.let { BitmapDrawable(resources, it) }

    private fun showTabs() {
        val adapter = object : ArrayAdapter<Tab>(this, android.R.layout.simple_list_item_1, tabs) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = super.getView(position, convertView, parent) as TextView
                val item = tabs[position]
                row.text = item.title
                row.setSingleLine()
                row.compoundDrawablePadding = dp(14)
                row.setCompoundDrawablesWithIntrinsicBounds(drawable(item.icon), null, null, null)
                return row
            }
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Tabs (hold to close)")
            .setAdapter(adapter) { _, i ->
                if (i != current) {
                    suspendLive()
                    open(i)
                }
            }
            .setPositiveButton("New tab") { _, _ -> newTab() }
            .create()
        dialog.show()
        dialog.listView.setOnItemLongClickListener { _, _, i, _ ->
            dialog.dismiss()
            closeTab(i)
            true
        }
    }

    private fun showMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        fun item(label: String, action: () -> Unit) {
            menu.menu.add(label).setOnMenuItemClickListener { action(); true }
        }
        item("New tab") { newTab() }
        if (live?.canGoForward() == true) item("Forward") { live?.goForward() }
        item("Reload") { live?.reload() }
        if (closed.isNotEmpty()) item("Reopen closed tab") { newTab(closed.removeAt(closed.lastIndex).url) }
        if (tab.url.isNotEmpty()) {
            item("Bookmark this page") { bookmark() }
            item("Share…") { share() }
            item("Find in page") { find() }
            item("Translate") { translate() }
            item("Save as PDF / Print") { printPage() }
            item("Add to Home screen") { addShortcut() }
            item(if (tab.desktop) "Mobile site" else "Desktop site") {
                tab.desktop = !tab.desktop
                live?.let { applySettings(it, tab); it.reload() }
            }
        }
        item("Bookmarks") { showPages("Bookmarks", "bookmarks") }
        item("History") { showPages("History", "history") }
        item("Downloads") { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
        item("Add-ons") { showScripts() }
        item(if (dark) "Dark mode: on" else "Dark mode: off") {
            store.setFlag("dark", !dark)
            recreate()
        }
        val low = store.flag("low_ram", false)
        item(if (low) "Low RAM mode: on" else "Low RAM mode: off") {
            store.setFlag("low_ram", !low)
            applied = settingsKey()
            live?.let {
                applySettings(it, tab)
                it.clearCache(false)
                if (tab.url.isNotEmpty()) it.reload()
            }
            toast(if (low) "Images are back on" else "Images off; page is freed when you leave the app")
        }
        item("Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }
        menu.show()
    }

    private fun remember(old: Tab) {
        if (old.url.isEmpty()) return
        closed.add(Page(old.title, old.url))
        if (closed.size > 10) closed.removeAt(0)
    }

    private fun translate() {
        val target = java.util.Locale.getDefault().language
        live?.loadUrl("https://translate.google.com/translate?sl=auto&tl=$target&u=" + Uri.encode(tab.url))
    }

    private fun printPage() {
        val view = live ?: return
        val name = tab.title
        getSystemService(PrintManager::class.java)
            .print(name, view.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
    }

    private fun addShortcut() {
        val manager = getSystemService(ShortcutManager::class.java)
        if (!manager.isRequestPinShortcutSupported) return toast("Your home screen does not support this")
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(tab.url), this, MainActivity::class.java)
        val icon = tab.icon?.let { Icon.createWithBitmap(it) } ?: Icon.createWithResource(this, R.mipmap.ic_launcher)
        val shortcut = ShortcutInfo.Builder(this, tab.url)
            .setShortLabel(tab.title.ifBlank { host(tab.url) })
            .setIcon(icon)
            .setIntent(open)
            .build()
        manager.requestPinShortcut(shortcut, null)
    }

    private fun isScriptLink(url: String) = Uri.parse(url).path?.endsWith(".user.js") == true

    private fun runScripts(view: WebView, url: String) {
        scripts.forEachIndexed { i, script ->
            if (script.on && Core.scriptApplies(script.source, url)) {
                // The marker stops a second run if the page reports finishing twice.
                view.evaluateJavascript(
                    "(function(){if(window.__addon$i)return;window.__addon$i=1;\n${script.source}\n})();", null
                )
            }
        }
    }

    private fun saveScripts(list: List<Script>) {
        store.scripts = list
        scripts = list
        live?.reload()
    }

    private fun showScripts() {
        val names = scripts.map { Core.scriptName(it.source) + if (it.on) "" else " (off)" }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Add-ons (user scripts)")
            .setPositiveButton("Add from link") { _, _ -> askScriptLink() }
            .setNegativeButton("Close", null)
        if (names.isEmpty()) dialog.setMessage("No add-ons yet. Add a .user.js link.")
        else dialog.setItems(names.toTypedArray()) { _, i -> editScript(i) }
        dialog.show()
    }

    private fun editScript(index: Int) {
        val script = scripts[index]
        AlertDialog.Builder(this)
            .setTitle(Core.scriptName(script.source))
            .setPositiveButton(if (script.on) "Turn off" else "Turn on") { _, _ ->
                saveScripts(scripts.mapIndexed { i, s -> if (i == index) s.copy(on = !s.on) else s })
            }
            .setNegativeButton("Remove") { _, _ -> saveScripts(scripts.filterIndexed { i, _ -> i != index }) }
            .show()
    }

    private fun askScriptLink() {
        val input = EditText(this).apply {
            setSingleLine()
            hint = "https://…/name.user.js"
        }
        AlertDialog.Builder(this)
            .setTitle("Add-on link")
            .setView(input)
            .setPositiveButton("Get") { _, _ -> fetchScript(input.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun fetchScript(link: String) {
        if (!link.startsWith("https://")) return toast("Add-on links must start with https://")
        thread {
            val source = runCatching {
                val connection = URL(link).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.inputStream.bufferedReader().use { reader ->
                    val text = StringBuilder()
                    val buffer = CharArray(8192)
                    while (true) {
                        val n = reader.read(buffer)
                        if (n < 0) break
                        text.append(buffer, 0, n)
                        check(text.length <= 1_000_000)
                    }
                    text.toString()
                }
            }.getOrNull()
            runOnUiThread { if (!isFinishing && !isDestroyed) confirmScript(source) }
        }
    }

    private fun confirmScript(source: String?) {
        if (source == null || source.trimStart().startsWith("<") || "// ==UserScript==" !in source) {
            return toast("That link is not a user script")
        }
        val name = Core.scriptName(source)
        AlertDialog.Builder(this)
            .setTitle("Install $name?")
            .setMessage("It can read and change the pages it runs on, including what you type. Only install scripts you trust.")
            .setPositiveButton("Install") { _, _ ->
                saveScripts(scripts.filter { Core.scriptName(it.source) != name } + Script(source, true))
                toast("Installed")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showBlocker() {
        val site = host(tab.url)
        val off = site in allowed
        val status = when {
            !adsOn -> "The ad blocker is off."
            off -> "Ads are allowed on $site."
            else -> "${tab.blocked.get()} requests blocked on this page."
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Ad blocker")
            .setMessage(status)
            .setPositiveButton(if (adsOn) "Turn off" else "Turn on") { _, _ ->
                store.setFlag("ads", !adsOn)
                refreshBlocker()
            }
        if (adsOn && site.isNotEmpty()) {
            dialog.setNeutralButton(if (off) "Block on this site" else "Allow this site") { _, _ ->
                store.allowedSites = if (off) allowed - site else allowed + site
                refreshBlocker()
            }
        }
        dialog.show()
    }

    private fun refreshBlocker() {
        readBlocker()
        applied = settingsKey()
        showBadge()
        live?.reload()
    }

    private fun showBadge() {
        val count = tab.blocked.get()
        val active = adsOn && host(tab.url) !in allowed
        shield.setColorFilter(if (active) blue else Color.GRAY)
        badge.text = if (count > 99) "99+" else count.toString()
        badge.visibility = if (active && count > 0) View.VISIBLE else View.GONE
    }

    private fun bookmark() {
        val others = store.pages("bookmarks").filter { it.url != tab.url }
        store.setPages("bookmarks", listOf(Page(tab.title, tab.url)) + others)
        toast("Bookmarked")
    }

    private fun showPages(title: String, key: String) {
        val list = store.pages(key)
        if (list.isEmpty()) return toast("No ${title.lowercase()} yet")
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (key == "bookmarks") "$title (hold to remove)" else title)
            .setItems(list.map { it.title.ifBlank { it.url } }.toTypedArray()) { _, i -> live?.loadUrl(list[i].url) }
            .create()
        dialog.show()
        if (key == "bookmarks") dialog.listView.setOnItemLongClickListener { _, _, i, _ ->
            store.setPages(key, list.filterIndexed { n, _ -> n != i })
            dialog.dismiss()
            true
        }
    }

    private fun share() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tab.url)
        startActivity(Intent.createChooser(send, "Share link"))
    }

    private fun find() {
        val input = EditText(this).apply { setSingleLine() }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Find in page")
            .setView(input)
            .setPositiveButton("Next", null)
            .setNegativeButton("Close") { _, _ -> live?.clearMatches() }
            .create()
        dialog.show()
        dialog.window?.setGravity(Gravity.TOP)
        var last = ""
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val text = input.text.toString()
            if (text == last) live?.findNext(true) else live?.findAllAsync(text)
            last = text
        }
    }

    private fun goHome() {
        live?.loadDataWithBaseURL(null, Core.homePage(dark, store.number("engine", 0)), "text/html", "utf-8", null)
    }

    private fun showAddress() {
        address.setText(tab.url)
        address.setCompoundDrawablesWithIntrinsicBounds(drawable(tab.icon), null, null, null)
        showBadge()
    }

    private fun showProgress(value: Int) {
        progress.progress = value
        progress.visibility = if (value in 1..99) View.VISIBLE else View.INVISIBLE
    }

    private fun go() {
        val target = Core.resolve(address.text.toString(), store.number("engine", 0))
        if (isScriptLink(target)) fetchScript(target) else live?.loadUrl(target)
        address.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
    }

    // In Low RAM mode the page is freed once the app is out of sight.
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN && store.flag("low_ram", false) &&
            fileCallback == null && fullscreen == null
        ) suspendLive()
    }

    override fun onStart() {
        super.onStart()
        if (live == null && tabs.isNotEmpty()) open(current)
    }

    override fun onResume() {
        super.onResume()
        // Apply anything changed on the settings screen.
        if (store.flag("dark", false) != dark) return recreate()
        readBlocker()
        if (settingsKey() != applied) {
            applied = settingsKey()
            live?.let {
                applySettings(it, tab)
                if (tab.url.isEmpty()) goHome() else it.reload()
            }
            showBadge()
        }
    }

    override fun onStop() {
        super.onStop()
        store.setPages("tabs", tabs.map { Page(it.title, it.url) })
        store.setNumber("current", current)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { newTab(it) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 1) {
            fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            fileCallback = null
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = live
        if (fullscreen != null) view?.webChromeClient?.onHideCustomView()
        else if (view != null && view.canGoBack()) view.goBack()
        else if (tabs.size > 1) closeTab(current)
        else super.onBackPressed()
    }

    override fun onDestroy() {
        destroyLive()
        super.onDestroy()
    }
}
