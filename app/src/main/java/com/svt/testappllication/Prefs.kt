package com.svt.testapplication

import android.content.Context
import android.content.Context.MODE_PRIVATE

object Prefs {
    private const val FILE = "sg_prefs"
    private const val K_KEYWORD = "keyword"
    private const val K_PHONE = "phone"

    fun getKeyword(ctx: Context): String? =
        ctx.getSharedPreferences(FILE, MODE_PRIVATE).getString(K_KEYWORD, null)

    fun setKeyword(ctx: Context, value: String) {
        ctx.getSharedPreferences(FILE, MODE_PRIVATE).edit().putString(K_KEYWORD, value).apply()
    }

    fun getPhone(ctx: Context): String? =
        ctx.getSharedPreferences(FILE, MODE_PRIVATE).getString(K_PHONE, null)

    fun setPhone(ctx: Context, value: String) {
        ctx.getSharedPreferences(FILE, MODE_PRIVATE).edit().putString(K_PHONE, value).apply()
    }
}