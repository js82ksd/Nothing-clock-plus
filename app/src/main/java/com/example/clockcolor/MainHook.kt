package com.example.clockcolor

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage

/** Xposed entry point. Feature-specific hooks are delegated to separate modules. */
class MainHook : IXposedHookLoadPackage {
    // No lazy delegate: keep the collection type explicit for Kotlin's type inference.
    private val modules: List<HookModule> = listOf(
        ClockHook(),
        LauncherHookModule()
    )

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui" &&
            lpparam.packageName != "com.nothing.launcher") return

        modules.forEach { module ->
            try {
                module.handleLoadPackage(lpparam)
            } catch (t: Throwable) {
                XposedBridge.log("ClockColor: ${module.javaClass.simpleName} failed: $t")
                XposedBridge.log(t)
            }
        }
    }
}
