package com.example.rustbrowser

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** A tab holds only light data. A background tab has no WebView, to save RAM. */
private class Tab {
    var url = ""
    var title = "Home"
    var icon: Bitmap? = null
    var state: Bundle? = null
}

class MainActivity : Activity() {
    private val tabs = mutableListOf<Tab>()
    private var current = 0
    private var live: WebView? = null
    private lateinit var pages: FrameLayout
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var tabButton: TextView

    private val dark = Color.parseColor("#0F1117")
    private val accent = Color.parseColor("#A5B4FC")
    private val tab get() = tabs[current]

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = dark
        window.navigationBarColor = dark

        address = EditText(this).apply {
            hint = "Search Google or enter address"
            setSingleLine()
            textSize = 15f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            compoundDrawablePadding = dp(10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#262B40"))
                cornerRadius = dp(24).toFloat()
            }
            setOnEditorActionListener { _, _, _ -> go(); true }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        pages = FrameLayout(this)

        val bar = LinearLayout(this)
        bar.addView(button("‹") { live?.let { if (it.canGoBack()) it.goBack() } })
        bar.addView(button("›") { live?.let { if (it.canGoForward()) it.goForward() } })
        bar.addView(button("⌂") { goHome() })
        tabButton = button("1") { showTabs() }
        bar.addView(tabButton)
        bar.addView(button("↻") { live?.reload() })

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(dark)
            addView(address, LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(dp(12), dp(8), dp(12), dp(4))
            })
            addView(progress, LinearLayout.LayoutParams(-1, dp(3)))
            addView(pages, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(-1, dp(56)))
        })

        newTab()
    }

    private fun button(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 24f
        gravity = Gravity.CENTER
        setTextColor(accent)
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
    }

    private fun createWebView(owner: Tab): WebView {
        val view = WebView(this)
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.setBackgroundColor(dark)
        view.webViewClient = object : WebViewClient() {
            override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) {
                val home = url.startsWith("about:") || url.startsWith("data:")
                owner.url = if (home) "" else url
                owner.icon = null
                if (home) owner.title = "Home"
                if (v === live) showAddress()
            }

            // Only web links load; other schemes are ignored.
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest) =
                request.url.scheme !in listOf("http", "https")

            // Pages the user opens still load; ads and trackers inside them do not.
            override fun shouldInterceptRequest(
                v: WebView, request: WebResourceRequest
            ): WebResourceResponse? =
                if (!request.isForMainFrame && Core.isBlocked(request.url.toString()))
                    WebResourceResponse("text/plain", "utf-8", "".byteInputStream())
                else null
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
        }
        return view
    }

    private fun newTab() {
        suspendLive()
        tabs.add(Tab())
        open(tabs.lastIndex)
    }

    private fun switchTo(index: Int) {
        if (index == current) return
        suspendLive()
        open(index)
    }

    /** Saves the visible tab's history, then frees its WebView. */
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
        tabButton.text = "▢ ${tabs.size}"
        showAddress()
        showProgress(view.progress)
    }

    private fun closeTab(index: Int) {
        if (index == current) {
            destroyLive()
            tabs.removeAt(index)
            if (tabs.isEmpty()) newTab() else open(minOf(index, tabs.lastIndex))
        } else {
            tabs.removeAt(index)
            if (index < current) current--
            tabButton.text = "▢ ${tabs.size}"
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
            .setAdapter(adapter) { _, i -> switchTo(i) }
            .setPositiveButton("New tab") { _, _ -> newTab() }
            .create()
        dialog.show()
        dialog.listView.setOnItemLongClickListener { _, _, i, _ ->
            dialog.dismiss()
            closeTab(i)
            true
        }
    }

    private fun goHome() {
        live?.loadDataWithBaseURL(null, Core.homePage(), "text/html", "utf-8", null)
    }

    private fun showAddress() {
        address.setText(tab.url)
        address.setCompoundDrawablesWithIntrinsicBounds(drawable(tab.icon), null, null, null)
    }

    private fun showProgress(value: Int) {
        progress.progress = value
        progress.visibility = if (value in 1..99) View.VISIBLE else View.INVISIBLE
    }

    private fun go() {
        live?.loadUrl(Core.resolve(address.text.toString()))
        address.clearFocus()
        getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(address.windowToken, 0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = live
        if (view != null && view.canGoBack()) view.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        destroyLive()
        super.onDestroy()
    }
}
