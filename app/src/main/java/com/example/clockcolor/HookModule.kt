
    
  
package com.example.clockcolor

import de.robv.android.xposed.callbacks.XC_LoadPackage

/** Contract for an independently registered Xposed feature module. */
interface HookModule {
    fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam)
}

