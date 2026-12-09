package com.example.clockcolor
 
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Modifier
import java.util.Calendar
import java.util.WeakHashMap
 
/** Все настройки модуля, читаются из XSharedPreferences. */
private class Cfg(
    val color: Int = 0,
    val gradient: Boolean = false,
    val color2: Int = 0,
    val gradDir: Int = 2,        // 0 = горизонтально, 1 = вертикально, 2 = по диагонали
    val outline: Boolean = false,
    val outlineW: Int = 2,       // dp
    val glow: Boolean = false,
    val glowR: Int = 12,         // dp
    val opacity: Int = 100,      // 5..100
    val font: String = "default",
    val style: String = "default", // "default" = штатные часы, иначе id своего стиля
    val aod: Boolean = false       // рисовать свой стиль и на всегда включённом экране
)
 
/** Исходные параметры Paint, чтобы вернуть их при отключении эффектов. */
private class Saved(p: Paint) {
    val shader: Shader? = p.shader
    val style: Paint.Style = p.style
    val strokeWidth: Float = p.strokeWidth
    val typeface: Typeface? = p.typeface
    val shR: Float = p.shadowLayerRadius
    val shDx: Float = p.shadowLayerDx
    val shDy: Float = p.shadowLayerDy
    val shColor: Int = p.shadowLayerColor
    var shaderSet = false
    var styleSet = false
    var shadowSet = false
    var fontSet = false
}
 
class ClockHook : IXposedHookLoadPackage {
 
    private val prefs by lazy { XSharedPreferences(BuildConfigLike.PKG, BuildConfigLike.PREFS) }
    private val hooked = HashSet<String>()
    private val dumped = HashSet<String>()
    private val logOnce = HashSet<String>()
    private val originalFilters = WeakHashMap<Paint, ColorFilter?>()
    private val savedPaints = WeakHashMap<Paint, Saved>()
    private val paintCache = WeakHashMap<View, Pair<Long, List<Paint>>>()
    private val faces = HashMap<String, Typeface>()
 
    private var cfg = Cfg()
    private var cached = 0
    private var cachedAt = 0L
    private var activePaints: List<Paint> = emptyList()
    private var activeName = ""
    private var depth = 0
    private var ownFilter: ColorFilter? = null
    private var ownFilterColor = 0
    private var settingOwn = false
    private var gradKey = ""
    private var gradShader: Shader? = null
    private var styleFailures = 0
    private val drawClockClasses = HashSet<String>()
 
    private fun log(s: String) = XposedBridge.log("ClockColor: $s")
 
    // Настройки, перечитываем не чаще раза в секунду. Возвращает цвет (0 = модуль выключен)
    private fun color(): Int {
        val now = System.currentTimeMillis()
        if (now - cachedAt > 1000) {
            cachedAt = now
            prefs.reload()
            if (prefs.getBoolean("enabled", false)) {
                val c = prefs.getInt("color", 0)
                cfg = Cfg(
                    color = c,
                    gradient = prefs.getBoolean("gradient", false),
                    color2 = prefs.getInt("color2", c),
                    gradDir = prefs.getInt("gradDir", 2),
                    outline = prefs.getBoolean("outline", false),
                    outlineW = prefs.getInt("outlineW", 2).coerceIn(1, 12),
                    glow = prefs.getBoolean("glow", false),
                    glowR = prefs.getInt("glowR", 12).coerceIn(1, 60),
                    opacity = prefs.getInt("opacity", 100).coerceIn(5, 100),
                    font = prefs.getString("font", "default") ?: "default",
                    style = prefs.getString("style", "default") ?: "default",
                    aod = prefs.getBoolean("aod", false)
                )
                cached = c
            } else {
                cfg = Cfg()
                cached = 0
            }
        }
        return cached
    }
 
    private fun filterFor(c: Int): ColorFilter {
        val f = ownFilter
        if (f != null && ownFilterColor == c) return f
        val n = PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN)
        ownFilter = n
        ownFilterColor = c
        return n
    }
 
    private fun gradientFor(g: Cfg, w: Int, h: Int): Shader {
        val key = "${g.color}|${g.color2}|${g.gradDir}|$w|$h"
        val s = gradShader
        if (s != null && key == gradKey) return s
        val x1 = if (g.gradDir == 1) 0f else w.toFloat()
        val y1 = if (g.gradDir == 0) 0f else h.toFloat()
        val n = LinearGradient(0f, 0f, x1, y1, g.color, g.color2, Shader.TileMode.CLAMP)
        gradShader = n
        gradKey = key
        return n
    }
 
    // null = оставить шрифт часов как есть
    private fun typefaceFor(key: String): Typeface? {
        if (key == "default") return null
        faces[key]?.let { return it }
        val t: Typeface = when (key) {
            "thin" -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
            "light" -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            "mono" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
            else -> return null
        }
        faces[key] = t
        return t
    }
 
    // Часы это view с "clock" в имени класса или внутри такого view
    private fun isClockish(v: View): Boolean {
        var cur: Any? = v
        var i = 0
        while (cur is View && i < 8) {
            if (cur.javaClass.name.contains("clock", ignoreCase = true)) return true
            cur = cur.parent
            i++
        }
        return false
    }
 
    // Все Paint из полей view (включая массивы и списки)
    private fun paintsOf(v: View): List<Paint> {
        val out = ArrayList<Paint>()
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            for (f in cls.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                runCatching {
                    f.isAccessible = true
                    when (val o = f.get(v)) {
                        is Paint -> out.add(o)
                        is Array<*> -> o.forEach { if (it is Paint) out.add(it) }
                        is Collection<*> -> o.forEach { if (it is Paint) out.add(it) }
                        else -> Unit
                    }
                }
            }
            k = cls.superclass
        }
        return out
    }
 
    private fun paintsCached(v: View): List<Paint> {
        val now = System.currentTimeMillis()
        val e = paintCache[v]
        if (e != null && now - e.first < 2000) return e.second
        val l = paintsOf(v)
        paintCache[v] = Pair(now, l)
        return l
    }
 
    // c != 0: ставим цветовой фильтр; c == 0: возвращаем оригинал
    private fun applyFilters(ps: List<Paint>, c: Int) {
        settingOwn = true
        try {
            for (p in ps) {
                if (c != 0) {
                    if (!originalFilters.containsKey(p)) originalFilters[p] = p.getColorFilter()
                    p.setColorFilter(filterFor(c))
                } else if (originalFilters.containsKey(p)) {
                    p.setColorFilter(originalFilters.remove(p))
                }
            }
        } finally {
            settingOwn = false
        }
    }
 
    private fun restoreShadow(p: Paint, s: Saved) {
        if (s.shR > 0f) p.setShadowLayer(s.shR, s.shDx, s.shDy, s.shColor) else p.clearShadowLayer()
    }
 
    // Градиент, контур, свечение, шрифт. Каждый эффект включается и выключается независимо
    private fun applyEffects(ps: List<Paint>, v: View) {
        val g = cfg
        val density = v.resources.displayMetrics.density
        settingOwn = true
        try {
            for (p in ps) {
                val s = savedPaints.getOrPut(p) { Saved(p) }
 
                if (g.gradient && v.width > 0 && v.height > 0) {
                    p.shader = gradientFor(g, v.width, v.height)
                    s.shaderSet = true
                } else if (s.shaderSet) {
                    p.shader = s.shader
                    s.shaderSet = false
                }
 
                if (g.outline) {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = g.outlineW * density
                    s.styleSet = true
                } else if (s.styleSet) {
                    p.style = s.style
                    p.strokeWidth = s.strokeWidth
                    s.styleSet = false
                }
 
                if (g.glow) {
                    p.setShadowLayer(g.glowR * density, 0f, 0f, g.color)
                    s.shadowSet = true
                } else if (s.shadowSet) {
                    restoreShadow(p, s)
                    s.shadowSet = false
                }
 
                val tf = typefaceFor(g.font)
                if (tf != null) {
                    p.typeface = tf
                    s.fontSet = true
                } else if (s.fontSet) {
                    p.typeface = s.typeface
                    s.fontSet = false
                }
 
                if (g.opacity < 100) p.alpha = 255 * g.opacity / 100
            }
        } finally {
            settingOwn = false
        }
    }
 
    // Модуль выключен: возвращаем всё, что меняли
    private fun restoreEffects(ps: List<Paint>) {
        settingOwn = true
        try {
            for (p in ps) {
                val s = savedPaints[p] ?: continue
                if (s.shaderSet) { p.shader = s.shader; s.shaderSet = false }
                if (s.styleSet) { p.style = s.style; p.strokeWidth = s.strokeWidth; s.styleSet = false }
                if (s.shadowSet) { restoreShadow(p, s); s.shadowSet = false }
                if (s.fontSet) { p.typeface = s.typeface; s.fontSet = false }
            }
        } finally {
            settingOwn = false
        }
    }
 
    private fun applyPaints(v: View, c: Int) {
        val ps = paintsCached(v)
        val customView = v !is TextView
        if (c != 0) {
            ps.forEach { it.color = c }
            // Эффекты только для нарисованных часов, обычный TextView (статус-бар) не трогаем
            if (customView) applyEffects(ps, v)
        }
        // Цветовой фильтр SRC_IN перекрасил бы градиент в один цвет, поэтому при градиенте его снимаем
        applyFilters(ps, if (customView && cfg.gradient) 0 else c)
    }
 
    private fun recolorAll(v: View, c: Int) {
        if (v is TextView) v.setTextColor(c)
        applyPaints(v, c)
        if (v is ViewGroup) for (i in 0 until v.childCount) recolorAll(v.getChildAt(i), c)
    }
 
    // Структура класса в лог, один раз на класс
    private fun dump(v: View) {
        val name = v.javaClass.name
        if (!dumped.add(name)) return
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            if (!cls.name.startsWith("android.") && !cls.name.endsWith(".NTClockView")) {
                val fields = cls.declaredFields.filter { !Modifier.isStatic(it.modifiers) }
                    .joinToString(", ") { "${it.name}:${it.type.simpleName}" }
                log("DUMP class=${cls.name}")
                fields.chunked(1500).forEach { log("DUMP fields: $it") }
            }
            k = cls.superclass
        }
        if (v is ViewGroup) {
            val kids = (0 until v.childCount).joinToString(", ") { v.getChildAt(it).javaClass.name }
            log("DUMP children(${v.childCount}) of $name: $kids")
        }
    }
 
    // Есть ли у класса view метод drawClock(Canvas): тогда onDraw не трогаем, свой стиль рисуем в drawClock
    private fun hasDrawClockCanvas(v: View): Boolean {
        var k: Class<*>? = v.javaClass
        while (k != null && k != Any::class.java) {
            if (drawClockClasses.contains(k.name)) return true
            k = k.superclass
        }
        return false
    }
 
    // Режим "всегда включённый экран" (AOD): по умолчанию там остаётся штатная отрисовка
    private fun isDozing(v: View): Boolean = try {
        XposedHelpers.getBooleanField(v, "curDozeState")
    } catch (t: Throwable) {
        false
    }
 
    // Свой стиль часов: рисуем сами на Canvas и пропускаем оригинальный метод.
    // При любой ошибке откатываемся на штатные часы, после трёх ошибок отключаемся до перезапуска SystemUI.
    private val styleHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            if (v is TextView || styleFailures >= 3) return
            if (!v.javaClass.name.contains("ClockView", ignoreCase = true)) return
            if (color() == 0) return
            val g = cfg
            val style = ClockStyles.byId(g.style) ?: return
            if (p.method.name == "onDraw" && hasDrawClockCanvas(v)) return
            val canvas = p.args.firstOrNull { it is Canvas } as? Canvas ?: return
            if (v.width <= 0 || v.height <= 0) return
            val dozing = isDozing(v)
            if (dozing && !g.aod) return
            try {
                val d = v.resources.displayMetrics.density
                val look = Look(
                    color = g.color,
                    color2 = g.color2,
                    gradient = g.gradient,
                    gradDir = g.gradDir,
                    outline = g.outline,
                    outlineWidthPx = g.outlineW * d,
                    glow = g.glow && !dozing, // на AOD без свечения: дешевле для батареи
                    glowRadiusPx = g.glowR * d,
                    opacity = g.opacity
                )
                val (hh, mm) = ClockStyles.timeParts(Calendar.getInstance(), DateFormat.is24HourFormat(v.context))
                canvas.save()
                try {
                    style.draw(canvas, v.width, v.height, hh, mm, look)
                } finally {
                    canvas.restore()
                }
                p.result = null
                if (logOnce.add("S:${v.javaClass.name}")) log("custom style ${style.id} drawn in ${v.javaClass.name}")
            } catch (t: Throwable) {
                styleFailures++
                log("custom style failed ($styleFailures): $t")
            }
        }
    }
 
    // Вокруг drawClock/onDraw: красим Paint и помечаем их как "активные"
    private val drawHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            val c = color()
            if (c == 0) {
                if (originalFilters.isNotEmpty() || savedPaints.isNotEmpty()) {
                    val ps = paintsCached(v)
                    applyFilters(ps, 0)
                    restoreEffects(ps)
                }
                return
            }
            applyPaints(v, c)
            if (depth == 0) {
                activePaints = paintsCached(v)
                activeName = v.javaClass.name
                if (logOnce.add("D:$activeName")) log("draw hook active in $activeName, paints=${activePaints.size}")
            }
            depth++
            p.setObjectExtra("on", true)
        }
 
        override fun afterHookedMethod(p: MethodHookParam) {
            if (p.getObjectExtra("on") == true) {
                depth--
                if (depth <= 0) {
                    depth = 0
                    activePaints = emptyList()
                }
            }
        }
    }
 
    // После refreshColor/onThemeChanged часы выставляют свой цвет, красим обратно
    private val afterColorHook = object : XC_MethodHook() {
        override fun afterHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            paintCache.remove(v)
            val c = color()
            if (c != 0) {
                recolorAll(v, c)
                v.invalidate()
            }
        }
    }
 
    private val textHook = object : XC_MethodHook() {
        override fun afterHookedMethod(p: MethodHookParam) {
            val c = color()
            if (c != 0) (p.thisObject as? TextView)?.setTextColor(c)
        }
    }
 
    private fun hookClockView(v: View) {
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            if (!cls.name.startsWith("android.") && hooked.add(cls.name)) {
                for (m in cls.declaredMethods) {
                    if (Modifier.isAbstract(m.modifiers)) continue
                    when (m.name) {
                        "onDraw", "drawClock", "dispatchDraw" -> runCatching {
                            if (m.name == "drawClock" && m.parameterTypes.any { it == Canvas::class.java }) {
                                drawClockClasses.add(cls.name)
                            }
                            if (m.name != "dispatchDraw") XposedBridge.hookMethod(m, styleHook)
                            XposedBridge.hookMethod(m, drawHook)
                            log("hooked ${cls.simpleName}.${m.name}")
                        }
                        "refreshColor", "onThemeChanged", "refreshUI", "refreshInfo" -> runCatching {
                            XposedBridge.hookMethod(m, afterColorHook)
                            log("hooked ${cls.simpleName}.${m.name}")
                        }
                        else -> Unit
                    }
                }
            }
            k = cls.superclass
        }
    }
 
    private fun hookTextClock(v: TextView) {
        val cls = v.javaClass
        if (!hooked.add("T:" + cls.name)) return
        runCatching { XposedBridge.hookAllMethods(cls, "onDarkChanged", textHook) }
        runCatching { XposedBridge.hookAllMethods(cls, "onColorsChanged", textHook) }
    }
 
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return
        log("loaded in SystemUI")
 
        // Paint.setColor: пока идёт отрисовка часов, подменяем цвет (альфа сохраняется и масштабируется прозрачностью)
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setColor", Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        val c = cached
                        if (c == 0) return
                        val orig = p.args[0] as Int
                        val alpha = ((orig ushr 24) * cfg.opacity) / 100
                        p.args[0] = (alpha shl 24) or (c and 0x00FFFFFF)
                        if (logOnce.add("C:$activeName")) log("intercepted Paint.setColor in $activeName")
                    }
                }
            )
        }
 
        // Paint.setColorFilter: если часы сами ставят фильтр, подменяем на наш (кроме режима градиента)
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setColorFilter", ColorFilter::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        if (settingOwn) return
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        val c = cached
                        if (c == 0) return
                        if (cfg.gradient) return
                        p.args[0] = filterFor(c)
                        if (logOnce.add("F:$activeName")) log("intercepted Paint.setColorFilter in $activeName")
                    }
                }
            )
        }
 
        // Paint.setTypeface: если часы сами меняют шрифт во время отрисовки, подставляем выбранный
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setTypeface", Typeface::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        if (settingOwn) return
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        if (cached == 0) return
                        val tf = typefaceFor(cfg.font) ?: return
                        p.args[0] = tf
                        if (logOnce.add("T:$activeName")) log("intercepted Paint.setTypeface in $activeName")
                    }
                }
            )
        }
 
        XposedBridge.hookAllMethods(View::class.java, "dispatchAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val v = p.thisObject as View
                if (!isClockish(v)) return
                val name = v.javaClass.name
                if (name.startsWith("android.")) return
                val c = color()
                log("clock view $name color=$c isTextView=${v is TextView}")
                dump(v)
                if (v is TextView) hookTextClock(v) else hookClockView(v)
                if (c != 0) {
                    recolorAll(v, c)
                    v.invalidate()
                }
            }
        })
    }
}
 package com.example.clockcolor
 
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Modifier
import java.util.Calendar
import java.util.WeakHashMap
 
/** Все настройки модуля, читаются из XSharedPreferences. */
private class Cfg(
    val color: Int = 0,
    val gradient: Boolean = false,
    val color2: Int = 0,
    val gradDir: Int = 2,        // 0 = горизонтально, 1 = вертикально, 2 = по диагонали
    val outline: Boolean = false,
    val outlineW: Int = 2,       // dp
    val glow: Boolean = false,
    val glowR: Int = 12,         // dp
    val opacity: Int = 100,      // 5..100
    val font: String = "default",
    val style: String = "default", // "default" = штатные часы, иначе id своего стиля
    val aod: Boolean = false       // рисовать свой стиль и на всегда включённом экране
)
 
/** Исходные параметры Paint, чтобы вернуть их при отключении эффектов. */
private class Saved(p: Paint) {
    val shader: Shader? = p.shader
    val style: Paint.Style = p.style
    val strokeWidth: Float = p.strokeWidth
    val typeface: Typeface? = p.typeface
    val shR: Float = p.shadowLayerRadius
    val shDx: Float = p.shadowLayerDx
    val shDy: Float = p.shadowLayerDy
    val shColor: Int = p.shadowLayerColor
    var shaderSet = false
    var styleSet = false
    var shadowSet = false
    var fontSet = false
}
 
class ClockHook : IXposedHookLoadPackage {
 
    private val prefs by lazy { XSharedPreferences(BuildConfigLike.PKG, BuildConfigLike.PREFS) }
    private val hooked = HashSet<String>()
    private val dumped = HashSet<String>()
    private val logOnce = HashSet<String>()
    private val originalFilters = WeakHashMap<Paint, ColorFilter?>()
    private val savedPaints = WeakHashMap<Paint, Saved>()
    private val paintCache = WeakHashMap<View, Pair<Long, List<Paint>>>()
    private val faces = HashMap<String, Typeface>()
 
    private var cfg = Cfg()
    private var cached = 0
    private var cachedAt = 0L
    private var activePaints: List<Paint> = emptyList()
    private var activeName = ""
    private var depth = 0
    private var ownFilter: ColorFilter? = null
    private var ownFilterColor = 0
    private var settingOwn = false
    private var gradKey = ""
    private var gradShader: Shader? = null
    private var styleFailures = 0
    private val drawClockClasses = HashSet<String>()
 
    private fun log(s: String) = XposedBridge.log("ClockColor: $s")
 
    // Настройки, перечитываем не чаще раза в секунду. Возвращает цвет (0 = модуль выключен)
    private fun color(): Int {
        val now = System.currentTimeMillis()
        if (now - cachedAt > 1000) {
            cachedAt = now
            prefs.reload()
            if (prefs.getBoolean("enabled", false)) {
                val c = prefs.getInt("color", 0)
                cfg = Cfg(
                    color = c,
                    gradient = prefs.getBoolean("gradient", false),
                    color2 = prefs.getInt("color2", c),
                    gradDir = prefs.getInt("gradDir", 2),
                    outline = prefs.getBoolean("outline", false),
                    outlineW = prefs.getInt("outlineW", 2).coerceIn(1, 12),
                    glow = prefs.getBoolean("glow", false),
                    glowR = prefs.getInt("glowR", 12).coerceIn(1, 60),
                    opacity = prefs.getInt("opacity", 100).coerceIn(5, 100),
                    font = prefs.getString("font", "default") ?: "default",
                    style = prefs.getString("style", "default") ?: "default",
                    aod = prefs.getBoolean("aod", false)
                )
                cached = c
            } else {
                cfg = Cfg()
                cached = 0
            }
        }
        return cached
    }
 
    private fun filterFor(c: Int): ColorFilter {
        val f = ownFilter
        if (f != null && ownFilterColor == c) return f
        val n = PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN)
        ownFilter = n
        ownFilterColor = c
        return n
    }
 
    private fun gradientFor(g: Cfg, w: Int, h: Int): Shader {
        val key = "${g.color}|${g.color2}|${g.gradDir}|$w|$h"
        val s = gradShader
        if (s != null && key == gradKey) return s
        val x1 = if (g.gradDir == 1) 0f else w.toFloat()
        val y1 = if (g.gradDir == 0) 0f else h.toFloat()
        val n = LinearGradient(0f, 0f, x1, y1, g.color, g.color2, Shader.TileMode.CLAMP)
        gradShader = n
        gradKey = key
        return n
    }
 
    // null = оставить шрифт часов как есть
    private fun typefaceFor(key: String): Typeface? {
        if (key == "default") return null
        faces[key]?.let { return it }
        val t: Typeface = when (key) {
            "thin" -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
            "light" -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            "mono" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
            else -> return null
        }
        faces[key] = t
        return t
    }
 
    // Часы это view с "clock" в имени класса или внутри такого view
    private fun isClockish(v: View): Boolean {
        var cur: Any? = v
        var i = 0
        while (cur is View && i < 8) {
            if (cur.javaClass.name.contains("clock", ignoreCase = true)) return true
            cur = cur.parent
            i++
        }
        return false
    }
 
    // Все Paint из полей view (включая массивы и списки)
    private fun paintsOf(v: View): List<Paint> {
        val out = ArrayList<Paint>()
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            for (f in cls.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                runCatching {
                    f.isAccessible = true
                    when (val o = f.get(v)) {
                        is Paint -> out.add(o)
                        is Array<*> -> o.forEach { if (it is Paint) out.add(it) }
                        is Collection<*> -> o.forEach { if (it is Paint) out.add(it) }
                        else -> Unit
                    }
                }
            }
            k = cls.superclass
        }
        return out
    }
 
    private fun paintsCached(v: View): List<Paint> {
        val now = System.currentTimeMillis()
        val e = paintCache[v]
        if (e != null && now - e.first < 2000) return e.second
        val l = paintsOf(v)
        paintCache[v] = Pair(now, l)
        return l
    }
 
    // c != 0: ставим цветовой фильтр; c == 0: возвращаем оригинал
    private fun applyFilters(ps: List<Paint>, c: Int) {
        settingOwn = true
        try {
            for (p in ps) {
                if (c != 0) {
                    if (!originalFilters.containsKey(p)) originalFilters[p] = p.getColorFilter()
                    p.setColorFilter(filterFor(c))
                } else if (originalFilters.containsKey(p)) {
                    p.setColorFilter(originalFilters.remove(p))
                }
            }
        } finally {
            settingOwn = false
        }
    }
 
    private fun restoreShadow(p: Paint, s: Saved) {
        if (s.shR > 0f) p.setShadowLayer(s.shR, s.shDx, s.shDy, s.shColor) else p.clearShadowLayer()
    }
 
    // Градиент, контур, свечение, шрифт. Каждый эффект включается и выключается независимо
    private fun applyEffects(ps: List<Paint>, v: View) {
        val g = cfg
        val density = v.resources.displayMetrics.density
        settingOwn = true
        try {
            for (p in ps) {
                val s = savedPaints.getOrPut(p) { Saved(p) }
 
                if (g.gradient && v.width > 0 && v.height > 0) {
                    p.shader = gradientFor(g, v.width, v.height)
                    s.shaderSet = true
                } else if (s.shaderSet) {
                    p.shader = s.shader
                    s.shaderSet = false
                }
 
                if (g.outline) {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = g.outlineW * density
                    s.styleSet = true
                } else if (s.styleSet) {
                    p.style = s.style
                    p.strokeWidth = s.strokeWidth
                    s.styleSet = false
                }
 
                if (g.glow) {
                    p.setShadowLayer(g.glowR * density, 0f, 0f, g.color)
                    s.shadowSet = true
                } else if (s.shadowSet) {
                    restoreShadow(p, s)
                    s.shadowSet = false
                }
 
                val tf = typefaceFor(g.font)
                if (tf != null) {
                    p.typeface = tf
                    s.fontSet = true
                } else if (s.fontSet) {
                    p.typeface = s.typeface
                    s.fontSet = false
                }
 
                if (g.opacity < 100) p.alpha = 255 * g.opacity / 100
            }
        } finally {
            settingOwn = false
        }
    }
 
    // Модуль выключен: возвращаем всё, что меняли
    private fun restoreEffects(ps: List<Paint>) {
        settingOwn = true
        try {
            for (p in ps) {
                val s = savedPaints[p] ?: continue
                if (s.shaderSet) { p.shader = s.shader; s.shaderSet = false }
                if (s.styleSet) { p.style = s.style; p.strokeWidth = s.strokeWidth; s.styleSet = false }
                if (s.shadowSet) { restoreShadow(p, s); s.shadowSet = false }
                if (s.fontSet) { p.typeface = s.typeface; s.fontSet = false }
            }
        } finally {
            settingOwn = false
        }
    }
 
    private fun applyPaints(v: View, c: Int) {
        val ps = paintsCached(v)
        val customView = v !is TextView
        if (c != 0) {
            ps.forEach { it.color = c }
            // Эффекты только для нарисованных часов, обычный TextView (статус-бар) не трогаем
            if (customView) applyEffects(ps, v)
        }
        // Цветовой фильтр SRC_IN перекрасил бы градиент в один цвет, поэтому при градиенте его снимаем
        applyFilters(ps, if (customView && cfg.gradient) 0 else c)
    }
 
    private fun recolorAll(v: View, c: Int) {
        if (v is TextView) v.setTextColor(c)
        applyPaints(v, c)
        if (v is ViewGroup) for (i in 0 until v.childCount) recolorAll(v.getChildAt(i), c)
    }
 
    // Структура класса в лог, один раз на класс
    private fun dump(v: View) {
        val name = v.javaClass.name
        if (!dumped.add(name)) return
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            if (!cls.name.startsWith("android.") && !cls.name.endsWith(".NTClockView")) {
                val fields = cls.declaredFields.filter { !Modifier.isStatic(it.modifiers) }
                    .joinToString(", ") { "${it.name}:${it.type.simpleName}" }
                log("DUMP class=${cls.name}")
                fields.chunked(1500).forEach { log("DUMP fields: $it") }
            }
            k = cls.superclass
        }
        if (v is ViewGroup) {
            val kids = (0 until v.childCount).joinToString(", ") { v.getChildAt(it).javaClass.name }
            log("DUMP children(${v.childCount}) of $name: $kids")
        }
    }
 
    // Есть ли у класса view метод drawClock(Canvas): тогда onDraw не трогаем, свой стиль рисуем в drawClock
    private fun hasDrawClockCanvas(v: View): Boolean {
        var k: Class<*>? = v.javaClass
        while (k != null && k != Any::class.java) {
            if (drawClockClasses.contains(k.name)) return true
            k = k.superclass
        }
        return false
    }
 
    // Режим "всегда включённый экран" (AOD): по умолчанию там остаётся штатная отрисовка
    private fun isDozing(v: View): Boolean = try {
        XposedHelpers.getBooleanField(v, "curDozeState")
    } catch (t: Throwable) {
        false
    }
 
    // Свой стиль часов: рисуем сами на Canvas и пропускаем оригинальный метод.
    // При любой ошибке откатываемся на штатные часы, после трёх ошибок отключаемся до перезапуска SystemUI.
    private val styleHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            if (v is TextView || styleFailures >= 3) return
            if (!v.javaClass.name.contains("ClockView", ignoreCase = true)) return
            if (color() == 0) return
            val g = cfg
            val style = ClockStyles.byId(g.style) ?: return
            if (p.method.name == "onDraw" && hasDrawClockCanvas(v)) return
            val canvas = p.args.firstOrNull { it is Canvas } as? Canvas ?: return
            if (v.width <= 0 || v.height <= 0) return
            val dozing = isDozing(v)
            if (dozing && !g.aod) return
            try {
                val d = v.resources.displayMetrics.density
                val look = Look(
                    color = g.color,
                    color2 = g.color2,
                    gradient = g.gradient,
                    gradDir = g.gradDir,
                    outline = g.outline,
                    outlineWidthPx = g.outlineW * d,
                    glow = g.glow && !dozing, // на AOD без свечения: дешевле для батареи
                    glowRadiusPx = g.glowR * d,
                    opacity = g.opacity
                )
                val (hh, mm) = ClockStyles.timeParts(Calendar.getInstance(), DateFormat.is24HourFormat(v.context))
                canvas.save()
                try {
                    style.draw(canvas, v.width, v.height, hh, mm, look)
                } finally {
                    canvas.restore()
                }
                p.result = null
                if (logOnce.add("S:${v.javaClass.name}")) log("custom style ${style.id} drawn in ${v.javaClass.name}")
            } catch (t: Throwable) {
                styleFailures++
                log("custom style failed ($styleFailures): $t")
            }
        }
    }
 
    // Вокруг drawClock/onDraw: красим Paint и помечаем их как "активные"
    private val drawHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            val c = color()
            if (c == 0) {
                if (originalFilters.isNotEmpty() || savedPaints.isNotEmpty()) {
                    val ps = paintsCached(v)
                    applyFilters(ps, 0)
                    restoreEffects(ps)
                }
                return
            }
            applyPaints(v, c)
            if (depth == 0) {
                activePaints = paintsCached(v)
                activeName = v.javaClass.name
                if (logOnce.add("D:$activeName")) log("draw hook active in $activeName, paints=${activePaints.size}")
            }
            depth++
            p.setObjectExtra("on", true)
        }
 
        override fun afterHookedMethod(p: MethodHookParam) {
            if (p.getObjectExtra("on") == true) {
                depth--
                if (depth <= 0) {
                    depth = 0
                    activePaints = emptyList()
                }
            }
        }
    }
 
    // После refreshColor/onThemeChanged часы выставляют свой цвет, красим обратно
    private val afterColorHook = object : XC_MethodHook() {
        override fun afterHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            paintCache.remove(v)
            val c = color()
            if (c != 0) {
                recolorAll(v, c)
                v.invalidate()
            }
        }
    }
 
    private val textHook = object : XC_MethodHook() {
        override fun afterHookedMethod(p: MethodHookParam) {
            val c = color()
            if (c != 0) (p.thisObject as? TextView)?.setTextColor(c)
        }
    }
 
    private fun hookClockView(v: View) {
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            if (!cls.name.startsWith("android.") && hooked.add(cls.name)) {
                for (m in cls.declaredMethods) {
                    if (Modifier.isAbstract(m.modifiers)) continue
                    when (m.name) {
                        "onDraw", "drawClock", "dispatchDraw" -> runCatching {
                            if (m.name == "drawClock" && m.parameterTypes.any { it == Canvas::class.java }) {
                                drawClockClasses.add(cls.name)
                            }
                            if (m.name != "dispatchDraw") XposedBridge.hookMethod(m, styleHook)
                            XposedBridge.hookMethod(m, drawHook)
                            log("hooked ${cls.simpleName}.${m.name}")
                        }
                        "refreshColor", "onThemeChanged", "refreshUI", "refreshInfo" -> runCatching {
                            XposedBridge.hookMethod(m, afterColorHook)
                            log("hooked ${cls.simpleName}.${m.name}")
                        }
                        else -> Unit
                    }
                }
            }
            k = cls.superclass
        }
    }
 
    private fun hookTextClock(v: TextView) {
        val cls = v.javaClass
        if (!hooked.add("T:" + cls.name)) return
        runCatching { XposedBridge.hookAllMethods(cls, "onDarkChanged", textHook) }
        runCatching { XposedBridge.hookAllMethods(cls, "onColorsChanged", textHook) }
    }
 
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return
        log("loaded in SystemUI")
 
        // Paint.setColor: пока идёт отрисовка часов, подменяем цвет (альфа сохраняется и масштабируется прозрачностью)
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setColor", Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        val c = cached
                        if (c == 0) return
                        val orig = p.args[0] as Int
                        val alpha = ((orig ushr 24) * cfg.opacity) / 100
                        p.args[0] = (alpha shl 24) or (c and 0x00FFFFFF)
                        if (logOnce.add("C:$activeName")) log("intercepted Paint.setColor in $activeName")
                    }
                }
            )
        }
 
        // Paint.setColorFilter: если часы сами ставят фильтр, подменяем на наш (кроме режима градиента)
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setColorFilter", ColorFilter::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        if (settingOwn) return
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        val c = cached
                        if (c == 0) return
                        if (cfg.gradient) return
                        p.args[0] = filterFor(c)
                        if (logOnce.add("F:$activeName")) log("intercepted Paint.setColorFilter in $activeName")
                    }
                }
            )
        }
 
        // Paint.setTypeface: если часы сами меняют шрифт во время отрисовки, подставляем выбранный
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setTypeface", Typeface::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        if (settingOwn) return
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        if (cached == 0) return
                        val tf = typefaceFor(cfg.font) ?: return
                        p.args[0] = tf
                        if (logOnce.add("T:$activeName")) log("intercepted Paint.setTypeface in $activeName")
                    }
                }
            )
        }
 
        XposedBridge.hookAllMethods(View::class.java, "dispatchAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val v = p.thisObject as View
                if (!isClockish(v)) return
                val name = v.javaClass.name
                if (name.startsWith("android.")) return
                val c = color()
                log("clock view $name color=$c isTextView=${v is TextView}")
                dump(v)
                if (v is TextView) hookTextClock(v) else hookClockView(v)
                if (c != 0) {
                    recolorAll(v, c)
                    v.invalidate()
                }
            }
        })
    }
}
 package com.example.clockcolor
 
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.graphics.Typeface
import android.text.format.DateFormat
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Modifier
import java.util.Calendar
import java.util.WeakHashMap
 
/** Все настройки модуля, читаются из XSharedPreferences. */
private class Cfg(
    val color: Int = 0,
    val gradient: Boolean = false,
    val color2: Int = 0,
    val gradDir: Int = 2,        // 0 = горизонтально, 1 = вертикально, 2 = по диагонали
    val outline: Boolean = false,
    val outlineW: Int = 2,       // dp
    val glow: Boolean = false,
    val glowR: Int = 12,         // dp
    val opacity: Int = 100,      // 5..100
    val font: String = "default",
    val style: String = "default" // "default" = штатные часы, иначе id своего стиля
)
 
/** Исходные параметры Paint, чтобы вернуть их при отключении эффектов. */
private class Saved(p: Paint) {
    val shader: Shader? = p.shader
    val style: Paint.Style = p.style
    val strokeWidth: Float = p.strokeWidth
    val typeface: Typeface? = p.typeface
    val shR: Float = p.shadowLayerRadius
    val shDx: Float = p.shadowLayerDx
    val shDy: Float = p.shadowLayerDy
    val shColor: Int = p.shadowLayerColor
    var shaderSet = false
    var styleSet = false
    var shadowSet = false
    var fontSet = false
}
 
class ClockHook : IXposedHookLoadPackage {
 
    private val prefs by lazy { XSharedPreferences(BuildConfigLike.PKG, BuildConfigLike.PREFS) }
    private val hooked = HashSet<String>()
    private val dumped = HashSet<String>()
    private val logOnce = HashSet<String>()
    private val originalFilters = WeakHashMap<Paint, ColorFilter?>()
    private val savedPaints = WeakHashMap<Paint, Saved>()
    private val paintCache = WeakHashMap<View, Pair<Long, List<Paint>>>()
    private val faces = HashMap<String, Typeface>()
 
    private var cfg = Cfg()
    private var cached = 0
    private var cachedAt = 0L
    private var activePaints: List<Paint> = emptyList()
    private var activeName = ""
    private var depth = 0
    private var ownFilter: ColorFilter? = null
    private var ownFilterColor = 0
    private var settingOwn = false
    private var gradKey = ""
    private var gradShader: Shader? = null
    private var styleFailures = 0
    private val drawClockClasses = HashSet<String>()
 
    private fun log(s: String) = XposedBridge.log("ClockColor: $s")
 
    // Настройки, перечитываем не чаще раза в секунду. Возвращает цвет (0 = модуль выключен)
    private fun color(): Int {
        val now = System.currentTimeMillis()
        if (now - cachedAt > 1000) {
            cachedAt = now
            prefs.reload()
            if (prefs.getBoolean("enabled", false)) {
                val c = prefs.getInt("color", 0)
                cfg = Cfg(
                    color = c,
                    gradient = prefs.getBoolean("gradient", false),
                    color2 = prefs.getInt("color2", c),
                    gradDir = prefs.getInt("gradDir", 2),
                    outline = prefs.getBoolean("outline", false),
                    outlineW = prefs.getInt("outlineW", 2).coerceIn(1, 12),
                    glow = prefs.getBoolean("glow", false),
                    glowR = prefs.getInt("glowR", 12).coerceIn(1, 60),
                    opacity = prefs.getInt("opacity", 100).coerceIn(5, 100),
                    font = prefs.getString("font", "default") ?: "default",
                    style = prefs.getString("style", "default") ?: "default"
                )
                cached = c
            } else {
                cfg = Cfg()
                cached = 0
            }
        }
        return cached
    }
 
    private fun filterFor(c: Int): ColorFilter {
        val f = ownFilter
        if (f != null && ownFilterColor == c) return f
        val n = PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN)
        ownFilter = n
        ownFilterColor = c
        return n
    }
 
    private fun gradientFor(g: Cfg, w: Int, h: Int): Shader {
        val key = "${g.color}|${g.color2}|${g.gradDir}|$w|$h"
        val s = gradShader
        if (s != null && key == gradKey) return s
        val x1 = if (g.gradDir == 1) 0f else w.toFloat()
        val y1 = if (g.gradDir == 0) 0f else h.toFloat()
        val n = LinearGradient(0f, 0f, x1, y1, g.color, g.color2, Shader.TileMode.CLAMP)
        gradShader = n
        gradKey = key
        return n
    }
 
    // null = оставить шрифт часов как есть
    private fun typefaceFor(key: String): Typeface? {
        if (key == "default") return null
        faces[key]?.let { return it }
        val t: Typeface = when (key) {
            "thin" -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
            "light" -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            "condensed" -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            "mono" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
            else -> return null
        }
        faces[key] = t
        return t
    }
 
    // Часы это view с "clock" в имени класса или внутри такого view
    private fun isClockish(v: View): Boolean {
        var cur: Any? = v
        var i = 0
        while (cur is View && i < 8) {
            if (cur.javaClass.name.contains("clock", ignoreCase = true)) return true
            cur = cur.parent
            i++
        }
        return false
    }
 
    // Все Paint из полей view (включая массивы и списки)
    private fun paintsOf(v: View): List<Paint> {
        val out = ArrayList<Paint>()
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            for (f in cls.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                runCatching {
                    f.isAccessible = true
                    when (val o = f.get(v)) {
                        is Paint -> out.add(o)
                        is Array<*> -> o.forEach { if (it is Paint) out.add(it) }
                        is Collection<*> -> o.forEach { if (it is Paint) out.add(it) }
                        else -> Unit
                    }
                }
            }
            k = cls.superclass
        }
        return out
    }
 
    private fun paintsCached(v: View): List<Paint> {
        val now = System.currentTimeMillis()
        val e = paintCache[v]
        if (e != null && now - e.first < 2000) return e.second
        val l = paintsOf(v)
        paintCache[v] = Pair(now, l)
        return l
    }
 
    // c != 0: ставим цветовой фильтр; c == 0: возвращаем оригинал
    private fun applyFilters(ps: List<Paint>, c: Int) {
        settingOwn = true
        try {
            for (p in ps) {
                if (c != 0) {
                    if (!originalFilters.containsKey(p)) originalFilters[p] = p.getColorFilter()
                    p.setColorFilter(filterFor(c))
                } else if (originalFilters.containsKey(p)) {
                    p.setColorFilter(originalFilters.remove(p))
                }
            }
        } finally {
            settingOwn = false
        }
    }
 
    private fun restoreShadow(p: Paint, s: Saved) {
        if (s.shR > 0f) p.setShadowLayer(s.shR, s.shDx, s.shDy, s.shColor) else p.clearShadowLayer()
    }
 
    // Градиент, контур, свечение, шрифт. Каждый эффект включается и выключается независимо
    private fun applyEffects(ps: List<Paint>, v: View) {
        val g = cfg
        val density = v.resources.displayMetrics.density
        settingOwn = true
        try {
            for (p in ps) {
                val s = savedPaints.getOrPut(p) { Saved(p) }
 
                if (g.gradient && v.width > 0 && v.height > 0) {
                    p.shader = gradientFor(g, v.width, v.height)
                    s.shaderSet = true
                } else if (s.shaderSet) {
                    p.shader = s.shader
                    s.shaderSet = false
                }
 
                if (g.outline) {
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = g.outlineW * density
                    s.styleSet = true
                } else if (s.styleSet) {
                    p.style = s.style
                    p.strokeWidth = s.strokeWidth
                    s.styleSet = false
                }
 
                if (g.glow) {
                    p.setShadowLayer(g.glowR * density, 0f, 0f, g.color)
                    s.shadowSet = true
                } else if (s.shadowSet) {
                    restoreShadow(p, s)
                    s.shadowSet = false
                }
 
                val tf = typefaceFor(g.font)
                if (tf != null) {
                    p.typeface = tf
                    s.fontSet = true
                } else if (s.fontSet) {
                    p.typeface = s.typeface
                    s.fontSet = false
                }
 
                if (g.opacity < 100) p.alpha = 255 * g.opacity / 100
            }
        } finally {
            settingOwn = false
        }
    }
 
    // Модуль выключен: возвращаем всё, что меняли
    private fun restoreEffects(ps: List<Paint>) {
        settingOwn = true
        try {
            for (p in ps) {
                val s = savedPaints[p] ?: continue
                if (s.shaderSet) { p.shader = s.shader; s.shaderSet = false }
                if (s.styleSet) { p.style = s.style; p.strokeWidth = s.strokeWidth; s.styleSet = false }
                if (s.shadowSet) { restoreShadow(p, s); s.shadowSet = false }
                if (s.fontSet) { p.typeface = s.typeface; s.fontSet = false }
            }
        } finally {
            settingOwn = false
        }
    }
 
    private fun applyPaints(v: View, c: Int) {
        val ps = paintsCached(v)
        val customView = v !is TextView
        if (c != 0) {
            ps.forEach { it.color = c }
            // Эффекты только для нарисованных часов, обычный TextView (статус-бар) не трогаем
            if (customView) applyEffects(ps, v)
        }
        // Цветовой фильтр SRC_IN перекрасил бы градиент в один цвет, поэтому при градиенте его снимаем
        applyFilters(ps, if (customView && cfg.gradient) 0 else c)
    }
 
    private fun recolorAll(v: View, c: Int) {
        if (v is TextView) v.setTextColor(c)
        applyPaints(v, c)
        if (v is ViewGroup) for (i in 0 until v.childCount) recolorAll(v.getChildAt(i), c)
    }
 
    // Структура класса в лог, один раз на класс
    private fun dump(v: View) {
        val name = v.javaClass.name
        if (!dumped.add(name)) return
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            if (!cls.name.startsWith("android.") && !cls.name.endsWith(".NTClockView")) {
                val fields = cls.declaredFields.filter { !Modifier.isStatic(it.modifiers) }
                    .joinToString(", ") { "${it.name}:${it.type.simpleName}" }
                log("DUMP class=${cls.name}")
                fields.chunked(1500).forEach { log("DUMP fields: $it") }
            }
            k = cls.superclass
        }
        if (v is ViewGroup) {
            val kids = (0 until v.childCount).joinToString(", ") { v.getChildAt(it).javaClass.name }
            log("DUMP children(${v.childCount}) of $name: $kids")
        }
    }
 
    // Есть ли у класса view метод drawClock(Canvas): тогда onDraw не трогаем, свой стиль рисуем в drawClock
    private fun hasDrawClockCanvas(v: View): Boolean {
        var k: Class<*>? = v.javaClass
        while (k != null && k != Any::class.java) {
            if (drawClockClasses.contains(k.name)) return true
            k = k.superclass
        }
        return false
    }
 
    // Режим "всегда включённый экран": там оставляем штатную отрисовку
    private fun isDozing(v: View): Boolean = try {
        XposedHelpers.getBooleanField(v, "curDozeState")
    } catch (t: Throwable) {
        false
    }
 
    // Свой стиль часов: рисуем сами на Canvas и пропускаем оригинальный метод.
    // При любой ошибке откатываемся на штатные часы, после трёх ошибок отключаемся до перезапуска SystemUI.
    private val styleHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            if (v is TextView || styleFailures >= 3) return
            if (!v.javaClass.name.contains("ClockView", ignoreCase = true)) return
            if (color() == 0) return
            val g = cfg
            val style = ClockStyles.byId(g.style) ?: return
            if (p.method.name == "onDraw" && hasDrawClockCanvas(v)) return
            val canvas = p.args.firstOrNull { it is Canvas } as? Canvas ?: return
            if (v.width <= 0 || v.height <= 0 || isDozing(v)) return
            try {
                val d = v.resources.displayMetrics.density
                val look = Look(
                    color = g.color,
                    color2 = g.color2,
                    gradient = g.gradient,
                    gradDir = g.gradDir,
                    outline = g.outline,
                    outlineWidthPx = g.outlineW * d,
                    glow = g.glow,
                    glowRadiusPx = g.glowR * d,
                    opacity = g.opacity
                )
                val (hh, mm) = ClockStyles.timeParts(Calendar.getInstance(), DateFormat.is24HourFormat(v.context))
                canvas.save()
                try {
                    style.draw(canvas, v.width, v.height, hh, mm, look)
                } finally {
                    canvas.restore()
                }
                p.result = null
                if (logOnce.add("S:${v.javaClass.name}")) log("custom style ${style.id} drawn in ${v.javaClass.name}")
            } catch (t: Throwable) {
                styleFailures++
                log("custom style failed ($styleFailures): $t")
            }
        }
    }
 
    // Вокруг drawClock/onDraw: красим Paint и помечаем их как "активные"
    private val drawHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            val c = color()
            if (c == 0) {
                if (originalFilters.isNotEmpty() || savedPaints.isNotEmpty()) {
                    val ps = paintsCached(v)
                    applyFilters(ps, 0)
                    restoreEffects(ps)
                }
                return
            }
            applyPaints(v, c)
            if (depth == 0) {
                activePaints = paintsCached(v)
                activeName = v.javaClass.name
                if (logOnce.add("D:$activeName")) log("draw hook active in $activeName, paints=${activePaints.size}")
            }
            depth++
            p.setObjectExtra("on", true)
        }
 
        override fun afterHookedMethod(p: MethodHookParam) {
            if (p.getObjectExtra("on") == true) {
                depth--
                if (depth <= 0) {
                    depth = 0
                    activePaints = emptyList()
                }
            }
        }
    }
 
    // После refreshColor/onThemeChanged часы выставляют свой цвет, красим обратно
    private val afterColorHook = object : XC_MethodHook() {
        override fun afterHookedMethod(p: MethodHookParam) {
            val v = p.thisObject as? View ?: return
            paintCache.remove(v)
            val c = color()
            if (c != 0) {
                recolorAll(v, c)
                v.invalidate()
            }
        }
    }
 
    private val textHook = object : XC_MethodHook() {
        override fun afterHookedMethod(p: MethodHookParam) {
            val c = color()
            if (c != 0) (p.thisObject as? TextView)?.setTextColor(c)
        }
    }
 
    private fun hookClockView(v: View) {
        var k: Class<*>? = v.javaClass
        while (k != null && k != View::class.java && k != ViewGroup::class.java && k != Any::class.java) {
            val cls: Class<*> = k
            if (!cls.name.startsWith("android.") && hooked.add(cls.name)) {
                for (m in cls.declaredMethods) {
                    if (Modifier.isAbstract(m.modifiers)) continue
                    when (m.name) {
                        "onDraw", "drawClock", "dispatchDraw" -> runCatching {
                            if (m.name == "drawClock" && m.parameterTypes.any { it == Canvas::class.java }) {
                                drawClockClasses.add(cls.name)
                            }
                            if (m.name != "dispatchDraw") XposedBridge.hookMethod(m, styleHook)
                            XposedBridge.hookMethod(m, drawHook)
                            log("hooked ${cls.simpleName}.${m.name}")
                        }
                        "refreshColor", "onThemeChanged", "refreshUI", "refreshInfo" -> runCatching {
                            XposedBridge.hookMethod(m, afterColorHook)
                            log("hooked ${cls.simpleName}.${m.name}")
                        }
                        else -> Unit
                    }
                }
            }
            k = cls.superclass
        }
    }
 
    private fun hookTextClock(v: TextView) {
        val cls = v.javaClass
        if (!hooked.add("T:" + cls.name)) return
        runCatching { XposedBridge.hookAllMethods(cls, "onDarkChanged", textHook) }
        runCatching { XposedBridge.hookAllMethods(cls, "onColorsChanged", textHook) }
    }
 
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return
        log("loaded in SystemUI")
 
        // Paint.setColor: пока идёт отрисовка часов, подменяем цвет (альфа сохраняется и масштабируется прозрачностью)
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setColor", Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        val c = cached
                        if (c == 0) return
                        val orig = p.args[0] as Int
                        val alpha = ((orig ushr 24) * cfg.opacity) / 100
                        p.args[0] = (alpha shl 24) or (c and 0x00FFFFFF)
                        if (logOnce.add("C:$activeName")) log("intercepted Paint.setColor in $activeName")
                    }
                }
            )
        }
 
        // Paint.setColorFilter: если часы сами ставят фильтр, подменяем на наш (кроме режима градиента)
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setColorFilter", ColorFilter::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        if (settingOwn) return
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        val c = cached
                        if (c == 0) return
                        if (cfg.gradient) return
                        p.args[0] = filterFor(c)
                        if (logOnce.add("F:$activeName")) log("intercepted Paint.setColorFilter in $activeName")
                    }
                }
            )
        }
 
        // Paint.setTypeface: если часы сами меняют шрифт во время отрисовки, подставляем выбранный
        runCatching {
            XposedHelpers.findAndHookMethod(
                Paint::class.java, "setTypeface", Typeface::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(p: MethodHookParam) {
                        if (settingOwn) return
                        val list = activePaints
                        if (list.isEmpty()) return
                        if (list.none { it === p.thisObject }) return
                        if (cached == 0) return
                        val tf = typefaceFor(cfg.font) ?: return
                        p.args[0] = tf
                        if (logOnce.add("T:$activeName")) log("intercepted Paint.setTypeface in $activeName")
                    }
                }
            )
        }
 
        XposedBridge.hookAllMethods(View::class.java, "dispatchAttachedToWindow", object : XC_MethodHook() {
            override fun afterHookedMethod(p: MethodHookParam) {
                val v = p.thisObject as View
                if (!isClockish(v)) return
                val name = v.javaClass.name
                if (name.startsWith("android.")) return
                val c = color()
                log("clock view $name color=$c isTextView=${v is TextView}")
                dump(v)
                if (v is TextView) hookTextClock(v) else hookClockView(v)
                if (c != 0) {
                    recolorAll(v, c)
                    v.invalidate()
                }
            }
        })
    }
}
 
