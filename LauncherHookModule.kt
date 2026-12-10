package com.example.clockcolor

import android.view.View
import android.widget.TextView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.WeakHashMap

/**
 * Nothing Launcher hooks.
 * Existing launcher behavior and preference keys are kept unchanged.
 */
class LauncherHookModule : HookModule {
    private val prefs by lazy { XSharedPreferences(BuildConfigLike.PKG, BuildConfigLike.PREFS) }
    private val logOnce = HashSet<String>()

    private fun log(message: String) = XposedBridge.log("ClockColor: $message")

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.nothing.launcher") return
        hookLauncher(lpparam.classLoader)
    }

    // Лаунчер: скрываем подписи под иконками
    private fun hookLauncher(cl: ClassLoader) {
        val icon = XposedHelpers.findClassIfExists("com.android.launcher3.BubbleTextView", cl)
        if (icon == null) {
            log("BubbleTextView not found")
            return
        }
        XposedHelpers.findAndHookMethod(icon, "setText",
            CharSequence::class.java, TextView.BufferType::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(p: MethodHookParam) {
                    prefs.reload()
                    val display = XposedHelpers.callMethod(p.thisObject, "getIconDisplay") as Int
                    if (logOnce.add("L:$display")) log("label display=$display")

                    // 1 = список приложений в стандартном Launcher3
                    val key = if (display == 1) "hideDrawerLabels" else "hideHomeLabels"
                    if (prefs.getBoolean(key, false)) p.args[0] = ""
                }
            })
        hookIconSize(cl, icon)
        hookSearchBar(cl)
        hookGrid(cl)
        log("launcher hooks installed")
    }

    // Количество колонок в списке приложений: подменяем поле сетки перед initGrid.
    // Если лаунчер из-за нового значения падает (адаптивные спецификации), возвращаем стандартное.
    private val gridOriginals = WeakHashMap<Any, Int>()
    private var gridDisabled = false

    private fun hookGrid(cl: ClassLoader) {
        val idp = XposedHelpers.findClassIfExists("com.android.launcher3.InvariantDeviceProfile", cl)
        if (idp == null) {
            log("InvariantDeviceProfile not found")
            return
        }
        val hook = object : XC_MethodHook() {
            override fun beforeHookedMethod(p: MethodHookParam) {
                if (gridDisabled) return
                runCatching {
                    prefs.reload()
                    val option = p.args.getOrNull(2) ?: return
                    val grid = XposedHelpers.getObjectField(option, "grid") ?: return
                    val orig = gridOriginals.getOrPut(grid) { XposedHelpers.getIntField(grid, "numAllAppsColumns") }
                    val want = prefs.getInt("drawerColumns", 0)
                    val value = if (want in 3..7) want else orig
                    XposedHelpers.setIntField(grid, "numAllAppsColumns", value)
                    p.setObjectExtra("grid", grid)
                    if (value != orig && logOnce.add("G:$value")) log("drawer columns $orig -> $value")
                }.onFailure { log("grid hook failed: $it") }
            }

            override fun afterHookedMethod(p: MethodHookParam) {
                if (p.throwable == null) return
                val grid = p.getObjectExtra("grid") ?: return
                val orig = gridOriginals[grid] ?: return
                // Ошибка в initGrid: возвращаем стандартные колонки, выключаем функцию до перезапуска лаунчера
                log("initGrid failed with custom columns, reverting: ${p.throwable}")
                gridDisabled = true
                XposedHelpers.setIntField(grid, "numAllAppsColumns", orig)
                runCatching {
                    p.result = XposedBridge.invokeOriginalMethod(p.method, p.thisObject, p.args)
                    p.throwable = null
                }.onFailure { log("revert failed: $it") }
            }
        }
        XposedBridge.hookAllMethods(idp, "initGrid", hook)
    }

    // Скрываем строку поиска на рабочем столе (в доке) и в списке приложений
    private fun hookSearchBar(cl: ClassLoader) {
        val home = object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                prefs.reload()
                if (!prefs.getBoolean("hideHomeSearch", false)) return
                (XposedHelpers.getObjectField(p.thisObject, "mQsb") as? View)?.visibility = View.GONE
            }
        }
        val hotseat = XposedHelpers.findClassIfExists("com.android.launcher3.Hotseat", cl)
        if (hotseat == null) log("Hotseat not found")
        else {
            XposedBridge.hookAllMethods(hotseat, "setInsets", home)
            XposedBridge.hookAllMethods(hotseat, "updateQsbWidget", home)
        }

        val drawer = object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                prefs.reload()
                if (prefs.getBoolean("hideDrawerSearch", false)) (p.thisObject as View).visibility = View.GONE
            }
        }
        val search = XposedHelpers.findClassIfExists(
            "com.nothing.launcher.allapps.search.NTAppsSearchContainerLayout", cl)
        if (search == null) log("drawer search not found")
        else {
            XposedBridge.hookAllMethods(search, "onFinishInflate", drawer)
            XposedBridge.hookAllMethods(search, "setInsets", drawer)
        }
    }

    // Размер иконок: масштабируем mIconSize там, где лаунчер его задаёт
    private fun hookIconSize(cl: ClassLoader, icon: Class<*>) {
        val scale = object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                prefs.reload()
                // 1 = список приложений, 0 = рабочий стол и док, 2 = внутри папки
                val key = when (XposedHelpers.getIntField(p.thisObject, "mDisplay")) {
                    0, 2 -> "homeIconScale"
                    1 -> "drawerIconScale"
                    else -> return
                }
                val percent = prefs.getInt(key, 100).coerceIn(50, 130)
                if (percent == 100) return
                val size = XposedHelpers.getIntField(p.thisObject, "mIconSize")
                XposedHelpers.setIntField(p.thisObject, "mIconSize", size * percent / 100)
            }
        }

        runCatching {
            XposedHelpers.findAndHookConstructor(icon,
                android.content.Context::class.java, android.util.AttributeSet::class.java,
                Int::class.javaPrimitiveType, scale)
        }.onFailure { log("icon size: constructor hook failed: $it") }

        // Лаунчер Nothing потом может задать размер заново
        val nt = XposedHelpers.findClassIfExists("com.nothing.launcher.views.NTBubbleTextView", cl)
            ?: return log("NTBubbleTextView not found")
        XposedBridge.hookAllMethods(nt, "updateIconSizeAndPadding", scale)
        XposedBridge.hookAllMethods(nt, "setIconSize", scale)
    }

}
