package com.example.clockcolor

import android.content.Context
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject

/**
 * Xposed-side read-only view of the module configuration.
 *
 * The module app keeps its preferences private. A small ContentProvider returns
 * a JSON snapshot, avoiding XSharedPreferences and world-readable preference files.
 */
class XposedSettingsRepository {

    @Volatile
    private var values: Map<String, Any> = emptyMap()

    @Volatile
    private var lastReloadSucceeded = false

    fun reload() {
        val app = currentApplication() ?: run {
            lastReloadSucceeded = false
            return
        }

        try {
            val uri = Uri.parse("content://${BuildConfigLike.PKG}.config")
            val result: Bundle = app.contentResolver.call(
                uri,
                ConfigProvider.METHOD_GET_ALL,
                null,
                null
            ) ?: run {
                lastReloadSucceeded = false
                return
            }

            val jsonText = result.getString(ConfigProvider.RESULT_JSON)
                ?: throw IllegalStateException("ConfigProvider returned no configuration")
            val json = JSONObject(jsonText)
            val fresh = HashMap<String, Any>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = json.get(key)
                when (value) {
                    is Boolean, is Int, is Long, is String -> fresh[key] = value
                    is Double -> fresh[key] = value.toFloat()
                }
            }

            values = fresh
            lastReloadSucceeded = true
        } catch (_: Throwable) {
            // Keep the last known good snapshot if the provider is temporarily unavailable.
            lastReloadSucceeded = false
        }
    }

    fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        (values[key] as? Boolean) ?: defaultValue

    fun getInt(key: String, defaultValue: Int): Int =
        (values[key] as? Number)?.toInt() ?: defaultValue

    fun getLong(key: String, defaultValue: Long): Long =
        (values[key] as? Number)?.toLong() ?: defaultValue

    fun getFloat(key: String, defaultValue: Float): Float =
        (values[key] as? Number)?.toFloat() ?: defaultValue

    fun getString(key: String, defaultValue: String?): String? =
        (values[key] as? String) ?: defaultValue

    fun contains(key: String): Boolean = values.containsKey(key)

    fun isAvailable(): Boolean = lastReloadSucceeded

    /** Obtain the host process Application without requiring AndroidAppHelper at compile time. */
    private fun currentApplication(): Context? = try {
        val activityThread = Class.forName("android.app.ActivityThread")
        activityThread.getMethod("currentApplication").invoke(null) as? Context
    } catch (_: Throwable) {
        null
    }
}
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
