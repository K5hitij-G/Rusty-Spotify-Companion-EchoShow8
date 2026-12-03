package dev.rusty.app

import android.graphics.Bitmap
import android.content.SharedPreferences
import androidx.palette.graphics.Palette

/** Result of processing a cover bitmap. */
data class Artwork(val accent: Int, val wash: Bitmap)

/**
 * Turns a decoded cover into (accent color, blurred wash). The wash is a heavily
 * downscaled copy shown center-cropped and scaled up under a scrim, giving a smooth
 * blur on every API level without RenderEffect/RenderScript.
 *
 * Takes an **already-generated** [Palette] (produced by Palette's async API on a worker
 * thread) rather than generating one here. This is called from Coil's `onSuccess`, which
 * runs on the main thread — generating the palette synchronously would push the pixel
 * histogram onto the UI thread and risk a hitch exactly as the bloom animates.
 */
object ArtworkProcessor {
    private const val WASH_SIZE = 640
    const val BLUR_KEY = "background_blur_percent"
    const val DEFAULT_BLUR = 10
    fun blurLevel(prefs: SharedPreferences): Int = prefs.getInt(BLUR_KEY, DEFAULT_BLUR).coerceIn(0,100)

    fun fromPalette(palette: Palette?, cover: Bitmap, fallbackAccent: Int, blur: Int = DEFAULT_BLUR): Artwork {
        val candidates = listOf(
            palette?.vibrantSwatch?.rgb,
            palette?.lightVibrantSwatch?.rgb,
            palette?.lightMutedSwatch?.rgb,
            palette?.darkVibrantSwatch?.rgb,
            palette?.dominantSwatch?.rgb
        )
        val accent = AccentPicker.pick(candidates, fallbackAccent)
        val wash = blurredWash(cover, blur)
        return Artwork(accent, wash)
    }

    /** Keep the source resolution stable across all slider positions, with a gentle low-end curve. */
    fun blurredWash(cover: Bitmap, blur: Int = DEFAULT_BLUR): Bitmap {
        val level=blur.coerceIn(0,100)
        val n = minOf(WASH_SIZE,maxOf(cover.width,cover.height))
        val sample = Bitmap.createScaledBitmap(cover,n,n,true)
        if(level==0)return sample
        val a=IntArray(n*n)
        val b=IntArray(n*n)
        sample.getPixels(a,0,n,0,0,n,n)
        if(sample!==cover)sample.recycle()
        // Quadratic response: most of the slider is useful for subtle blur.
        // At 640px the radii are .003px at 1%, .32px at 10%, 8px at 50%,
        // and 32px at 100%. Fractional outer taps avoid integer-radius jumps.
        val scaledRadius = kotlin.math.round(32.0 * n / WASH_SIZE * level * level / 10000.0 * 1000).toInt()
        val radius=scaledRadius/1000
        val fraction=scaledRadius%1000
        val weight=1000*(2*radius+1)+2*fraction
        fun pass(src:IntArray,dst:IntArray,vertical:Boolean){
            for(line in 0 until n){
                val base=if(vertical)line else line*n
                val stride=if(vertical)n else 1
                var r=0;var g=0;var bl=0
                for(i in -radius..radius){
                    val c=src[base+i.coerceIn(0,n-1)*stride]
                    r+=(c ushr 16) and 255;g+=(c ushr 8) and 255;bl+=c and 255
                }
                for(i in 0 until n){
                    val left=src[base+(i-radius-1).coerceIn(0,n-1)*stride]
                    val right=src[base+(i+radius+1).coerceIn(0,n-1)*stride]
                    val rr=(1000*r+fraction*(((left ushr 16) and 255)+((right ushr 16) and 255))+weight/2)/weight
                    val gg=(1000*g+fraction*(((left ushr 8) and 255)+((right ushr 8) and 255))+weight/2)/weight
                    val bb=(1000*bl+fraction*((left and 255)+(right and 255))+weight/2)/weight
                    dst[base+i*stride]=0xff000000.toInt() or (rr shl 16) or (gg shl 8) or bb
                    val old=src[base+(i-radius).coerceIn(0,n-1)*stride]
                    val next=src[base+(i+radius+1).coerceIn(0,n-1)*stride]
                    r+=((next ushr 16) and 255)-((old ushr 16) and 255)
                    g+=((next ushr 8) and 255)-((old ushr 8) and 255)
                    bl+=(next and 255)-(old and 255)
                }
            }
        }
        pass(a,b,false);pass(b,a,true)
        return Bitmap.createBitmap(a,n,n,Bitmap.Config.ARGB_8888)
    }
}
