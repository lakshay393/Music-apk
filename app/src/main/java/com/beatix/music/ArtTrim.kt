package com.beatix.music

import android.graphics.Bitmap
import coil.ImageLoader
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation

// YouTube thumbnail (16:9) mein album art ke upar-neeche kaali patti hoti hai.
// Ye transform kaali rows hatata hai aur bache hue art ka center square crop karta hai.
class BlackBarTrim : Transformation {

    override val cacheKey: String = "beatix_black_bar_trim_v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        if (input.config == Bitmap.Config.HARDWARE) return input

        val w = input.width
        val h = input.height
        if (w <= 0 || h <= 0) return input

        fun rowIsDark(y: Int): Boolean {
            var sum = 0L
            var n = 0
            var x = 0
            while (x < w) {
                val c = input.getPixel(x, y)
                sum += ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
                n += 3
                x += 4
            }
            return n == 0 || sum / n < 20
        }

        var top = 0
        while (top < h / 2 && rowIsDark(top)) top++

        var bottom = h - 1
        while (bottom > h / 2 && rowIsDark(bottom)) bottom--

        val contentH = bottom - top + 1
        // Agar bars nahi hain ya content bahut chhota hai to original hi rakho
        if (contentH >= h || contentH < h * 0.4f) return input

        val side = minOf(w, contentH)
        val left = (w - side) / 2
        val topSquare = top + (contentH - side) / 2

        return Bitmap.createBitmap(input, left, topSquare, side, side)
    }
}

// Compose mein AsyncImage ke model ke liye request.
// trim = true sirf bade artwork (hero, full player) ke liye, lists mein nahi (performance).
@androidx.compose.runtime.Composable
fun rememberArtModel(url: String?, trim: Boolean = false): Any? {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return androidx.compose.runtime.remember(url, trim) {
        url?.let {
            val b = ImageRequest.Builder(ctx)
                .data(it)
                .allowHardware(false)
                .crossfade(true)
            if (trim) b.transformations(BlackBarTrim())
            b.build()
        }
    }
}
