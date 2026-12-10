package com.example.clockcolor
 
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.inputmethod.InputMethodManager
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import org.json.JSONObject
 
// Палитра в стиле Nothing: чёрный, монохром, красный акцент
private val BG = 0xFF000000.toInt()
private val CARD = 0xFF0E0E0E.toInt()
private val LINE = 0xFF262626.toInt()
private val LINE_STRONG = 0xFF4A4A4A.toInt()
private val TEXT = 0xFFFFFFFF.toInt()
private val MUTED = 0xFF8C8C8C.toInt()
private val ACCENT = 0xFFD71921.toInt()
 
/** Предпросмотр: рисует выбранный стиль (по умолчанию точечный) тем же кодом, что и хук в SystemUI. */
private class StylePreviewView(ctx: Context) : View(ctx) {
 
    private var style: ClockStyle = ClockStyles.all.first()
    private var look: Look? = null
 
    init {
        // Свечение (shadow layer) надёжно рисуется только в программном слое
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }
 
    fun update(chosen: ClockStyle?, newLook: Look) {
        style = chosen ?: ClockStyles.all.first()
        look = newLook
        invalidate()
    }
 
    override fun onDraw(canvas: Canvas) {
        val l = look ?: return
        style.draw(canvas, width, height, "12", "34", l)
    }
}
 
class MainActivity : Activity() {
 
    private lateinit var clock: StylePreviewView
    private lateinit var hexInput: EditText
    private val bars = arrayOfNulls<SeekBar>(3)
    private val values = arrayOfNulls<TextView>(3)
    private var syncing = false
 
    // Эффекты
    private var gradient = false
    private var color2 = 0xFF0A84FF.toInt()
    private var gradDir = 2
    private var outline = false
    private var outlineW = 2
    private var glow = false
    private var glowR = 12
    private var opacity = 100
    private var font = "default"
    private var style = "default"
    private var aod = false
    private var timeColor = false
 
    private val presets = intArrayOf(
        Color.WHITE,
        0xFFD71921.toInt(),
        0xFFFF7A00.toInt(),
        0xFFFFD60A.toInt(),
        0xFF30D158.toInt(),
        0xFF00E5FF.toInt(),
        0xFF0A84FF.toInt(),
        0xFFBF5AF2.toInt()
    )
 
    private val fonts = listOf(
        "default" to R.string.font_default,
        "thin" to R.string.font_thin,
        "light" to R.string.font_light,
        "condensed" to R.string.font_condensed,
        "mono" to R.string.font_mono,
        "serif" to R.string.font_serif
    )
 
    // Навигация: главная (список разделов) <-> страница «Экран блокировки»
    private lateinit var homeView: View
    private lateinit var homeRoot: LinearLayout
    private lateinit var homeBottomBar: LinearLayout
    private lateinit var pageView: View
    private lateinit var topBar: LinearLayout
    private lateinit var bottomBar: LinearLayout
    private var onPage = false
    private lateinit var activePage: View
    private lateinit var plannedView: View
    private lateinit var plannedTopBar: LinearLayout
    private lateinit var plannedList: LinearLayout
 
    // Запланированные функции (пока не работают): раздел -> список пунктов
    private val lockPlanned = listOf(
        R.string.lock_p_date, R.string.lock_p_fonts, R.string.lock_p_aod,
        R.string.lock_p_shortcuts
    )
    private val plannedSections = listOf(
        R.string.section_home to listOf(
            R.string.home_p_grid, R.string.home_p_icons, R.string.home_p_glow,
            R.string.home_p_glass, R.string.home_p_folders, R.string.home_p_widgets,
            R.string.home_p_gestures, R.string.home_p_anim
        ),
        R.string.section_drawer to listOf(
            R.string.drawer_p_bg, R.string.drawer_p_hide,
            R.string.drawer_p_sort, R.string.drawer_p_search
        ),
        R.string.section_control to listOf(
            R.string.ctrl_p_tiles, R.string.ctrl_p_style, R.string.ctrl_p_notif,
            R.string.ctrl_p_icons, R.string.ctrl_p_battery, R.string.ctrl_p_clock
        ),
        R.string.section_other to listOf(
            R.string.other_p_widgets, R.string.other_p_dark,
            R.string.other_p_presets
        ),
        R.string.section_settings to listOf(
            R.string.set_p_hide, R.string.set_p_links, R.string.set_p_icons
        )
    )
 
    // Боковое меню
    private lateinit var drawer: View
    private lateinit var scrim: View
    private var drawerOpen = false
    private val drawerWidth get() = dp(280)
 
    private fun styleLabel(id: String, fallback: String): String = when (id) {
        "default" -> getString(R.string.style_default)
        "dotmatrix" -> getString(R.string.style_dots)
        "pixels" -> getString(R.string.style_pixels)
        "segments" -> getString(R.string.style_segments)
        "thin" -> getString(R.string.style_thin)
        "bold" -> getString(R.string.style_bold)
        "analog" -> getString(R.string.style_analog)
        "binary" -> getString(R.string.style_binary)
        else -> fallback
    }
 
    private val hexOnly = InputFilter { src, _, _, _, _, _ ->
        val f = src.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
        if (f.length == src.length) null else f
    }
 
    @Suppress("DEPRECATION")
    private fun prefs() = try {
        getSharedPreferences(BuildConfigLike.PREFS, Context.MODE_WORLD_READABLE)
    } catch (e: SecurityException) {
        null // модуль не активирован в LSPosed
    }
 
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
 
    private fun vis(b: Boolean) = if (b) View.VISIBLE else View.GONE
 
    private fun rounded(fill: Int, radiusDp: Int, stroke: Int = 0, strokeDp: Int = 0) =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeDp > 0) setStroke(dp(strokeDp), stroke)
        }
 
    private fun mono(label: String, size: Float, color: Int) = TextView(this).apply {
        text = label
        textSize = size
        setTextColor(color)
        typeface = Typeface.MONOSPACE
        letterSpacing = 0.12f
        isAllCaps = true
    }
 
    private fun params(top: Int = 0, height: Int = WRAP_CONTENT) =
        LinearLayout.LayoutParams(MATCH_PARENT, height).apply { topMargin = dp(top) }
 
    private fun chipParams() =
        LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = dp(8) }
 
    private fun chip(label: String) = TextView(this).apply {
        text = label
        textSize = 12f
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(8), dp(14), dp(8))
    }
 
    private fun styleChip(tv: TextView, selected: Boolean) {
        tv.setTextColor(if (selected) BG else TEXT)
        tv.background = rounded(if (selected) TEXT else Color.TRANSPARENT, 18, LINE_STRONG, 1)
    }
 
    /** Чип-переключатель: включено / выключено. */
    private fun toggle(label: String, initial: Boolean, onChange: (Boolean) -> Unit): TextView {
        var state = initial
        val tv = chip(label)
        styleChip(tv, state)
        tv.setOnClickListener {
            state = !state
            styleChip(tv, state)
            onChange(state)
        }
        return tv
    }
 
    /** Ряд с ползунком: подпись, ползунок, значение. */
    private fun seekRow(label: String, lo: Int, hi: Int, init: Int, onChange: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val valueView = mono(init.toString(), 12f, MUTED).apply { gravity = Gravity.END }
        row.addView(mono(label, 11f, MUTED), LinearLayout.LayoutParams(dp(84), WRAP_CONTENT))
        val sb = SeekBar(this).apply {
            this.max = hi - lo
            progress = init - lo
            progressTintList = ColorStateList.valueOf(TEXT)
            progressBackgroundTintList = ColorStateList.valueOf(0xFF2A2A2A.toInt())
            thumbTintList = ColorStateList.valueOf(TEXT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) {
                    val v = p + lo
                    valueView.text = v.toString()
                    onChange(v)
                }
 
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        row.addView(sb, LinearLayout.LayoutParams(0, dp(40), 1f))
        row.addView(valueView, LinearLayout.LayoutParams(dp(36), WRAP_CONTENT))
        return row
    }
 
    private fun pill(
        label: String,
        filled: Boolean,
        muted: Boolean = false,
        onClick: () -> Unit
    ) = TextView(this).apply {
        text = label
        textSize = 13f
        typeface = Typeface.MONOSPACE
        letterSpacing = 0.08f
        isAllCaps = true
        gravity = Gravity.CENTER
        setTextColor(if (filled) BG else if (muted) MUTED else TEXT)
        val base = rounded(
            if (filled) TEXT else Color.TRANSPARENT,
            28,
            if (muted) LINE else LINE_STRONG,
            1
        )
        background = RippleDrawable(ColorStateList.valueOf(0x33808080), base, null)
        setOnClickListener { onClick() }
    }
 
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
 
        val p = prefs()
        val saved = p?.getInt("color", Color.WHITE) ?: Color.WHITE
        if (p != null) {
            gradient = p.getBoolean("gradient", false)
            color2 = p.getInt("color2", color2)
            gradDir = p.getInt("gradDir", 2)
            outline = p.getBoolean("outline", false)
            outlineW = p.getInt("outlineW", 2).coerceIn(1, 8)
            glow = p.getBoolean("glow", false)
            glowR = p.getInt("glowR", 12).coerceIn(2, 40)
            opacity = p.getInt("opacity", 100).coerceIn(10, 100)
            font = p.getString("font", "default") ?: "default"
            style = p.getString("style", "default") ?: "default"
            aod = p.getBoolean("aod", false)
            timeColor = p.getBoolean("timeColor", false)
        }
        var initialColor = saved
        // Восстановление несохранённых правок после смены языка (recreate)
        savedInstanceState?.let { b ->
            if (b.containsKey("s_color")) {
                initialColor = b.getInt("s_color")
                gradient = b.getBoolean("s_gradient")
                color2 = b.getInt("s_color2")
                gradDir = b.getInt("s_gradDir")
                outline = b.getBoolean("s_outline")
                outlineW = b.getInt("s_outlineW")
                glow = b.getBoolean("s_glow")
                glowR = b.getInt("s_glowR")
                opacity = b.getInt("s_opacity")
                font = b.getString("s_font", font)
                style = b.getString("s_style", style)
                aod = b.getBoolean("s_aod")
                timeColor = b.getBoolean("s_time")
            }
        }
 
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(32))
        }
 
        // Предпросмотр
        clock = StylePreviewView(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 28, LINE, 1)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        card.addView(mono(getString(R.string.preview), 10f, MUTED))
        card.addView(clock, params(16, dp(120)))
        root.addView(card, params())
 
        // HEX
        root.addView(mono(getString(R.string.hex), 10f, MUTED), params(28))
        val hexRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(CARD, 16, LINE, 1)
            setPadding(dp(16), 0, dp(16), 0)
        }
        hexRow.addView(mono("#", 18f, MUTED))
        hexInput = EditText(this).apply {
            background = null
            typeface = Typeface.MONOSPACE
            textSize = 18f
            letterSpacing = 0.15f
            setTextColor(TEXT)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            filters = arrayOf(hexOnly, InputFilter.AllCaps(), InputFilter.LengthFilter(6))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (syncing) return
                    val str = s?.toString() ?: return
                    if (str.length == 6) {
                        try {
                            setColor(Color.parseColor("#$str"), fromHex = true)
                        } catch (e: IllegalArgumentException) {
                            // неполный или неверный код — игнорируем
                        }
                    }
                }
            })
        }
        hexRow.addView(
            hexInput,
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { leftMargin = dp(8) }
        )
        root.addView(hexRow, params(8))
 
        // Ползунки R, G, B
        root.addView(mono(getString(R.string.rgb), 10f, MUTED), params(24))
        val labels = arrayOf("R", "G", "B")
        val tints = intArrayOf(0xFFFF5252.toInt(), 0xFF4CE08A.toInt(), 0xFF5B9BFF.toInt())
        val init = intArrayOf(Color.red(initialColor), Color.green(initialColor), Color.blue(initialColor))
 
        for (i in 0..2) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(mono(labels[i], 13f, TEXT), LinearLayout.LayoutParams(dp(20), WRAP_CONTENT))
            val sb = SeekBar(this).apply {
                max = 255
                progress = init[i]
                progressTintList = ColorStateList.valueOf(tints[i])
                progressBackgroundTintList = ColorStateList.valueOf(0xFF2A2A2A.toInt())
                thumbTintList = ColorStateList.valueOf(TEXT)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = onSlider()
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            bars[i] = sb
            row.addView(sb, LinearLayout.LayoutParams(0, dp(40), 1f))
            val v = mono("0", 12f, MUTED).apply { gravity = Gravity.END }
            values[i] = v
            row.addView(v, LinearLayout.LayoutParams(dp(36), WRAP_CONTENT))
            root.addView(row, params(4))
        }
 
        // Палитра
        root.addView(mono(getString(R.string.palette), 10f, MUTED), params(24))
        val swatches = LinearLayout(this)
        presets.forEach { c ->
            swatches.addView(
                View(this).apply {
                    background = rounded(c, 18, LINE_STRONG, 1)
                    setOnClickListener { setColor(c) }
                },
                LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(12) }
            )
        }
        root.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(swatches)
            },
            params(10)
        )
 
        // ---------- Стиль часов ----------
        root.addView(mono(getString(R.string.clock_style), 10f, MUTED), params(32))
        val styleOptions = (listOf("default" to "") + ClockStyles.all.map { it.id to it.title })
            .map { (id, title) -> id to styleLabel(id, title) }
        val styleRow = LinearLayout(this)
        val styleChips = styleOptions.map { (_, label) ->
            chip(label).also { styleRow.addView(it, chipParams()) }
        }
        fun restyleStyleChips() = styleChips.forEachIndexed { i, tv ->
            styleChip(tv, styleOptions[i].first == style)
        }
        styleChips.forEachIndexed { i, tv ->
            tv.setOnClickListener {
                style = styleOptions[i].first
                restyleStyleChips()
                refresh()
            }
        }
        restyleStyleChips()
        root.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(styleRow)
            },
            params(8)
        )
        root.addView(
            toggle(getString(R.string.aod_toggle), aod) { aod = it },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        )
        root.addView(
            toggle(getString(R.string.time_color_toggle), timeColor) {
                timeColor = it
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        )
 
        // ---------- Эффекты ----------
        root.addView(mono(getString(R.string.effects), 10f, MUTED), params(32))
 
        // Градиент: второй цвет и направление
        val gradBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = vis(gradient)
        }
        gradBox.addView(mono(getString(R.string.second_color), 10f, MUTED), params(4))
        val swatches2 = LinearLayout(this)
        presets.forEach { c ->
            swatches2.addView(
                View(this).apply {
                    background = rounded(c, 18, LINE_STRONG, 1)
                    setOnClickListener {
                        color2 = c
                        refresh()
                    }
                },
                LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(12) }
            )
        }
        gradBox.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(swatches2)
            },
            params(8)
        )
        gradBox.addView(mono(getString(R.string.direction), 10f, MUTED), params(16))
        val dirRow = LinearLayout(this)
        val dirChips = listOf("→", "↓", "↘").mapIndexed { index, label ->
            chip(label).also { dirRow.addView(it, chipParams()) }
        }
        fun styleDirs() = dirChips.forEachIndexed { i, tv -> styleChip(tv, i == gradDir) }
        dirChips.forEachIndexed { i, tv ->
            tv.setOnClickListener {
                gradDir = i
                styleDirs()
                refresh()
            }
        }
        styleDirs()
        gradBox.addView(dirRow, params(8))
 
        root.addView(
            toggle(getString(R.string.gradient), gradient) {
                gradient = it
                gradBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        )
        root.addView(gradBox, params())
 
        // Контур
        val outlineBox = seekRow(getString(R.string.outline_width), 1, 8, outlineW) {
            outlineW = it
            refresh()
        }
        outlineBox.visibility = vis(outline)
        root.addView(
            toggle(getString(R.string.outline), outline) {
                outline = it
                outlineBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(16) }
        )
        root.addView(outlineBox, params(4))
 
        // Свечение
        val glowBox = seekRow(getString(R.string.glow_radius), 2, 40, glowR) {
            glowR = it
            refresh()
        }
        glowBox.visibility = vis(glow)
        root.addView(
            toggle(getString(R.string.glow), glow) {
                glow = it
                glowBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(16) }
        )
        root.addView(glowBox, params(4))
 
        // Прозрачность
        root.addView(
            seekRow(getString(R.string.opacity), 10, 100, opacity) {
                opacity = it
                refresh()
            },
            params(16)
        )
 
        // Шрифт
        root.addView(mono(getString(R.string.font_title), 10f, MUTED), params(20))
        val fontRow = LinearLayout(this)
        val fontChips = fonts.map { (_, label) ->
            chip(getString(label)).also { fontRow.addView(it, chipParams()) }
        }
        fun styleFonts() = fontChips.forEachIndexed { i, tv -> styleChip(tv, fonts[i].first == font) }
        fontChips.forEachIndexed { i, tv ->
            tv.setOnClickListener {
                font = fonts[i].first
                styleFonts()
            }
        }
        styleFonts()
        root.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(fontRow)
            },
            params(8)
        )
 
        // Запланированные функции раздела (пока не работают)
        root.addView(mono(getString(R.string.planned_label), 10f, MUTED), params(32))
        lockPlanned.forEach { res ->
            root.addView(
                homeRow(getString(res), null, false) { toast(getString(R.string.coming_soon_title)) },
                params(10, dp(64))
            )
        }
 
        // Кнопка перезапуска остаётся в конце страницы; «Применить» и «Сбросить» закреплены внизу
        root.addView(
            pill(getString(R.string.restart_systemui), filled = false, muted = true) { restartSystemUi() },
            params(32, dp(56))
        )
 
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(root)
        }
 
        topBar = buildTopBar(getString(R.string.lock_screen))
 
        bottomBar = LinearLayout(this).apply {
            setBackgroundColor(BG)
            setPadding(dp(24), dp(12), dp(24), dp(12))
            addView(
                pill(getString(R.string.reset), filled = false) { resetAll() },
                LinearLayout.LayoutParams(0, dp(52), 1f).apply { rightMargin = dp(10) }
            )
            addView(
                pill(getString(R.string.apply), filled = true) { save(true) },
                LinearLayout.LayoutParams(0, dp(52), 1.4f)
            )
        }
 
        pageView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            visibility = View.GONE
            isClickable = true
            addView(topBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(divider())
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(divider())
            addView(bottomBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
 
        activePage = pageView
        plannedTopBar = buildTopBar("")
        plannedList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(20), dp(24), dp(32))
        }
        plannedView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            visibility = View.GONE
            isClickable = true
            addView(plannedTopBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(divider())
            addView(
                ScrollView(this@MainActivity).apply {
                    isVerticalScrollBarEnabled = false
                    addView(plannedList)
                },
                LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
            )
        }
 
        homeView = buildHome(p != null)
 
        scrim = View(this).apply {
            setBackgroundColor(0x99000000.toInt())
            alpha = 0f
            visibility = View.GONE
            setOnClickListener { setDrawer(false) }
        }
        drawer = buildDrawer()
        val frame = FrameLayout(this).apply {
            setBackgroundColor(BG)
            addView(homeView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(pageView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(plannedView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(scrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(drawer, FrameLayout.LayoutParams(drawerWidth, MATCH_PARENT))
        }
        // Отступы под статус-бар и панель навигации
        frame.setOnApplyWindowInsetsListener { _, ins ->
            val t = ins.systemWindowInsetTop
            val b = ins.systemWindowInsetBottom
            homeRoot.setPadding(dp(24), t + dp(16), dp(24), dp(12))
            homeBottomBar.setPadding(dp(12), dp(8), dp(12), b + dp(8))
            topBar.setPadding(dp(8), t + dp(8), dp(16), dp(8))
            plannedTopBar.setPadding(dp(8), t + dp(8), dp(16), dp(8))
            bottomBar.setPadding(dp(24), dp(12), dp(24), b + dp(12))
            ins
        }
        setContentView(frame)
        drawer.translationX = -drawerWidth.toFloat()
        if (savedInstanceState?.getBoolean("s_page") == true) showPage(true, animate = false)
        setColor(initialColor)
    }
 
    // ---------- Навигация ----------
 
    private fun divider() = View(this).apply {
        setBackgroundColor(LINE)
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(1))
    }
 
    private fun hideKeyboard() {
        currentFocus?.let {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(it.windowToken, 0)
            it.clearFocus()
        }
    }
 
    /** Переключение между главной и страницей настроек со сдвигом. */
    private fun showPage(show: Boolean, animate: Boolean = true) {
        if (!animate) {
            onPage = show
            activePage.visibility = vis(show)
            activePage.translationX = 0f
            homeView.visibility = vis(!show)
            homeView.translationX = 0f
            homeView.alpha = 1f
            return
        }
        if (show == onPage) return
        onPage = show
        hideKeyboard()
        val w = resources.displayMetrics.widthPixels.toFloat()
        val d = 240L
        if (show) {
            activePage.translationX = w
            activePage.visibility = View.VISIBLE
            activePage.animate().translationX(0f).setDuration(d).start()
            homeView.animate().translationX(-w * 0.25f).alpha(0f).setDuration(d).withEndAction {
                homeView.visibility = View.GONE
                homeView.translationX = 0f
                homeView.alpha = 1f
            }.start()
        } else {
            homeView.translationX = -w * 0.25f
            homeView.alpha = 0f
            homeView.visibility = View.VISIBLE
            homeView.animate().translationX(0f).alpha(1f).setDuration(d).start()
            activePage.animate().translationX(w).setDuration(d).withEndAction {
                activePage.visibility = View.GONE
                activePage.translationX = 0f
            }.start()
        }
    }
 
    private fun buildTopBar(titleText: String): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(BG)
        setPadding(dp(8), dp(48), dp(16), dp(8))
        addView(
            TextView(this@MainActivity).apply {
                text = "←"
                textSize = 24f
                gravity = Gravity.CENTER
                setTextColor(TEXT)
                contentDescription = getString(R.string.back)
                background = RippleDrawable(
                    ColorStateList.valueOf(0x33808080),
                    rounded(Color.TRANSPARENT, 24),
                    null
                )
                setOnClickListener { showPage(false) }
            },
            LinearLayout.LayoutParams(dp(48), dp(48))
        )
        addView(
            mono(titleText, 14f, TEXT),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = dp(8) }
        )
    }
 
    /** Ключ настройки "скрыть подписи" для раздела, null = в разделе пока нет функций. */
    private fun labelsKey(titleRes: Int): String? = when (titleRes) {
        R.string.section_home -> "hideHomeLabels"
        R.string.section_drawer -> "hideDrawerLabels"
        else -> null
    }

    private fun addLabelsControls(key: String) {
        val saved = prefs()?.getBoolean(key, false) ?: false
        plannedList.addView(
            toggle(getString(R.string.hide_labels), saved) { on ->
                val p = prefs()
                if (p == null) {
                    toast(getString(R.string.toast_enable_module))
                } else {
                    p.edit().putBoolean(key, on).apply()
                    toast(getString(R.string.toast_restart_launcher))
                }
            },
            params(0, dp(52))
        )
    }

    private fun addSearchToggle(key: String) {
        val saved = prefs()?.getBoolean(key, false) ?: false
        plannedList.addView(
            toggle(getString(R.string.hide_search), saved) { on ->
                prefs()?.edit()?.putBoolean(key, on)?.apply()
            },
            params(12, dp(52))
        )
    }

    private fun addIconSizeControl(key: String) {
        val saved = (prefs()?.getInt(key, 100) ?: 100).coerceIn(50, 130)
        plannedList.addView(mono(getString(R.string.icon_size_title), 10f, MUTED), params(24))
        plannedList.addView(
            seekRow("%", 50, 130, saved) { value ->
                prefs()?.edit()?.putInt(key, value)?.apply()
            },
            params(8)
        )
    }

    private fun addColumnsControl(key: String) {
        val saved = prefs()?.getInt(key, 0) ?: 0
        val values = listOf(0, 3, 4, 5, 6, 7)
        plannedList.addView(mono(getString(R.string.drawer_columns_title), 10f, MUTED), params(24))
        val row = LinearLayout(this)
        val chips = values.map { v ->
            chip(if (v == 0) getString(R.string.columns_default) else v.toString()).also { row.addView(it, chipParams()) }
        }
        fun restyle(current: Int) = chips.forEachIndexed { i, tv -> styleChip(tv, values[i] == current) }
        chips.forEachIndexed { i, tv ->
            tv.setOnClickListener {
                restyle(values[i])
                val p = prefs()
                if (p == null) toast(getString(R.string.toast_enable_module))
                else {
                    p.edit().putInt(key, values[i]).apply()
                    toast(getString(R.string.toast_restart_launcher))
                }
            }
        }
        restyle(saved)
        plannedList.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            },
            params(8)
        )
    }

    private fun restartLauncher() {
        try {
            Runtime.getRuntime().exec(arrayOf("su", "-c", "am force-stop com.nothing.launcher"))
        } catch (e: Exception) {
            toast(getString(R.string.toast_no_root, e.message ?: ""))
        }
    }

    /** Страница раздела: рабочие настройки (если есть) и планируемые функции. */
    private fun openPlanned(titleRes: Int, items: List<Int>) {
        (plannedTopBar.getChildAt(1) as TextView).text = getString(titleRes)
        plannedList.removeAllViews()
        val key = labelsKey(titleRes)
        if (key == null) {
            plannedList.addView(mono(getString(R.string.planned_note), 11f, ACCENT))
        } else {
            addLabelsControls(key)
            addSearchToggle(if (titleRes == R.string.section_home) "hideHomeSearch" else "hideDrawerSearch")
            addIconSizeControl(if (titleRes == R.string.section_home) "homeIconScale" else "drawerIconScale")
            if (titleRes == R.string.section_drawer) addColumnsControl("drawerColumns")
            plannedList.addView(
                pill(getString(R.string.restart_launcher), filled = false, muted = true) { restartLauncher() },
                params(16, dp(52))
            )
            plannedList.addView(mono(getString(R.string.planned_label), 10f, MUTED), params(32))
        }
        items.forEach { res ->
            plannedList.addView(
                homeRow(getString(res), null, false) { toast(getString(R.string.coming_soon_title)) },
                params(12, dp(64))
            )
        }
        activePage = plannedView
        showPage(true)
    }
 
    /** Карточка раздела на главной. Неактивные — приглушённые заглушки «Скоро». */
    private fun homeRow(title: String, subtitle: String?, enabled: Boolean, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(20), 0)
            val base = rounded(
                if (enabled) CARD else Color.TRANSPARENT,
                24,
                if (enabled) LINE_STRONG else LINE,
                1
            )
            background = if (enabled) RippleDrawable(ColorStateList.valueOf(0x33808080), base, null) else base
            setOnClickListener { onClick() }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(
            TextView(this).apply {
                text = title
                textSize = 18f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(if (enabled) TEXT else MUTED)
            }
        )
        if (subtitle != null) col.addView(mono(subtitle, 10f, MUTED), params(4))
        row.addView(col, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (enabled) {
            row.addView(TextView(this).apply {
                text = "›"
                textSize = 28f
                setTextColor(TEXT)
            })
        } else {
            row.addView(mono(getString(R.string.badge_soon), 10f, MUTED))
        }
        return row
    }
 
    /** Главная страница в стиле Nothing OS: статус, быстрый доступ и нижняя навигация. */
    private fun buildHome(moduleOk: Boolean): View {
        homeRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(12))
        }

        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(
            View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ACCENT)
                }
            },
            LinearLayout.LayoutParams(dp(9), dp(9)).apply { rightMargin = dp(10) }
        )
        header.addView(mono("NOTHING OS++", 13f, TEXT), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(
            TextView(this).apply {
                text = "•••"
                textSize = 19f
                gravity = Gravity.CENTER
                setTextColor(TEXT)
                background = rounded(CARD, 16, LINE, 1)
                contentDescription = getString(R.string.menu_open)
                setOnClickListener { setDrawer(true) }
            },
            LinearLayout.LayoutParams(dp(44), dp(44))
        )
        homeRoot.addView(header, params())

        val status = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(if (moduleOk) 0xFF101A13.toInt() else 0xFF211010.toInt(), 14, if (moduleOk) 0xFF294A31.toInt() else 0xFF5A2424.toInt(), 1)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        status.addView(
            View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (moduleOk) 0xFF30D158.toInt() else ACCENT)
                }
            }, LinearLayout.LayoutParams(dp(7), dp(7)).apply { rightMargin = dp(9) }
        )
        status.addView(
            mono(if (moduleOk) getString(R.string.module_active) else getString(R.string.module_enable), 10f, if (moduleOk) 0xFF8DDB9D.toInt() else 0xFFFF7777.toInt()),
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
        )
        status.addView(mono(if (moduleOk) "●" else "!", 11f, if (moduleOk) 0xFF30D158.toInt() else ACCENT))
        homeRoot.addView(status, params(18))

        homeRoot.addView(
            TextView(this).apply {
                text = getString(R.string.home_title)
                textSize = 34f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(TEXT)
                letterSpacing = -0.02f
            }, params(26)
        )
        homeRoot.addView(mono(getString(R.string.home_subtitle), 10f, MUTED), params(3))

        // Основная карточка быстрого доступа к настройкам часов.
        val clockCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 24, LINE_STRONG, 1)
            setPadding(dp(18), dp(18), dp(18), dp(18))
            isClickable = true
            isFocusable = true
            background = RippleDrawable(ColorStateList.valueOf(0x33808080), rounded(CARD, 24, LINE_STRONG, 1), null)
            setOnClickListener {
                activePage = pageView
                showPage(true)
            }
        }
        val clockHead = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        clockHead.addView(mono(getString(R.string.lock_screen), 11f, ACCENT), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        clockHead.addView(mono("01 / 01", 9f, MUTED))
        clockCard.addView(clockHead)
        clockCard.addView(
            TextView(this).apply {
                text = getString(R.string.clock_card_title)
                textSize = 23f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(TEXT)
            }, params(12)
        )
        clockCard.addView(mono(getString(R.string.lock_screen_desc), 10f, MUTED), params(4))
        val openClock = TextView(this).apply {
            text = getString(R.string.open_settings) + "   →"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(TEXT)
            gravity = Gravity.CENTER
            background = rounded(ACCENT, 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener {
                activePage = pageView
                showPage(true)
            }
        }
        clockCard.addView(openClock, params(18))
        homeRoot.addView(clockCard, params(20))

        homeRoot.addView(mono(getString(R.string.sections_title), 10f, MUTED), params(26))
        plannedSections.forEachIndexed { index, pair ->
            val (title, items) = pair
            homeRoot.addView(
                homeRow(getString(title), null, labelsKey(title) != null) { openPlanned(title, items) },
                params(if (index == 0) 10 else 8, dp(68))
            )
        }

        val scroll = ScrollView(this).apply {
            setBackgroundColor(BG)
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(homeRoot)
        }

        homeBottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(BG)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addView(navItem("⌂", getString(R.string.nav_home), true) {}, LinearLayout.LayoutParams(0, dp(54), 1f))
            addView(navItem("◷", getString(R.string.nav_clock), false) {
                activePage = pageView
                showPage(true)
            }, LinearLayout.LayoutParams(0, dp(54), 1f))
            addView(navItem("•••", getString(R.string.nav_tools), false) { setDrawer(true) }, LinearLayout.LayoutParams(0, dp(54), 1f))
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(divider())
            addView(homeBottomBar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun navItem(symbol: String, label: String, selected: Boolean, onClick: () -> Unit): View {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = RippleDrawable(ColorStateList.valueOf(0x33808080), rounded(Color.TRANSPARENT, 14), null)
            setOnClickListener { onClick() }
            addView(TextView(this@MainActivity).apply {
                text = symbol
                textSize = 19f
                gravity = Gravity.CENTER
                setTextColor(if (selected) ACCENT else MUTED)
            })
            addView(TextView(this@MainActivity).apply {
                text = label.uppercase()
                textSize = 9f
                letterSpacing = 0.08f
                gravity = Gravity.CENTER
                setTextColor(if (selected) TEXT else MUTED)
                typeface = Typeface.MONOSPACE
            })
        }
    }

    // ---------- Боковое меню ----------
 
    private fun setDrawer(open: Boolean) {
        drawerOpen = open
        if (open) {
            scrim.visibility = View.VISIBLE
            scrim.animate().alpha(1f).setDuration(200).start()
            drawer.animate().translationX(0f).setDuration(220).start()
        } else {
            scrim.animate().alpha(0f).setDuration(200).withEndAction { scrim.visibility = View.GONE }.start()
            drawer.animate().translationX(-drawerWidth.toFloat()).setDuration(220).start()
        }
    }
 
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            drawerOpen -> setDrawer(false)
            onPage -> showPage(false)
            else -> super.onBackPressed()
        }
    }
 
    /** Строка меню: подпись слева, необязательная надпись справа. */
    private fun menuItem(label: String, trailing: String? = null, trailingColor: Int = MUTED, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33808080),
                rounded(Color.TRANSPARENT, 16, LINE, 1),
                null
            )
            setOnClickListener { onClick() }
        }
        row.addView(mono(label, 13f, TEXT), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (trailing != null) row.addView(mono(trailing, 10f, trailingColor))
        return row
    }
 
    private fun buildDrawer(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(56), dp(20), dp(24))
        }
        val heading = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(mono(getString(R.string.nav_tools).uppercase(), 12f, TEXT), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        heading.addView(TextView(this).apply {
            text = "×"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(MUTED)
            setOnClickListener { setDrawer(false) }
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        box.addView(heading)
        box.addView(mono(getString(R.string.tools_subtitle), 9f, MUTED), params(4))
        box.addView(divider(), params(18))

        box.addView(mono(getString(R.string.tools_system), 9f, ACCENT), params(8))
        box.addView(
            menuItem(getString(R.string.restart_systemui), "↻") {
                setDrawer(false)
                restartSystemUi()
            }, params(8, dp(52))
        )
        box.addView(divider(), params(16))

        box.addView(mono(getString(R.string.tools_backup), 9f, ACCENT), params(8))
        box.addView(
            menuItem(getString(R.string.export_settings), "↑") {
                setDrawer(false)
                exportSettings()
            }, params(8, dp(52))
        )
        box.addView(
            menuItem(getString(R.string.import_settings), "↓") {
                setDrawer(false)
                importSettings()
            }, params(6, dp(52))
        )
        box.addView(divider(), params(16))

        box.addView(mono(getString(R.string.tools_maintenance), 9f, ACCENT), params(8))
        box.addView(
            menuItem(getString(R.string.reset), "↺", ACCENT) {
                setDrawer(false)
                resetAll()
            }, params(8, dp(52))
        )

        return ScrollView(this).apply {
            setBackgroundColor(CARD)
            isVerticalScrollBarEnabled = false
            isClickable = true
            addView(box)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("s_color", current())
        outState.putBoolean("s_gradient", gradient)
        outState.putInt("s_color2", color2)
        outState.putInt("s_gradDir", gradDir)
        outState.putBoolean("s_outline", outline)
        outState.putInt("s_outlineW", outlineW)
        outState.putBoolean("s_glow", glow)
        outState.putInt("s_glowR", glowR)
        outState.putInt("s_opacity", opacity)
        outState.putString("s_font", font)
        outState.putString("s_style", style)
        outState.putBoolean("s_aod", aod)
        outState.putBoolean("s_time", timeColor)
        outState.putBoolean("s_page", onPage && activePage === pageView)
    }
 
    private fun current() = Color.rgb(bars[0]!!.progress, bars[1]!!.progress, bars[2]!!.progress)
 
    private fun hex(c: Int) = String.format("%06X", c and 0xFFFFFF)
 
    /** Задать цвет программно: обновляет ползунки, HEX и предпросмотр. */
    private fun setColor(c: Int, fromHex: Boolean = false) {
        syncing = true
        bars[0]!!.progress = Color.red(c)
        bars[1]!!.progress = Color.green(c)
        bars[2]!!.progress = Color.blue(c)
        if (!fromHex) {
            hexInput.setText(hex(c))
            hexInput.setSelection(hexInput.text.length)
        }
        syncing = false
        refresh()
    }
 
    private fun onSlider() {
        if (syncing) return
        syncing = true
        hexInput.setText(hex(current()))
        hexInput.setSelection(hexInput.text.length)
        syncing = false
        refresh()
    }
 
    private fun look(): Look {
        val d = resources.displayMetrics.density
        val c1 = if (timeColor) TimeColors.at(0) else current()
        val c2 = if (timeColor && gradient) TimeColors.at(240) else color2
        return Look(c1, c2, gradient, gradDir, outline, outlineW * d, glow, glowR * d, opacity)
    }
 
    private fun refresh() {
        clock.update(ClockStyles.byId(style), look())
        for (i in 0..2) values[i]?.text = bars[i]!!.progress.toString()
    }
 
    private fun save(enabled: Boolean) {
        val p = prefs()
        if (p == null) {
            toast(getString(R.string.toast_enable_module))
            return
        }
        p.edit()
            .putBoolean("enabled", enabled)
            .putInt("color", current())
            .putBoolean("gradient", gradient)
            .putInt("color2", color2)
            .putInt("gradDir", gradDir)
            .putBoolean("outline", outline)
            .putInt("outlineW", outlineW)
            .putBoolean("glow", glow)
            .putInt("glowR", glowR)
            .putInt("opacity", opacity)
            .putString("font", font)
            .putString("style", style)
            .putBoolean("aod", aod)
            .putBoolean("timeColor", timeColor)
            .apply()
        toast(getString(if (enabled) R.string.toast_saved else R.string.toast_reset))
    }
 
    /** Сбрасывает цвет и все эффекты, выключает модуль и перерисовывает экран с настройками по умолчанию. */
    private fun resetAll() {
        gradient = false
        color2 = 0xFF0A84FF.toInt()
        gradDir = 2
        outline = false
        outlineW = 2
        glow = false
        glowR = 12
        opacity = 100
        font = "default"
        style = "default"
        aod = false
        timeColor = false
        setColor(Color.WHITE)
        save(false)
        recreate()
    }
 
    // ---------- Резервная копия настроек ----------

    private val reqExport = 7101
    private val reqImport = 7102

    private fun exportSettings() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "nothing-os-plus-settings.json")
        }
        startActivityForResult(i, reqExport)
    }

    private fun importSettings() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(i, reqImport)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            reqExport -> writeBackup(uri)
            reqImport -> readBackup(uri)
        }
    }

    private fun writeBackup(uri: Uri) {
        val p = prefs()
        if (p == null) {
            toast(getString(R.string.toast_enable_module))
            return
        }
        try {
            val data = JSONObject()
            for ((k, v) in p.all) {
                when (v) {
                    is Boolean -> data.put(k, v)
                    is Int -> data.put(k, v)
                    is Long -> data.put(k, v)
                    is String -> data.put(k, v)
                    is Float -> data.put(k, v.toDouble())
                }
            }
            val root = JSONObject()
            root.put("app", "nothing-os-plus")
            root.put("version", 1)
            root.put("settings", data)
            contentResolver.openOutputStream(uri)?.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
            toast(getString(R.string.toast_backup_saved))
        } catch (e: Exception) {
            toast(getString(R.string.toast_backup_error, e.message ?: ""))
        }
    }

    private fun readBackup(uri: Uri) {
        val p = prefs()
        if (p == null) {
            toast(getString(R.string.toast_enable_module))
            return
        }
        try {
            val text = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return
            val root = JSONObject(text)
            if (root.optString("app") != "nothing-os-plus") throw IllegalArgumentException(getString(R.string.err_not_backup))
            val data = root.getJSONObject("settings")
            val ed = p.edit().clear()
            val keys = data.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                when (val v = data.get(k)) {
                    is Boolean -> ed.putBoolean(k, v)
                    is Int -> ed.putInt(k, v)
                    is Long -> if (v >= Int.MIN_VALUE && v <= Int.MAX_VALUE) ed.putInt(k, v.toInt()) else ed.putLong(k, v)
                    is Double -> ed.putFloat(k, v.toFloat())
                    is String -> ed.putString(k, v)
                }
            }
            ed.apply()
            toast(getString(R.string.toast_backup_restored))
            // Перезапускаем экран с нуля, чтобы он прочитал восстановленные настройки
            val again = Intent(this, MainActivity::class.java)
            finish()
            startActivity(again)
        } catch (e: Exception) {
            toast(getString(R.string.toast_backup_error, e.message ?: ""))
        }
    }

    private fun restartSystemUi() {
        try {
            Runtime.getRuntime().exec(arrayOf("su", "-c", "killall com.android.systemui"))
        } catch (e: Exception) {
            toast(getString(R.string.toast_no_root, e.message ?: ""))
        }
    }
 
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
