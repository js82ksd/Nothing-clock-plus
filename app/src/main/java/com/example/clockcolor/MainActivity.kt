package com.example.clockcolor
 
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
 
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
        "default" to "Стандарт",
        "thin" to "Тонкий",
        "light" to "Лёгкий",
        "condensed" to "Узкий",
        "mono" to "Моно",
        "serif" to "Serif"
    )
 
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
        }
 
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(56), dp(24), dp(32))
        }
 
        // Шапка
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(
            View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ACCENT)
                }
            },
            LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(12) }
        )
        header.addView(mono("Nothing clock+", 14f, TEXT))
        root.addView(header, params())
        root.addView(
            mono(
                if (p != null) "Модуль активен" else "Включите модуль в LSPosed",
                11f,
                if (p != null) MUTED else ACCENT
            ),
            params(6)
        )
        root.addView(
            TextView(this).apply {
                text = "Цвет часов"
                textSize = 32f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(TEXT)
            },
            params(28)
        )
 
        // Предпросмотр
        clock = StylePreviewView(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 28, LINE, 1)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        card.addView(mono("Предпросмотр", 10f, MUTED))
        card.addView(clock, params(16, dp(120)))
        root.addView(card, params(24))
 
        // HEX
        root.addView(mono("HEX", 10f, MUTED), params(28))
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
        root.addView(mono("RGB", 10f, MUTED), params(24))
        val labels = arrayOf("R", "G", "B")
        val tints = intArrayOf(0xFFFF5252.toInt(), 0xFF4CE08A.toInt(), 0xFF5B9BFF.toInt())
        val init = intArrayOf(Color.red(saved), Color.green(saved), Color.blue(saved))
 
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
        root.addView(mono("Палитра", 10f, MUTED), params(24))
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
        root.addView(mono("Стиль часов", 10f, MUTED), params(32))
        val styleOptions = listOf("default" to "Стандарт") + ClockStyles.all.map { it.id to it.title }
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
            toggle("Свой стиль на AOD", aod) { aod = it },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        )
 
        // ---------- Эффекты ----------
        root.addView(mono("Эффекты", 10f, MUTED), params(32))
 
        // Градиент: второй цвет и направление
        val gradBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = vis(gradient)
        }
        gradBox.addView(mono("Второй цвет", 10f, MUTED), params(4))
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
        gradBox.addView(mono("Направление", 10f, MUTED), params(16))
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
            toggle("Градиент", gradient) {
                gradient = it
                gradBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        )
        root.addView(gradBox, params())
 
        // Контур
        val outlineBox = seekRow("Толщина", 1, 8, outlineW) {
            outlineW = it
            refresh()
        }
        outlineBox.visibility = vis(outline)
        root.addView(
            toggle("Контур (пустые цифры)", outline) {
                outline = it
                outlineBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(16) }
        )
        root.addView(outlineBox, params(4))
 
        // Свечение
        val glowBox = seekRow("Радиус", 2, 40, glowR) {
            glowR = it
            refresh()
        }
        glowBox.visibility = vis(glow)
        root.addView(
            toggle("Свечение", glow) {
                glow = it
                glowBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(16) }
        )
        root.addView(glowBox, params(4))
 
        // Прозрачность
        root.addView(
            seekRow("Прозрачн.", 10, 100, opacity) {
                opacity = it
                refresh()
            },
            params(16)
        )
 
        // Шрифт
        root.addView(mono("Шрифт (только для стандартных часов)", 10f, MUTED), params(20))
        val fontRow = LinearLayout(this)
        val fontChips = fonts.map { (_, label) ->
            chip(label).also { fontRow.addView(it, chipParams()) }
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
 
        // Кнопки
        root.addView(pill("Применить", filled = true) { save(true) }, params(32, dp(56)))
        root.addView(pill("Сбросить", filled = false) { resetAll() }, params(10, dp(56)))
        root.addView(
            pill("Перезапустить SystemUI (root)", filled = false, muted = true) { restartSystemUi() },
            params(10, dp(56))
        )
 
        setContentView(ScrollView(this).apply {
            setBackgroundColor(BG)
            isVerticalScrollBarEnabled = false
            addView(root)
        })
        setColor(saved)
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
        return Look(current(), color2, gradient, gradDir, outline, outlineW * d, glow, glowR * d, opacity)
    }
 
    private fun refresh() {
        clock.update(ClockStyles.byId(style), look())
        for (i in 0..2) values[i]?.text = bars[i]!!.progress.toString()
    }
 
    private fun save(enabled: Boolean) {
        val p = prefs()
        if (p == null) {
            toast("Включите модуль в LSPosed и перезапустите приложение")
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
            .apply()
        toast(if (enabled) "Сохранено. Перезапустите SystemUI или заблокируйте экран" else "Сброшено")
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
        setColor(Color.WHITE)
        save(false)
        recreate()
    }
 
    private fun restartSystemUi() {
        try {
            Runtime.getRuntime().exec(arrayOf("su", "-c", "killall com.android.systemui"))
        } catch (e: Exception) {
            toast("Нет root-доступа: ${e.message}")
        }
    }
 
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
 package com.example.clockcolor
 
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
 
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
        "default" to "Стандарт",
        "thin" to "Тонкий",
        "light" to "Лёгкий",
        "condensed" to "Узкий",
        "mono" to "Моно",
        "serif" to "Serif"
    )
 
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
        }
 
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(56), dp(24), dp(32))
        }
 
        // Шапка
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(
            View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ACCENT)
                }
            },
            LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(12) }
        )
        header.addView(mono("Nothing clock+", 14f, TEXT))
        root.addView(header, params())
        root.addView(
            mono(
                if (p != null) "Модуль активен" else "Включите модуль в LSPosed",
                11f,
                if (p != null) MUTED else ACCENT
            ),
            params(6)
        )
        root.addView(
            TextView(this).apply {
                text = "Цвет часов"
                textSize = 32f
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                setTextColor(TEXT)
            },
            params(28)
        )
 
        // Предпросмотр
        clock = StylePreviewView(this)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(CARD, 28, LINE, 1)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        card.addView(mono("Предпросмотр", 10f, MUTED))
        card.addView(clock, params(16, dp(120)))
        root.addView(card, params(24))
 
        // HEX
        root.addView(mono("HEX", 10f, MUTED), params(28))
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
        root.addView(mono("RGB", 10f, MUTED), params(24))
        val labels = arrayOf("R", "G", "B")
        val tints = intArrayOf(0xFFFF5252.toInt(), 0xFF4CE08A.toInt(), 0xFF5B9BFF.toInt())
        val init = intArrayOf(Color.red(saved), Color.green(saved), Color.blue(saved))
 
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
        root.addView(mono("Палитра", 10f, MUTED), params(24))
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
        root.addView(mono("Стиль часов", 10f, MUTED), params(32))
        val styleOptions = listOf("default" to "Стандарт") + ClockStyles.all.map { it.id to it.title }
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
 
        // ---------- Эффекты ----------
        root.addView(mono("Эффекты", 10f, MUTED), params(32))
 
        // Градиент: второй цвет и направление
        val gradBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = vis(gradient)
        }
        gradBox.addView(mono("Второй цвет", 10f, MUTED), params(4))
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
        gradBox.addView(mono("Направление", 10f, MUTED), params(16))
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
            toggle("Градиент", gradient) {
                gradient = it
                gradBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(12) }
        )
        root.addView(gradBox, params())
 
        // Контур
        val outlineBox = seekRow("Толщина", 1, 8, outlineW) {
            outlineW = it
            refresh()
        }
        outlineBox.visibility = vis(outline)
        root.addView(
            toggle("Контур (пустые цифры)", outline) {
                outline = it
                outlineBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(16) }
        )
        root.addView(outlineBox, params(4))
 
        // Свечение
        val glowBox = seekRow("Радиус", 2, 40, glowR) {
            glowR = it
            refresh()
        }
        glowBox.visibility = vis(glow)
        root.addView(
            toggle("Свечение", glow) {
                glow = it
                glowBox.visibility = vis(it)
                refresh()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(16) }
        )
        root.addView(glowBox, params(4))
 
        // Прозрачность
        root.addView(
            seekRow("Прозрачн.", 10, 100, opacity) {
                opacity = it
                refresh()
            },
            params(16)
        )
 
        // Шрифт
        root.addView(mono("Шрифт (только для стандартных часов)", 10f, MUTED), params(20))
        val fontRow = LinearLayout(this)
        val fontChips = fonts.map { (_, label) ->
            chip(label).also { fontRow.addView(it, chipParams()) }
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
 
        // Кнопки
        root.addView(pill("Применить", filled = true) { save(true) }, params(32, dp(56)))
        root.addView(pill("Сбросить", filled = false) { resetAll() }, params(10, dp(56)))
        root.addView(
            pill("Перезапустить SystemUI (root)", filled = false, muted = true) { restartSystemUi() },
            params(10, dp(56))
        )
 
        setContentView(ScrollView(this).apply {
            setBackgroundColor(BG)
            isVerticalScrollBarEnabled = false
            addView(root)
        })
        setColor(saved)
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
        return Look(current(), color2, gradient, gradDir, outline, outlineW * d, glow, glowR * d, opacity)
    }
 
    private fun refresh() {
        clock.update(ClockStyles.byId(style), look())
        for (i in 0..2) values[i]?.text = bars[i]!!.progress.toString()
    }
 
    private fun save(enabled: Boolean) {
        val p = prefs()
        if (p == null) {
            toast("Включите модуль в LSPosed и перезапустите приложение")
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
            .apply()
        toast(if (enabled) "Сохранено. Перезапустите SystemUI или заблокируйте экран" else "Сброшено")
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
        setColor(Color.WHITE)
        save(false)
        recreate()
    }
 
    private fun restartSystemUi() {
        try {
            Runtime.getRuntime().exec(arrayOf("su", "-c", "killall com.android.systemui"))
        } catch (e: Exception) {
            toast("Нет root-доступа: ${e.message}")
        }
    }
 
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
 
