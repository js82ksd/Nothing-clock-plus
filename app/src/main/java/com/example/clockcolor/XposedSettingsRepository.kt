package com.example.clockcolor

import android.content.SharedPreferences
import de.robv.android.xposed.XSharedPreferences

/** Xposed-side reader for the same preference file written by SettingsRepository. */
class XposedSettingsRepository private constructor(
    private val delegate: XSharedPreferences
) : SharedPreferences by delegate {

    constructor() : this(
        XSharedPreferences(BuildConfigLike.PKG, BuildConfigLike.PREFS)
    )

    fun reload() = delegate.reload()
}
