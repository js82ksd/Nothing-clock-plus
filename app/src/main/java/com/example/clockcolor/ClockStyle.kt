package com.example.clockcolor
 
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Calendar
 
/** Внешний вид, который стиль применяет к своим фигурам. Все размеры в пикселях. */
class Look(
    val color: Int,
    val color2: Int,
    val gradient: Boolean,
    val gradDir: Int,            // 0 = горизонтально, 1 = вертикально, 2 = по диагонали
    val outline: Boolean,
    val outlineWidthPx: Float,
    val glow: Boolean,
    val glowRadiusPx: Float,
    val opacity: Int,            // 5..100
    val plate: Boolean = false,
    val plateOpacity: Int = 78
)
 
/**
 * Свой стиль часов. Один и тот же код рисует и предпросмотр в приложении,
 * и часы на экране блокировки (хук в SystemUI).
 */
interface ClockStyle {
    val id: String
    val title: String
 
    /** hh и mm это уже готовые двузначные строки ("07", "05"). Рисовать нужно строго внутри 0..w, 0..h. */
    fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look)
}
 
object ClockStyles {
    val all: List<ClockStyle> = listOf(
        DotMatrixStyle(),
        PixelStyle(),
        SegmentStyle(),
        AnalogStyle(),
        BinaryStyle(),
        TextStyle("thin", "Тонкий", "sans-serif-thin"),
        TextStyle("bold", "Жирный", "sans-serif-black"),
        TextStyle("rounded", "Rounded", "sans-serif-rounded"),
        TextStyle("mono", "Mono", "monospace"),
        WideTextStyle(),
        StackedTextStyle()
    )
 
    fun byId(id: String): ClockStyle? = all.firstOrNull { it.id == id }
 
    fun timeParts(cal: Calendar, is24: Boolean): Pair<String, String> {
        var hour = if (is24) cal.get(Calendar.HOUR_OF_DAY) else cal.get(Calendar.HOUR)
        if (!is24 && hour == 0) hour = 12
        return "%02d".format(hour) to "%02d".format(cal.get(Calendar.MINUTE))
    }
}
 
/** Общая настройка кисти под Look: цвет, прозрачность, градиент, контур, свечение. Возвращает толщину контура (0 если выключен). */
internal object StyleUtil {
    private val plateFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF111111.toInt() }
    private val plateEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF777777.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
    }

    /** Minimal dark panel behind the clock, matching Nothing's monochrome surfaces. */
    fun drawPlate(canvas: Canvas, w: Int, h: Int, look: Look) {
        if (!look.plate || w <= 0 || h <= 0) return
        val left = w * 0.035f
        val top = h * 0.08f
        val right = w * 0.965f
        val bottom = h * 0.92f
        val radius = minOf(w, h) * 0.12f
        plateFill.alpha = (look.plateOpacity.coerceIn(10, 100) * 2.15f).toInt().coerceIn(0, 220)
        plateEdge.alpha = (look.plateOpacity.coerceIn(10, 100) * 0.55f).toInt().coerceIn(0, 90)
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, plateFill)
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, plateEdge)
    }

    fun configure(
        on: Paint, off: Paint?, look: Look,
        left: Float, top: Float, right: Float, bottom: Float,
        maxStroke: Float
    ): Float {
        val alpha = 255 * look.opacity / 100
        on.color = look.color
        on.alpha = alpha
        on.shader = if (look.gradient) {
            val x1 = if (look.gradDir == 1) left else right
            val y1 = if (look.gradDir == 0) top else bottom
            LinearGradient(left, top, x1, y1, look.color, look.color2, Shader.TileMode.CLAMP)
        } else {
            null
        }
        val ring: Float
        if (look.outline) {
            ring = minOf(look.outlineWidthPx, maxStroke).coerceAtLeast(1f)
            on.style = Paint.Style.STROKE
            on.strokeWidth = ring
        } else {
            ring = 0f
            on.style = Paint.Style.FILL
        }
        if (look.glow) on.setShadowLayer(look.glowRadiusPx, 0f, 0f, look.color) else on.clearShadowLayer()
 
        // Незажжённые элементы: едва заметные, без градиента и свечения
        if (off != null) {
            off.color = look.color
            off.alpha = alpha / 8
            off.style = Paint.Style.FILL
        }
        return ring
    }
}
 
/**
 * Основа для стилей из сетки 5x7 (точки, пиксели).
 * Если область высокая, часы рисуются стопкой (часы над минутами), если широкая, в одну строку.
 */
abstract class GridStyle : ClockStyle {
 
    private val on = Paint(Paint.ANTI_ALIAS_FLAG)
    private val off = Paint(Paint.ANTI_ALIAS_FLAG)
 
    private var cell = 0f
    private var ox = 0f
    private var oy = 0f
    private var ring = 0f
 
    /** Доля клетки, которую занимает фигура (0.38 для точек, 0.44 для пикселей). */
    protected abstract val fill: Float
 
    protected abstract fun drawCell(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint)
 
    private val glyphs = mapOf(
        '0' to arrayOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
        '1' to arrayOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
        '2' to arrayOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
        '3' to arrayOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
        '4' to arrayOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
        '5' to arrayOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
        '6' to arrayOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
        '7' to arrayOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
        '8' to arrayOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
        '9' to arrayOf("01110", "10001", "10001", "01111", "00001", "00010", "01100"),
        ':' to arrayOf("0", "0", "1", "0", "1", "0", "0")
    )
 
    override fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look) {
        if (w <= 0 || h <= 0) return
        val a = hh.padStart(2, '0')
        val b = mm.padStart(2, '0')
 
        // В строку: 5+1+5 + 1 + 1 + 1 + 5+1+5 = 25 колонок, 7 рядов
        // Стопкой: 5+1+5 = 11 колонок, 7 + 2 + 7 = 16 рядов
        val cellRow = minOf(w / 25f, h / 7f)
        val cellStack = minOf(w / 11f, h / 16f)
        val stacked = cellStack > cellRow
        val cols = if (stacked) 11 else 25
        val rows = if (stacked) 16 else 7
        cell = if (stacked) cellStack else cellRow
        ox = (w - cell * cols) / 2f
        oy = (h - cell * rows) / 2f
 
        ring = StyleUtil.configure(on, off, look, ox, oy, ox + cell * cols, oy + cell * rows, cell * 0.3f)
 
        if (stacked) {
            glyph(canvas, a[0], 0, 0)
            glyph(canvas, a[1], 6, 0)
            glyph(canvas, b[0], 0, 9)
            glyph(canvas, b[1], 6, 9)
        } else {
            glyph(canvas, a[0], 0, 0)
            glyph(canvas, a[1], 6, 0)
            glyph(canvas, ':', 12, 0)
            glyph(canvas, b[0], 14, 0)
            glyph(canvas, b[1], 20, 0)
        }
    }
 
    private fun glyph(canvas: Canvas, ch: Char, col0: Int, row0: Int) {
        val g = glyphs[ch] ?: return
        val r = cell * fill
        for (r0 in g.indices) {
            val line = g[r0]
            for (c0 in line.indices) {
                val cx = ox + (col0 + c0 + 0.5f) * cell
                val cy = oy + (row0 + r0 + 0.5f) * cell
                if (line[c0] == '1') {
                    drawCell(canvas, cx, cy, r - ring / 2f, on)
                } else {
                    drawCell(canvas, cx, cy, r * 0.6f, off)
                }
            }
        }
    }
}
 
/** Круглые точки. */
class DotMatrixStyle : GridStyle() {
    override val id = "dotmatrix"
    override val title = "Точки"
    override val fill = 0.38f
 
    override fun drawCell(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        canvas.drawCircle(cx, cy, r, paint)
    }
}
 
/** Квадратные пиксели со слегка скруглёнными углами. */
class PixelStyle : GridStyle() {
    override val id = "pixels"
    override val title = "Пиксели"
    override val fill = 0.44f
 
    override fun drawCell(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        canvas.drawRoundRect(cx - r, cy - r, cx + r, cy + r, r * 0.3f, r * 0.3f, paint)
    }
}
 
/** Семисегментные цифры из скруглённых полос. Незажжённые сегменты едва видны. */
class SegmentStyle : ClockStyle {
 
    override val id = "segments"
    override val title = "Сегменты"
 
    private val on = Paint(Paint.ANTI_ALIAS_FLAG)
    private val off = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
 
    private val segs = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abdeg", '3' to "abcdg", '4' to "bcfg",
        '5' to "acdfg", '6' to "acdefg", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg"
    )
 
    // Размеры в условных единицах: цифра 10 x 18, толщина полосы 2.4, зазор между полосами 0.35
    private val dw = 10f
    private val dh = 18f
    private val t = 2.4f
    private val g = 0.35f
 
    override fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look) {
        if (w <= 0 || h <= 0) return
        val a = hh.padStart(2, '0')
        val b = mm.padStart(2, '0')
 
        // В строку: ширина 54, высота 18. Стопкой: ширина 23, высота 40
        val sRow = minOf(w / 54f, h / 18f)
        val sStack = minOf(w / 23f, h / 40f)
        val stacked = sStack > sRow
        val s = if (stacked) sStack else sRow
        val tw = (if (stacked) 23f else 54f) * s
        val th = (if (stacked) 40f else 18f) * s
        val ox = (w - tw) / 2f
        val oy = (h - th) / 2f
 
        val ring = StyleUtil.configure(on, off, look, ox, oy, ox + tw, oy + th, t * s * 0.4f)
 
        if (stacked) {
            digit(canvas, a[0], ox, oy, s, ring)
            digit(canvas, a[1], ox + 13f * s, oy, s, ring)
            digit(canvas, b[0], ox, oy + 22f * s, s, ring)
            digit(canvas, b[1], ox + 13f * s, oy + 22f * s, s, ring)
        } else {
            digit(canvas, a[0], ox, oy, s, ring)
            digit(canvas, a[1], ox + 13f * s, oy, s, ring)
            colon(canvas, ox + 27f * s, oy, s, ring)
            digit(canvas, b[0], ox + 31f * s, oy, s, ring)
            digit(canvas, b[1], ox + 44f * s, oy, s, ring)
        }
    }
 
    private fun bar(canvas: Canvas, x: Float, y: Float, s: Float, l: Float, tp: Float, r: Float, bt: Float, ring: Float, paint: Paint) {
        rect.set(x + l * s, y + tp * s, x + r * s, y + bt * s)
        if (ring > 0f && paint === on) rect.inset(ring / 2f, ring / 2f)
        val rad = t / 2f * s
        canvas.drawRoundRect(rect, rad, rad, paint)
    }
 
    private fun digit(canvas: Canvas, ch: Char, x: Float, y: Float, s: Float, ring: Float) {
        val lit = segs[ch] ?: ""
        val mid = dh / 2f
        // Горизонтальные: a (верх), g (середина), d (низ). Вертикальные: f, b (верхние), e, c (нижние)
        val hl = t * 0.6f
        val hr = dw - t * 0.6f
        val upTop = t + g
        val upBot = mid - t / 2f - g
        val loTop = mid + t / 2f + g
        val loBot = dh - t - g
        fun p(seg: Char) = if (lit.contains(seg)) on else off
        bar(canvas, x, y, s, hl, 0f, hr, t, ring, p('a'))
        bar(canvas, x, y, s, hl, mid - t / 2f, hr, mid + t / 2f, ring, p('g'))
        bar(canvas, x, y, s, hl, dh - t, hr, dh, ring, p('d'))
        bar(canvas, x, y, s, 0f, upTop, t, upBot, ring, p('f'))
        bar(canvas, x, y, s, dw - t, upTop, dw, upBot, ring, p('b'))
        bar(canvas, x, y, s, 0f, loTop, t, loBot, ring, p('e'))
        bar(canvas, x, y, s, dw - t, loTop, dw, loBot, ring, p('c'))
    }
 
    private fun colon(canvas: Canvas, cx: Float, y: Float, s: Float, ring: Float) {
        val r = t / 2f * s - ring / 2f
        canvas.drawCircle(cx, y + dh * 0.33f * s, r, on)
        canvas.drawCircle(cx, y + dh * 0.67f * s, r, on)
    }
}
 
/** Цифры системным шрифтом (тонким или жирным), размер подбирается под область. */
class TextStyle(
    override val id: String,
    override val title: String,
    private val face: String
) : ClockStyle {
 
    private val on = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val bounds = Rect()
    private val typeface: Typeface by lazy { Typeface.create(face, Typeface.NORMAL) }
 
    override fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look) {
        if (w <= 0 || h <= 0) return
        val a = hh.padStart(2, '0')
        val b = mm.padStart(2, '0')
        val row = "$a:$b"
 
        // Меряем на эталонном размере 100 без эффектов
        on.typeface = typeface
        on.style = Paint.Style.FILL
        on.shader = null
        on.clearShadowLayer()
        on.textSize = 100f
        on.getTextBounds("0123456789", 0, 10, bounds)
        val digitH = bounds.height().toFloat()
        if (digitH <= 0f) return
        val wRow = on.measureText(row)
        val wStack = maxOf(on.measureText(a), on.measureText(b))
 
        // Стопкой: две строки цифр и промежуток в четверть высоты цифры
        val sRow = minOf(w / wRow, h / digitH)
        val sStack = minOf(w / wStack, h / (digitH * 2.25f))
        val stacked = sStack > sRow
        val s = if (stacked) sStack else sRow
        val dh = digitH * s
        val tw = (if (stacked) wStack else wRow) * s
        val th = if (stacked) dh * 2.25f else dh
        val left = (w - tw) / 2f
        val top = (h - th) / 2f
 
        on.textSize = 100f * s
        StyleUtil.configure(on, null, look, left, top, left + tw, top + th, dh * 0.08f)
 
        val cx = w / 2f
        if (stacked) {
            canvas.drawText(a, cx, top + dh, on)
            canvas.drawText(b, cx, top + dh * 2.25f, on)
        } else {
            canvas.drawText(row, cx, top + dh, on)
        }
    }
}
 

/** Широкий стиль с увеличенным расстоянием между символами. */
class WideTextStyle : ClockStyle {
    override val id = "wide"
    override val title = "Wide"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    }
    private val bounds = Rect()

    override fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look) {
        if (w <= 0 || h <= 0) return
        val row = "${hh.padStart(2, '0')}:${mm.padStart(2, '0')}"
        paint.textSize = 100f
        paint.getTextBounds("0123456789", 0, 10, bounds)
        val glyphH = bounds.height().toFloat().coerceAtLeast(1f)
        val tracking = 18f
        val baseWidth = row.sumOf { paint.measureText(it.toString()).toDouble() }.toFloat() + tracking * (row.length - 1)
        val scale = minOf(w * 0.94f / baseWidth, h * 0.78f / glyphH)
        paint.textSize = 100f * scale
        val spacing = tracking * scale
        val width = row.sumOf { paint.measureText(it.toString()).toDouble() }.toFloat() + spacing * (row.length - 1)
        val boundsTop = Rect()
        paint.getTextBounds("0123456789", 0, 10, boundsTop)
        val baseline = (h - boundsTop.height() * scale) / 2f - boundsTop.top * scale
        StyleUtil.configure(paint, null, look, (w - width) / 2f, baseline - glyphH * scale, (w + width) / 2f, baseline, glyphH * scale * 0.08f)
        var x = (w - width) / 2f
        row.forEach { ch ->
            val str = ch.toString()
            canvas.drawText(str, x, baseline, paint)
            x += paint.measureText(str) + spacing
        }
    }
}

/** Две строки времени без разделителя — компактный вертикальный вариант. */
class StackedTextStyle : ClockStyle {
    override val id = "stacked"
    override val title = "Stacked"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val bounds = Rect()

    override fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look) {
        if (w <= 0 || h <= 0) return
        val a = hh.padStart(2, '0')
        val b = mm.padStart(2, '0')
        paint.textSize = 100f
        paint.getTextBounds("0123456789", 0, 10, bounds)
        val digitH = bounds.height().toFloat().coerceAtLeast(1f)
        val sampleW = maxOf(paint.measureText(a), paint.measureText(b))
        val scale = minOf(w * 0.88f / sampleW, h * 0.38f / digitH)
        paint.textSize = 100f * scale
        val gap = digitH * scale * 0.22f
        val total = digitH * scale * 2f + gap
        val top = (h - total) / 2f
        StyleUtil.configure(paint, null, look, w * 0.08f, top, w * 0.92f, top + total, digitH * scale * 0.08f)
        canvas.drawText(a, w / 2f, top + digitH * scale, paint)
        canvas.drawText(b, w / 2f, top + digitH * scale * 2f + gap, paint)
    }
}

/** Цвет в зависимости от времени суток: ночь, рассвет, день, закат. Плавно переходит между опорными точками. */
object TimeColors {
    private val stops = listOf(
        0 to 0xFF5B6CFF.toInt(),      // 00:00 ночь
        330 to 0xFFFF7A59.toInt(),    // 05:30 рассвет
        480 to 0xFFFFD60A.toInt(),    // 08:00 утро
        720 to 0xFFFFFFFF.toInt(),    // 12:00 день
        1020 to 0xFFFFB347.toInt(),   // 17:00 золотой час
        1170 to 0xFFFF5E8A.toInt(),   // 19:30 закат
        1320 to 0xFF8E6CFF.toInt(),   // 22:00 вечер
        1440 to 0xFF5B6CFF.toInt()    // 24:00 = 00:00
    )

    private fun lerp(a: Int, b: Int, f: Float): Int = (a + (b - a) * f).toInt().coerceIn(0, 255)

    /** Цвет для текущего времени, сдвинутого на offsetMinutes (для второго цвета градиента). */
    fun at(offsetMinutes: Int = 0): Int {
        val cal = Calendar.getInstance()
        val t = (((cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE) + offsetMinutes) % 1440) + 1440) % 1440
        var i = 0
        while (i < stops.size - 2 && t >= stops[i + 1].first) i++
        val t0 = stops[i].first
        val c0 = stops[i].second
        val t1 = stops[i + 1].first
        val c1 = stops[i + 1].second
        val f = if (t1 == t0) 0f else (t - t0).toFloat() / (t1 - t0)
        return Color.rgb(
            lerp(Color.red(c0), Color.red(c1), f),
            lerp(Color.green(c0), Color.green(c1), f),
            lerp(Color.blue(c0), Color.blue(c1), f)
        )
    }
}

/** Аналоговые часы: циферблат из точек и две стрелки. */
class AnalogStyle : ClockStyle {

    override val id = "analog"
    override val title = "Стрелки"

    private val on = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look) {
        if (w <= 0 || h <= 0) return
        val hour = (hh.toIntOrNull() ?: 0) % 12
        val minute = mm.toIntOrNull() ?: 0

        val cx = w / 2f
        val cy = h / 2f
        val radius = minOf(w, h) / 2f * 0.92f
        StyleUtil.configure(on, null, look, cx - radius, cy - radius, cx + radius, cy + radius, radius * 0.05f)

        // Метки часов: по четвертям крупнее
        on.style = Paint.Style.FILL
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0 - 90.0)
            val big = i % 3 == 0
            val r = radius * (if (big) 0.055f else 0.032f)
            val d = radius * 0.9f
            canvas.drawCircle(cx + (Math.cos(a) * d).toFloat(), cy + (Math.sin(a) * d).toFloat(), r, on)
        }

        // Стрелки
        on.style = Paint.Style.STROKE
        on.strokeCap = Paint.Cap.ROUND
        val aMin = Math.toRadians(minute * 6.0 - 90.0)
        val aHour = Math.toRadians((hour + minute / 60.0) * 30.0 - 90.0)
        on.strokeWidth = radius * 0.05f
        canvas.drawLine(
            cx, cy,
            cx + (Math.cos(aMin) * radius * 0.7f).toFloat(), cy + (Math.sin(aMin) * radius * 0.7f).toFloat(), on
        )
        on.strokeWidth = radius * 0.075f
        canvas.drawLine(
            cx, cy,
            cx + (Math.cos(aHour) * radius * 0.45f).toFloat(), cy + (Math.sin(aHour) * radius * 0.45f).toFloat(), on
        )
        on.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, radius * 0.06f, on)
    }
}

/** Двоично-десятичные часы: четыре колонки точек, каждая цифра записана битами (8-4-2-1). */
class BinaryStyle : ClockStyle {

    override val id = "binary"
    override val title = "Двоичные"

    private val on = Paint(Paint.ANTI_ALIAS_FLAG)
    private val off = Paint(Paint.ANTI_ALIAS_FLAG)

    // Положение колонок в клетках: часы (десятки, единицы), промежуток, минуты (десятки, единицы)
    private val colX = floatArrayOf(0f, 1f, 2.5f, 3.5f)
    // Сколько нижних битов у колонки: десятки часов 2, единицы 4, десятки минут 3, единицы 4
    private val bits = intArrayOf(2, 4, 3, 4)

    override fun draw(canvas: Canvas, w: Int, h: Int, hh: String, mm: String, look: Look) {
        if (w <= 0 || h <= 0) return
        val a = hh.padStart(2, '0')
        val b = mm.padStart(2, '0')
        val digits = intArrayOf(
            a[0] - '0', a[1] - '0', b[0] - '0', b[1] - '0'
        )

        val cell = minOf(w / 4.5f, h / 4f)
        val ox = (w - cell * 4.5f) / 2f
        val oy = (h - cell * 4f) / 2f
        val ring = StyleUtil.configure(on, off, look, ox, oy, ox + cell * 4.5f, oy + cell * 4f, cell * 0.25f)
        val r = cell * 0.32f

        for (col in 0 until 4) {
            val d = digits[col].coerceIn(0, 9)
            for (row in 0 until 4) {
                val bit = 3 - row              // верхний ряд = вес 8
                if (bit >= bits[col]) continue // у этой колонки таких битов нет
                val cx = ox + (colX[col] + 0.5f) * cell
                val cy = oy + (row + 0.5f) * cell
                if ((d shr bit) and 1 == 1) {
                    canvas.drawCircle(cx, cy, r - ring / 2f, on)
                } else {
                    canvas.drawCircle(cx, cy, r * 0.5f, off)
                }
            }
        }
    }
}
