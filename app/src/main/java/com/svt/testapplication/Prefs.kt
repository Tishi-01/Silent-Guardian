package com.svt.testapplication

import android.content.Context
import android.content.Context.MODE_PRIVATE

object Prefs {
    private const val FILE = "sg_prefs"
    private const val K_KEYWORD = "keyword"
    private const val K_PHONE = "phone"
    private const val K_SMS1 = "sms1"
    private const val K_SMS2 = "sms2"
    private const val K_SMS3 = "sms3"
    private const val K_SMS4 = "sms4"
    private const val K_SMS5 = "sms5"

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

    fun getSmsList(ctx: Context): List<String> {
        val sp = ctx.getSharedPreferences(FILE, MODE_PRIVATE)
        return listOf(
            sp.getString(K_SMS1, "") ?: "",
            sp.getString(K_SMS2, "") ?: "",
            sp.getString(K_SMS3, "") ?: "",
            sp.getString(K_SMS4, "") ?: "",
            sp.getString(K_SMS5, "") ?: "",
        )
    }

    fun setSmsList(ctx: Context, values: List<String>) {
        val (s1, s2, s3, s4, s5) = (values + listOf("", "", "", "", "")).take(5)
        ctx.getSharedPreferences(FILE, MODE_PRIVATE).edit()
            .putString(K_SMS1, s1)
            .putString(K_SMS2, s2)
            .putString(K_SMS3, s3)
            .putString(K_SMS4, s4)
            .putString(K_SMS5, s5)
            .apply()
    }
}