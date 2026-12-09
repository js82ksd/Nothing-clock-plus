package com.example.clockcolor
 
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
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
    val opacity: Int             // 5..100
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
    val all: List<ClockStyle> = listOf(DotMatrixStyle())
 
    fun byId(id: String): ClockStyle? = all.firstOrNull { it.id == id }
 
    fun timeParts(cal: Calendar, is24: Boolean): Pair<String, String> {
        var hour = if (is24) cal.get(Calendar.HOUR_OF_DAY) else cal.get(Calendar.HOUR)
        if (!is24 && hour == 0) hour = 12
        return "%02d".format(hour) to "%02d".format(cal.get(Calendar.MINUTE))
    }
}
 
/**
 * Точечный стиль: цифры из отдельных круглых точек (матрица 5x7).
 * Если область высокая, часы рисуются стопкой (часы над минутами), если широкая, в одну строку.
 * Незажжённые точки показаны едва заметными.
 */
class DotMatrixStyle : ClockStyle {
 
    override val id = "dotmatrix"
    override val title = "Точки"
 
    private val on = Paint(Paint.ANTI_ALIAS_FLAG)
    private val off = Paint(Paint.ANTI_ALIAS_FLAG)
 
    private var cell = 0f
    private var ox = 0f
    private var oy = 0f
    private var ringWidth = 0f
 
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
 
        configure(cols, rows, look)
 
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
 
    private fun configure(cols: Int, rows: Int, look: Look) {
        val alpha = 255 * look.opacity / 100
 
        on.color = look.color
        on.alpha = alpha
        on.shader = if (look.gradient) {
            val x1 = if (look.gradDir == 1) ox else ox + cell * cols
            val y1 = if (look.gradDir == 0) oy else oy + cell * rows
            LinearGradient(ox, oy, x1, y1, look.color, look.color2, Shader.TileMode.CLAMP)
        } else {
            null
        }
        if (look.outline) {
            ringWidth = minOf(look.outlineWidthPx, cell * 0.3f).coerceAtLeast(1f)
            on.style = Paint.Style.STROKE
            on.strokeWidth = ringWidth
        } else {
            ringWidth = 0f
            on.style = Paint.Style.FILL
        }
        if (look.glow) on.setShadowLayer(look.glowRadiusPx, 0f, 0f, look.color) else on.clearShadowLayer()
 
        // Незажжённые точки: едва заметные, без градиента и свечения
        off.color = look.color
        off.alpha = alpha / 8
        off.style = Paint.Style.FILL
    }
 
    private fun glyph(canvas: Canvas, ch: Char, col0: Int, row0: Int) {
        val g = glyphs[ch] ?: return
        val r = cell * 0.38f
        for (r0 in g.indices) {
            val line = g[r0]
            for (c0 in line.indices) {
                val cx = ox + (col0 + c0 + 0.5f) * cell
                val cy = oy + (row0 + r0 + 0.5f) * cell
                if (line[c0] == '1') {
                    canvas.drawCircle(cx, cy, r - ringWidth / 2f, on)
                } else {
                    canvas.drawCircle(cx, cy, r * 0.6f, off)
                }
            }
        }
    }
}
 
