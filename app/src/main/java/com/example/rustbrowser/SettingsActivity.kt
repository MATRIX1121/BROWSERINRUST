package com.example.rustbrowser

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File

class SettingsActivity : Activity() {
    private lateinit var store: Store
    private lateinit var list: LinearLayout
    private val engines = arrayOf("Google", "DuckDuckGo", "Bing", "Brave")
    private val sizes = intArrayOf(85, 100, 115, 130, 150)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        store = Store(this)
        setTheme(
            if (store.flag("dark", false)) android.R.style.Theme_Material
            else android.R.style.Theme_Material_Light
        )
        super.onCreate(savedInstanceState)
        title = "Settings"
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            clipToPadding = false
            addView(list)
        })
        build()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return
        if (requestCode != 1 || resultCode != RESULT_OK) return
        // A private copy keeps working if the original picture is moved.
        val saved = runCatching {
            val temp = File(filesDir, "background.new")
            contentResolver.openInputStream(uri)!!.use { input -> temp.outputStream().use { input.copyTo(it) } }
            check(temp.renameTo(File(filesDir, "background")))
        }.isSuccess
        if (saved) store.setNumber("bg", store.number("bg", 0) + 1)
        toast(if (saved) "Background set" else "Could not read that picture")
    }

    private fun build() {
        list.removeAllViews()
        heading("Search")
        choice("Search engine", engines, store.number("engine", 0)) { store.setNumber("engine", it) }

        heading("Privacy and security")
        toggle("Ad blocker", "ads", true)
        toggle("Block third-party cookies", "block3p", true)
        toggle("Save browsing history", "history_on", true)
        row("Allow ads again on all blocked sites") {
            store.allowedSites = emptySet()
            toast("Exceptions cleared")
        }
        row("Clear browsing data") { confirmClear() }

        heading("Appearance")
        toggle("Dark theme", "dark", false) { recreate() }
        val size = store.number("zoom", 100)
        choice("Text size", sizes.map { "$it%" }.toTypedArray(), sizes.indexOf(size).coerceAtLeast(0)) {
            store.setNumber("zoom", sizes[it])
        }

        row("Choose home background picture") {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
            startActivityForResult(pick, 1)
        }
        row("Use the built-in background") {
            File(filesDir, "background").delete()
            store.setNumber("bg", store.number("bg", 0) + 1)
            toast("Background reset")
        }

        heading("Pages")
        toggle("JavaScript", "js", true)
        toggle("Load images", "images", true)
        toggle("Open desktop sites", "desktop", false)
        toggle("Reopen tabs on start", "restore", true)

        heading("General")
        row("Set as default browser") {
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        }
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        row("Version $version") {}
    }

    private fun heading(text: String) = list.addView(TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(0xFF1A73E8.toInt())
        setPadding(dp(20), dp(22), dp(20), dp(6))
    })

    private fun row(text: String, action: () -> Unit) = list.addView(TextView(this).apply {
        this.text = text
        textSize = 16f
        setPadding(dp(20), dp(15), dp(20), dp(15))
        setOnClickListener { action() }
    })

    private fun toggle(text: String, key: String, default: Boolean, after: () -> Unit = {}) =
        list.addView(Switch(this).apply {
            this.text = text
            textSize = 16f
            setPadding(dp(20), dp(13), dp(20), dp(13))
            isChecked = store.flag(key, default)
            setOnCheckedChangeListener { _, on ->
                store.setFlag(key, on)
                after()
            }
        })

    private fun choice(text: String, options: Array<String>, selected: Int, save: (Int) -> Unit) =
        row("$text: ${options[selected]}") {
            AlertDialog.Builder(this)
                .setTitle(text)
                .setSingleChoiceItems(options, selected) { dialog, i ->
                    save(i)
                    dialog.dismiss()
                    build()
                }
                .show()
        }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setMessage("Delete history, cookies, cache and site data?")
            .setPositiveButton("Delete") { _, _ ->
                store.setPages("history", emptyList())
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                WebView(this).apply { clearCache(true); destroy() }
                toast("Browsing data deleted")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
