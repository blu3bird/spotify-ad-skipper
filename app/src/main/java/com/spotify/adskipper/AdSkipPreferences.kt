package com.spotify.adskipper

import android.content.Context

object AdSkipPreferences {
    private const val PREFS_NAME = "ad_skip_prefs"
    private const val KEY_SERVICE_ENABLED = "service_enabled"
    private const val KEY_KEYWORD = "keyword"
    const val DEFAULT_KEYWORD = "Advertisement"

    fun isServiceEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_SERVICE_ENABLED, true)
    }

    fun setServiceEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()
    }

    fun getKeyword(context: Context): String =
        context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_KEYWORD, null)
            ?.takeIf { it.isNotBlank() }
            ?: DEFAULT_KEYWORD

    fun setKeyword(
        context: Context,
        value: String,
    ) {
        context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_KEYWORD, value.trim())
            .apply()
    }
}
