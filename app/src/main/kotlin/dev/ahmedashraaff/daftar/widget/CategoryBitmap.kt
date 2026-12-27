package dev.ahmedashraaff.daftar.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.ui.image
import kotlin.math.ceil

/** This category's icon in white, which the layout gives its colour. A widget is drawn by the launcher, which cannot draw the app's own icons. */
fun Category.bitmap(context: Context): Bitmap {
    val size = ceil(ICON_DP * context.resources.displayMetrics.density).toInt()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    return createBitmap(size, size).also { bitmap ->
        Canvas(bitmap).withScale(size / image.viewportWidth, size / image.viewportHeight) {
            // Every icon a category can have is one flat shape.
            image.root.filterIsInstance<VectorPath>().forEach { drawPath(it.pathData.toPath().asAndroidPath(), paint) }
        }
    }
}

private const val ICON_DP = 20
