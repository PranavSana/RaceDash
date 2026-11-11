package com.sana.racedash.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.sana.racedash.ConstructorBrand
import com.sana.racedash.data.CircuitPaths

/** Original bounded illustrations only; names, results and actions remain native widget views. */
internal object WidgetArtwork {
    private val cache = LruCache<String, Bitmap>(24)

    @Synchronized private fun graphic(key: String, width: Int, height: Int, draw: (Canvas, Paint) -> Unit): Bitmap {
        cache.get(key)?.let { return it }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG))
            cache.put(key, it)
        }
    }

    fun identity(color: Color, light: Boolean): Bitmap = graphic("identity:$color:$light", 200, 280) { canvas, paint ->
        paint.color = color.toArgb()
        paint.alpha = if (light) 35 else 45
        canvas.drawPath(Path().apply { moveTo(90f, 0f); lineTo(200f, 0f); lineTo(200f, 170f); lineTo(0f, 280f); lineTo(0f, 210f); lineTo(140f, 130f); close() }, paint)
        paint.alpha = 160
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        for (i in 0..4) canvas.drawLine(-40f, 40f + i * 14, 240f, 200f + i * 14, paint)
        paint.style = Paint.Style.FILL
        paint.alpha = 255
        canvas.drawRect(16f, 20f, 57f, 25f, paint)
        canvas.drawRect(16f, 255f, 24f, 263f, paint)
        canvas.drawRect(29f, 255f, 37f, 263f, paint)
    }

    fun circuit(context: Context, venue: String, color: Color): Bitmap? {
        val key = when (venue.trim().lowercase(java.util.Locale.ROOT)) {
            "monaco", "circuit de monaco" -> "Monte Carlo"
            "las vegas strip circuit" -> "Las Vegas"
            "suzuka circuit" -> "Suzuka"
            "silverstone circuit" -> "Silverstone"
            "autodromo nazionale monza" -> "Monza"
            else -> venue.trim()
        }
        val points = runCatching { CircuitPaths.load(context)[key] }.getOrNull().orEmpty()
        if (points.size < 3) return null
        return graphic("circuit:$key:$color", 360, 168) { canvas, paint ->
            val left = points.minOf { it.x }
            val top = points.minOf { it.y }
            val width = points.maxOf { it.x } - left
            val height = points.maxOf { it.y } - top
            val scale = minOf(332f / width.coerceAtLeast(.01f), 140f / height.coerceAtLeast(.01f))
            val path = Path()
            points.forEachIndexed { index, point ->
                val x = (point.x - left) * scale + (360 - width * scale) / 2
                val y = (point.y - top) * scale + (168 - height * scale) / 2
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            paint.color = color.toArgb()
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(path, paint)
        }
    }

    fun portrait(context: Context, canonicalId: String): Int =
        drawable(context, "widget_portrait_" + canonicalId.replace('-', '_'))

    fun logo(context: Context, canonicalId: String): Int =
        drawable(context, "widget_logo_" + ConstructorBrand.resolve(canonicalId).id)

    private fun drawable(context: Context, name: String): Int =
        context.resources.getIdentifier(name, "drawable", context.packageName)

    fun progress(completed: List<Boolean>, color: Color, light: Boolean): Bitmap =
        graphic("progress:$completed:$color:$light", 600, 56) { canvas, paint ->
            val step = 600f / completed.size.coerceAtLeast(1)
            completed.forEachIndexed { index, done ->
                paint.color = if (done) color.toArgb() else if (light) 0xFFE0E0E5.toInt() else 0xFF44454B.toInt()
                val x = index * step
                canvas.drawRoundRect(RectF(x, 4f, x + step * .67f, 52f), 4f, 4f, paint)
            }
        }

    fun timeline(points: List<WidgetTimelinePoint>, color: Color, light: Boolean): Bitmap =
        graphic("timeline:$points:$color:$light", 600, 150) { canvas, paint ->
            val max = points.mapNotNull { it.points?.toDoubleOrNull() }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
            val step = 600f / points.size.coerceAtLeast(1)
            paint.strokeWidth = 1f
            paint.color = if (light) 0xFFE0E0E5.toInt() else 0xFF44454B.toInt()
            for (i in 0..3) canvas.drawLine(0f, 10f + i * 44, 600f, 10f + i * 44, paint)
            points.forEachIndexed { index, point ->
                val x = index * step + 2
                val width = (step - 5).coerceAtLeast(1f)
                val value = point.points?.toDoubleOrNull()
                if (value != null && point.completed) {
                    paint.color = color.toArgb()
                    val height = (value / max * 130).toFloat().coerceAtLeast(2f)
                    canvas.drawRoundRect(RectF(x, 144 - height, x + width, 144f), 2f, 2f, paint)
                } else {
                    paint.color = if (light) 0xFF777780.toInt() else 0xFFB9BAC2.toInt()
                    paint.style = Paint.Style.STROKE
                    canvas.drawRoundRect(RectF(x, 138f, x + width, 144f), 2f, 2f, paint)
                    paint.style = Paint.Style.FILL
                }
            }
        }
}
