package com.example.clockcolor

import android.net.Uri
import de.robv.android.xposed.AndroidAppHelper

/**
 * Xposed-side read-only view of the module configuration.
 *
 * The module app owns a private SharedPreferences file; this class refreshes
 * a snapshot through ConfigProvider instead of relying on world-readable XML
 * files or XSharedPreferences.
 */
class XposedSettingsRepository {

    @Volatile
    private var values: Map<String, Any> = emptyMap()

    @Volatile
    private var lastReloadSucceeded = false

    fun reload() {
        val app = AndroidAppHelper.currentApplication() ?: return
        runCatching {
            val uri = Uri.parse("content://${BuildConfigLike.PKG}.config")
            val bundle = app.contentResolver.call(
                uri,
                ConfigProvider.METHOD_GET_ALL,
                null,
                null
            ) ?: return
            val fresh = HashMap<String, Any>(bundle.keySet().size)
            for (key in bundle.keySet()) {
                val value = bundle.get(key) ?: continue
                when (value) {
                    is Boolean, is Int, is Long, is Float, is String -> fresh[key] = value
                }
            }
            values = fresh
            lastReloadSucceeded = true
        }.onFailure {
            // Keep the last known good snapshot if the provider is temporarily unavailable.
            lastReloadSucceeded = false
        }
    }

    fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        (values[key] as? Boolean) ?: defaultValue

    fun getInt(key: String, defaultValue: Int): Int =
        (values[key] as? Int) ?: defaultValue

    fun getString(key: String, defaultValue: String?): String? =
        (values[key] as? String) ?: defaultValue

    fun isAvailable(): Boolean = lastReloadSucceeded
}
