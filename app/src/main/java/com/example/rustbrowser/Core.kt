package com.example.rustbrowser

object Core {
    init { System.loadLibrary("browser_core") }

    @JvmStatic external fun resolve(input: String, engine: Int): String
    @JvmStatic external fun isBlocked(url: String): Boolean
    @JvmStatic external fun homePage(dark: Boolean, engine: Int): String
}
