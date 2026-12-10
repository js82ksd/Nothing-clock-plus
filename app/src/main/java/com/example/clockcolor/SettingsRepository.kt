package com.example.clockcolor

import android.content.Context
import android.content.SharedPreferences

/**
 * App-side access to the private configuration file.
 * Cross-process readers use ConfigProvider; no filesystem permission tricks.
 */
class SettingsRepository private constructor(
    private val delegate: SharedPreferences
) : SharedPreferences by delegate {

    companion object {
        fun open(context: Context): SettingsRepository = SettingsRepository(
            context.getSharedPreferences(BuildConfigLike.PREFS, Context.MODE_PRIVATE)
        )
    }
}
