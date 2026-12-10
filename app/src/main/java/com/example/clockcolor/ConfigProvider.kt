package com.example.clockcolor

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.util.Log

/**
 * Read-only bridge for the Xposed processes.
 *
 * SharedPreferences remain private to the module app. Only the system UI,
 * Nothing Launcher and Android Settings processes can request a snapshot.
 */
class ConfigProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method != METHOD_GET_ALL) return super.call(method, arg, extras)

        val ctx = context ?: return null
        if (!isAllowedCaller()) {
            Log.w(TAG, "Blocked config request from uid=${Binder.getCallingUid()}")
            return null
        }

        val snapshot = ctx.getSharedPreferences(BuildConfigLike.PREFS, 0).all
        val result = Bundle()
        for ((key, value) in snapshot) {
            when (value) {
                is Boolean -> result.putBoolean(key, value)
                is Int -> result.putInt(key, value)
                is Long -> result.putLong(key, value)
                is Float -> result.putFloat(key, value)
                is String -> result.putString(key, value)
                // String sets are not currently used by Nothing OS++ settings.
            }
        }
        return result
    }

    private fun isAllowedCaller(): Boolean {
        val ctx = context ?: return false
        val packages = ctx.packageManager.getPackagesForUid(Binder.getCallingUid())
            ?: return false
        return packages.any { it in ALLOWED_PACKAGES }
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri, values: ContentValues?, selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        const val METHOD_GET_ALL = "get_all"
        private const val TAG = "NothingOS++Config"
        private val ALLOWED_PACKAGES = setOf(
            BuildConfigLike.PKG,
            "com.android.systemui",
            "com.nothing.launcher",
            "com.android.settings"
        )
    }
}
