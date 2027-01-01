package dev.ahmedashraaff.daftar.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.ui.Arc
import dev.ahmedashraaff.daftar.ui.image
import kotlin.math.ceil

// A widget is drawn by the launcher, which cannot draw the app's own icons and shapes. It gets pictures of them.

/** This icon in white, which the layout gives its colour. */
fun ImageVector.bitmap(context: Context): Bitmap {
    val size = context.pixels(ICON_DP)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    return createBitmap(size, size).also { bitmap ->
        Canvas(bitmap).withScale(size / viewportWidth, size / viewportHeight) {
            // Every icon used here is one flat shape.
            root.filterIsInstance<VectorPath>().forEach { drawPath(it.pathData.toPath().asAndroidPath(), paint) }
        }
    }
}

fun Category.bitmap(context: Context): Bitmap = image.bitmap(context)

/** A ring [size] dp wide with a line of [line] dp: each of [arcs] in its colour, over a whole one in [track] if there is to be one. */
fun ringBitmap(context: Context, size: Int, line: Int, track: Int?, arcs: List<Pair<Int, Arc>>, isRound: Boolean = false): Bitmap {
    val width = context.pixels(line).toFloat()
    val edge = context.pixels(size)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = if (isRound) Paint.Cap.ROUND else Paint.Cap.BUTT
    }
    return createBitmap(edge, edge).also { bitmap ->
        val canvas = Canvas(bitmap)
        (listOfNotNull(track?.let { it to Arc(0f, 360f) }) + arcs).forEach { (color, arc) ->
            paint.color = color
            canvas.drawArc(width / 2, width / 2, edge - width / 2, edge - width / 2, arc.from - 90f, arc.sweep, false, paint)
        }
    }
}

private fun Context.pixels(dp: Int): Int = ceil(dp * resources.displayMetrics.density).toInt()

private const val ICON_DP = 20
