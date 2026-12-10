package com.example.clockcolor

import android.content.Context
import android.content.SharedPreferences

/**
 * App-side access to the existing Xposed-readable preference file.
 * The SharedPreferences contract is delegated so current UI and backup code
 * can migrate without changing preference values or behavior.
 */
class SettingsRepository private constructor(
    private val delegate: SharedPreferences
) : SharedPreferences by delegate {

    companion object {
        @Suppress("DEPRECATION")
        fun open(context: Context): SettingsRepository? = try {
            SettingsRepository(
                context.getSharedPreferences(
                    BuildConfigLike.PREFS,
                    Context.MODE_WORLD_READABLE
                )
            )
        } catch (_: SecurityException) {
            // Preserve the existing behavior when readable preferences are unavailable.
            null
        }
    }
}
