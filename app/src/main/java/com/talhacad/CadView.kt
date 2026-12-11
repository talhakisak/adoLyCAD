package com.talhacad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.hypot

class CadView(context: Context) : View(context) {
    enum class Tool { SELECT, LINE, CIRCLE, RECT, DELETE }
    private sealed class Shape {
        data class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : Shape()
        data class Circle(val x: Float, val y: Float, val r: Float) : Shape()
        data class Rect(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : Shape()
    }

    private val shapes = mutableListOf<Shape>()
    private val undoStack = mutableListOf<List<Shape>>()
    private var tool = Tool.LINE
    private var startX = 0f
    private var startY = 0f
    private var currentX = 0f
    private var currentY = 0f
    private var dragging = false
    private var selected = -1

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(226, 231, 237)
        strokeWidth = 1f
    }
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(30, 90, 150)
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }
    private val selectedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(230, 105, 35)
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }
    private val previewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(40, 145, 95)
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.DKGRAY
        textSize = 26f
    }

    fun setTool(newTool: Tool) {
        tool = newTool
        selected = -1
        invalidate()
    }

    fun clear() {
        if (shapes.isNotEmpty()) {
            saveUndo()
            shapes.clear()
        }
        selected = -1
        invalidate()
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            shapes.clear()
            shapes.addAll(undoStack.removeAt(undoStack.lastIndex))
            selected = -1
            invalidate()
        }
    }

    private fun saveUndo() {
        undoStack.add(shapes.toList())
        if (undoStack.size > 30) undoStack.removeAt(0)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.WHITE)
        val step = 48f
        var x = 0f
        while (x < width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
            x += step
        }
        var y = 0f
        while (y < height) {
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
            y += step
        }
        canvas.drawLine(width / 2f, 0f, width / 2f, height.toFloat(), gridPaint)
        canvas.drawLine(0f, height / 2f, width.toFloat(), height / 2f, gridPaint)

        shapes.forEachIndexed { index, shape ->
            drawShape(canvas, shape, if (index == selected) selectedPaint else shapePaint)
        }
        if (dragging && tool in listOf(Tool.LINE, Tool.CIRCLE, Tool.RECT)) {
            drawShape(canvas, makeShape(), previewPaint)
        }
        canvas.drawText("Ölçek: 1 ekran birimi ≈ 1 çizim birimi", 18f, height - 22f, textPaint)
    }

    private fun makeShape(): Shape {
        return when (tool) {
            Tool.CIRCLE -> Shape.Circle(startX, startY, hypot(currentX - startX, currentY - startY))
            Tool.RECT -> Shape.Rect(startX, startY, currentX, currentY)
            else -> Shape.Line(startX, startY, currentX, currentY)
        }
    }

    private fun drawShape(canvas: Canvas, shape: Shape, paint: Paint) {
        when (shape) {
            is Shape.Line -> canvas.drawLine(shape.x1, shape.y1, shape.x2, shape.y2, paint)
            is Shape.Circle -> canvas.drawCircle(shape.x, shape.y, shape.r, paint)
            is Shape.Rect -> canvas.drawRect(
                minOf(shape.x1, shape.x2), minOf(shape.y1, shape.y2),
                maxOf(shape.x1, shape.x2), maxOf(shape.y1, shape.y2), paint
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val px = event.x
        val py = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = px
                startY = py
                currentX = px
                currentY = py
                dragging = true
                if (tool == Tool.DELETE || tool == Tool.SELECT) {
                    val hit = hitTest(px, py)
                    selected = hit
                    if (tool == Tool.DELETE && hit >= 0) {
                        saveUndo()
                        shapes.removeAt(hit)
                        selected = -1
                    }
                    dragging = false
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                currentX = px
                currentY = py
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                currentX = px
                currentY = py
                if (dragging && tool in listOf(Tool.LINE, Tool.CIRCLE, Tool.RECT)) {
                    saveUndo()
                    val shape = makeShape()
                    val valid = when (shape) {
                        is Shape.Line -> hypot(shape.x2 - shape.x1, shape.y2 - shape.y1) > 4f
                        is Shape.Circle -> shape.r > 4f
                        is Shape.Rect -> hypot(shape.x2 - shape.x1, shape.y2 - shape.y1) > 4f
                    }
                    if (valid) shapes.add(shape)
                }
                dragging = false
                invalidate()
                return true
            }
        }
        return true
    }

    private fun hitTest(x: Float, y: Float): Int {
        for (i in shapes.indices.reversed()) {
            val s = shapes[i]
            val hit = when (s) {
                is Shape.Line -> distanceToSegment(x, y, s.x1, s.y1, s.x2, s.y2) < 22f
                is Shape.Circle -> kotlin.math.abs(hypot(x - s.x, y - s.y) - s.r) < 22f
                is Shape.Rect -> {
                    val l = minOf(s.x1, s.x2); val r = maxOf(s.x1, s.x2)
                    val t = minOf(s.y1, s.y2); val b = maxOf(s.y1, s.y2)
                    x in (l - 18f)..(r + 18f) && y in (t - 18f)..(b + 18f)
                }
            }
            if (hit) return i
        }
        return -1
    }

    private fun distanceToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x2 - x1; val dy = y2 - y1
        if (dx == 0f && dy == 0f) return hypot(px - x1, py - y1)
        val t = (((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
    }

    fun toDxf(): String {
        val out = StringBuilder()
        fun pair(code: Int, value: Any) { out.append(code).append("\n").append(value).append("\n") }
        fun n(v: Float) = String.format(Locale.US, "%.3f", v)
        pair(0, "SECTION"); pair(2, "ENTITIES")
        for (shape in shapes) {
            when (shape) {
                is Shape.Line -> {
                    pair(0, "LINE"); pair(8, "0")
                    pair(10, n(shape.x1)); pair(20, n(height - shape.y1))
                    pair(30, "0.0"); pair(11, n(shape.x2)); pair(21, n(height - shape.y2)); pair(31, "0.0")
                }
                is Shape.Circle -> {
                    pair(0, "CIRCLE"); pair(8, "0")
                    pair(10, n(shape.x)); pair(20, n(height - shape.y)); pair(30, "0.0"); pair(40, n(shape.r))
                }
                is Shape.Rect -> {
                    val l = minOf(shape.x1, shape.x2); val r = maxOf(shape.x1, shape.x2)
                    val t = minOf(shape.y1, shape.y2); val b = maxOf(shape.y1, shape.y2)
                    val pts = listOf(l to b, r to b, r to t, l to t, l to b)
                    for (i in 0 until 4) {
                        val a = pts[i]; val z = pts[i + 1]
                        pair(0, "LINE"); pair(8, "0")
                        pair(10, n(a.first)); pair(20, n(height - a.second)); pair(30, "0.0")
                        pair(11, n(z.first)); pair(21, n(height - z.second)); pair(31, "0.0")
                    }
                }
            }
        }
        pair(0, "ENDSEC"); pair(0, "EOF")
        return out.toString()
    }
}
