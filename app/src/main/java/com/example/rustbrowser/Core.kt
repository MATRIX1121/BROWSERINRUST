package com.example.rustbrowser

object Core {
    init { System.loadLibrary("browser_core") }

    @JvmStatic external fun homePage(): String
    @JvmStatic external fun resolve(input: String): String
    @JvmStatic external fun isBlocked(url: String): Boolean
}
