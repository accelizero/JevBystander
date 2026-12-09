package io.github.nisaka520.jevbystander

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.roundToInt

internal object ChatImage {
    const val MAX_JPEG_BYTES = 300 * 1024
    private const val MIN_EDGE = 280
    private const val MAX_EDGE = 1568

    fun jpeg(resolver: ContentResolver, uri: Uri): ByteArray {
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val (width, height) = fit(info.size.width, info.size.height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(width, height)
        }
        try {
            val width = decoded.width.coerceAtLeast(MIN_EDGE)
            val height = decoded.height.coerceAtLeast(MIN_EDGE)
            if (width == decoded.width && height == decoded.height && !decoded.hasAlpha()) return encode(decoded)

            val padded = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                Canvas(padded).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(decoded, (width - decoded.width) / 2f, (height - decoded.height) / 2f, null)
                }
                return encode(padded)
            } finally {
                padded.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    internal fun fit(width: Int, height: Int): Pair<Int, Int> {
        val scale = minOf(1.0, MAX_EDGE.toDouble() / maxOf(width, height))
        return (width * scale).roundToInt().coerceAtLeast(1) to
            (height * scale).roundToInt().coerceAtLeast(1)
    }

    private fun encode(bitmap: Bitmap): ByteArray {
        val buffer = ByteArrayOutputStream()
        for (quality in intArrayOf(92, 85, 76, 66, 55, 45, 34, 22, 10, 0)) {
            buffer.reset()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, buffer)) break
            if (buffer.size() <= MAX_JPEG_BYTES) return buffer.toByteArray()
        }
        throw IOException("无法压缩截图")
    }
}
