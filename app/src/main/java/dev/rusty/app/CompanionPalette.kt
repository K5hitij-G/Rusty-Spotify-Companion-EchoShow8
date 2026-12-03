package dev.rusty.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette

/** Small, artwork-derived palette shared by the clock and queue. */
object CompanionPalette {
    @Volatile var colors: List<Int> = listOf(0xff376b5a.toInt(),0xff365a88.toInt(),0xff77519b.toInt())
        private set
    fun update(bitmap: Bitmap) {
        colors = extract(bitmap)
    }
    fun apply(extracted: List<Int>) {
        colors = extracted
    }
    fun extract(bitmap: Bitmap): List<Int> {
        val sample = Bitmap.createScaledBitmap(bitmap,48,48,true)
        try {
            val p = Palette.from(sample).maximumColorCount(12).generate()
            val first = p.vibrantSwatch?.rgb ?: p.dominantSwatch?.rgb ?: colors[0]
            val second = p.darkVibrantSwatch?.rgb ?: p.mutedSwatch?.rgb ?: first
            val third = p.lightVibrantSwatch?.rgb ?: p.lightMutedSwatch?.rgb ?: first
            return listOf(first,second,third).map { c ->
                val hsv = FloatArray(3)
                Color.colorToHSV(c,hsv)
                hsv[1] = if (hsv[1] < .10f) hsv[1] else hsv[1].coerceIn(.24f,.9f)
                hsv[2] = hsv[2].coerceIn(.42f,.94f)
                Color.HSVToColor(hsv)
            }
        } finally { if(sample !== bitmap) sample.recycle() }
    }
    fun glass(radius: Float): GradientDrawable {
        val base = 0xff17151d.toInt()
        val shades = colors.map { ColorUtils.setAlphaComponent(ColorUtils.blendARGB(base,it,.42f),238) }
        return GradientDrawable(GradientDrawable.Orientation.TL_BR,shades.toIntArray()).apply {
            cornerRadius=radius
            setStroke(1,0x72ffffff)
        }
    }
}
