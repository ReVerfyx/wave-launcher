package com.reverfyx.wave.data

import android.content.Context
import com.reverfyx.wave.core.Account
import com.reverfyx.wave.core.Settings

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("wave", Context.MODE_PRIVATE)

    fun settings(): Settings? = prefs.getString("settings", null)?.let {
        runCatching { Settings.parse(it) }.getOrNull()
    }

    fun saveSettings(value: Settings) {
        prefs.edit().putString("settings", value.toJson()).apply()
    }

    fun accounts(): List<Account> = Account.fromJsonArray(prefs.getString("accounts", null))

    fun saveAccounts(value: List<Account>) {
        val json = value.joinToString(prefix = "[", postfix = "]") { it.toJson() }
        prefs.edit().putString("accounts", json).apply()
    }

    fun selectedVersion(): String = prefs.getString("version", "").orEmpty()

    fun selectVersion(id: String) {
        prefs.edit().putString("version", id).apply()
    }

    fun selectedAccount(): String = prefs.getString("account", "").orEmpty()

    fun selectAccount(name: String) {
        prefs.edit().putString("account", name).apply()
    }

    fun logPath(): String = prefs.getString("log", "").orEmpty()

    fun cfKey(): String = prefs.getString("cf_key", "").orEmpty()

    fun saveCfKey(value: String) {
        prefs.edit().putString("cf_key", value.trim()).apply()
    }
}
