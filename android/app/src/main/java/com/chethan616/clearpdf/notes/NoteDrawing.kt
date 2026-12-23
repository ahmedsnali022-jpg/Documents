package com.chethan616.clearpdf.notes

import org.json.JSONArray
import org.json.JSONObject

/**
 * What he draws with. A pen and a marker lay a line under his finger, a line, a rectangle, an oval
 * and an arrow are drawn from where he started to where he let go, and the eraser and the lasso are
 * not strokes at all: they act on what is already on the page.
 */
enum class DrawTool { Pen, Marker, Eraser, Lasso, Line, Rect, Oval, Arrow }

/** What the eraser takes: a whole stroke it touches, or the part of the page he rubbed over. */
enum class EraseMode { Stroke, Area }

/**
 * One stroke on a drawing note: the tool that made it, its colour and width, and the points it runs
 * through as flat pairs (x0, y0, x1, y1 ...) in the page's own units. A shape keeps only its two
 * ends, because where it started and where it ended is all it is.
 */
data class DrawStroke(
    val tool: DrawTool,
    val colour: Int,
    val width: Float,
    val points: List<Float>,
    /** A shape drawn solid rather than as an outline. */
    val filled: Boolean = false,
) {
    /** Left, top, right, bottom, with the stroke's own width allowed for. */
    fun bounds(): FloatArray {
        if (points.size < 2) return floatArrayOf(0f, 0f, 0f, 0f)
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        var i = 0
        while (i + 1 < points.size) {
            val x = points[i]
            val y = points[i + 1]
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
            i += 2
        }
        val half = width / 2f
        return floatArrayOf(l - half, t - half, r + half, b + half)
    }

    /** The same stroke, moved across the page. */
    fun moved(dx: Float, dy: Float): DrawStroke {
        val out = ArrayList<Float>(points.size)
        var i = 0
        while (i + 1 < points.size) {
            out += points[i] + dx
            out += points[i + 1] + dy
            i += 2
        }
        return copy(points = out)
    }

    /** Whether a point falls on it, within [slack] of its line. */
    fun touches(x: Float, y: Float, slack: Float): Boolean {
        val box = bounds()
        if (x < box[0] - slack || x > box[2] + slack || y < box[1] - slack || y > box[3] + slack) return false
        if (points.size < 4) {
            val dx = if (points.size >= 2) x - points[0] else 0f
            val dy = if (points.size >= 2) y - points[1] else 0f
            return dx * dx + dy * dy <= (width / 2f + slack) * (width / 2f + slack)
        }
        var i = 0
        while (i + 3 < points.size) {
            if (segmentDistance(x, y, points[i], points[i + 1], points[i + 2], points[i + 3]) <= width / 2f + slack) return true
            i += 2
        }
        return false
    }
}

/** How far a point is from the line between two points. */
internal fun segmentDistance(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x2 - x1
    val dy = y2 - y1
    if (dx == 0f && dy == 0f) {
        val ax = px - x1
        val ay = py - y1
        return kotlin.math.sqrt(ax * ax + ay * ay)
    }
    val t = (((px - x1) * dx + (py - y1) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
    val cx = x1 + t * dx
    val cy = y1 + t * dy
    val ax = px - cx
    val ay = py - cy
    return kotlin.math.sqrt(ax * ax + ay * ay)
}

/** A drawing note's strokes as the note's own text, so they live in the note like its words do. */
internal fun drawStrokesToText(strokes: List<DrawStroke>): String {
    val out = JSONArray()
    for (s in strokes) {
        val o = JSONObject()
        o.put("t", s.tool.name)
        o.put("c", s.colour)
        o.put("w", s.width.toDouble())
        o.put("f", s.filled)
        val p = JSONArray()
        for (v in s.points) p.put(v.toDouble())
        o.put("p", p)
        out.put(o)
    }
    return out.toString()
}

internal fun drawStrokesFromText(text: String): List<DrawStroke> {
    if (text.isBlank()) return emptyList()
    val out = ArrayList<DrawStroke>()
    val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
    for (i in 0 until array.length()) {
        val o = array.optJSONObject(i) ?: continue
        val p = o.optJSONArray("p") ?: continue
        val points = ArrayList<Float>(p.length())
        for (j in 0 until p.length()) points += p.optDouble(j).toFloat()
        if (points.size < 2) continue
        out += DrawStroke(
            tool = runCatching { DrawTool.valueOf(o.optString("t")) }.getOrDefault(DrawTool.Pen),
            colour = o.optInt("c"),
            width = o.optDouble("w", 3.0).toFloat(),
            points = points,
            filled = o.optBoolean("f"),
        )
    }
    return out
}

/** The colours the drawing bar offers, with the ones he used last kept in front of them. */
internal val DrawColours = listOf(
    0xFF172033.toInt(),
    0xFFE5484D.toInt(),
    0xFFF76B15.toInt(),
    0xFFF5C518.toInt(),
    0xFF30A46C.toInt(),
    0xFF0EA5E9.toInt(),
    0xFF6E56CF.toInt(),
    0xFFD6409F.toInt(),
    0xFFFFFFFF.toInt(),
)

/** The widths a pen or a marker can lay, in the page's units. */
internal val DrawWidths = listOf(1.5f, 3f, 6f, 12f)
