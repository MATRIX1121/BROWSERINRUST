package com.example.rustbrowser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Page(val title: String, val url: String)

/** Settings, bookmarks, history and open tabs, kept on the device. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("browser", Context.MODE_PRIVATE)

    fun flag(key: String, default: Boolean) = prefs.getBoolean(key, default)
    fun setFlag(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    fun number(key: String, default: Int) = prefs.getInt(key, default)
    fun setNumber(key: String, value: Int) = prefs.edit().putInt(key, value).apply()

    var allowedSites: Set<String>
        get() = prefs.getStringSet("allowed", emptySet())!!.toSet()
        set(value) = prefs.edit().putStringSet("allowed", value).apply()

    fun pages(key: String): List<Page> {
        val array = JSONArray(prefs.getString(key, "[]"))
        return (0 until array.length()).map {
            val item = array.getJSONObject(it)
            Page(item.optString("t"), item.optString("u"))
        }
    }

    fun setPages(key: String, pages: List<Page>) {
        val array = JSONArray()
        pages.forEach { array.put(JSONObject().put("t", it.title).put("u", it.url)) }
        prefs.edit().putString(key, array.toString()).apply()
    }

    fun addHistory(page: Page) {
        val list = pages("history").filter { it.url != page.url }
        setPages("history", (listOf(page) + list).take(200))
    }
}
