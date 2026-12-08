package io.github.nisaka520.jevbystander

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.SystemClock
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.util.concurrent.TimeUnit

internal class ScreenshotOcr : AutoCloseable {
    private val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

    /** Run on a worker thread. Only the resulting text and coordinates leave the recognizer. */
    fun read(resolver: ContentResolver, uri: Uri): Digest? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val header = resolver.openInputStream(uri) ?: return null
        header.use { BitmapFactory.decodeStream(it, null, bounds) }
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (height <= 0 || width.toFloat() / height !in 0.32f..0.72f) return null

        val options = BitmapFactory.Options()
        var sample = 1
        while (width / sample > 1600 || height / sample > 3500) sample *= 2
        options.inSampleSize = sample
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: return null
        val lines = ArrayList<RawLine>()
        val deadline = SystemClock.elapsedRealtime() + 20_000
        val horizontalMargin = (bitmap.width * 0.085f).toInt()
        val verticalOverlap = (bitmap.width * 0.055f).toInt()
        val rowHeight = (bitmap.width * 0.56f).toInt().coerceAtLeast(1)
        val chatTop = (bitmap.height * 0.038f).toInt()
        val chatBottom = (bitmap.height * 0.92f).toInt()

        // Short overlapping regions retain more detail than recognizing the entire tall screen at once.
        var top = chatTop
        while (top < chatBottom) {
            val bottom = minOf(top + rowHeight, chatBottom)
            val cropTop = maxOf(chatTop, top - verticalOverlap)
            val cropBottom = minOf(chatBottom, bottom + verticalOverlap)
            val region = Bitmap.createBitmap(bitmap, horizontalMargin, cropTop,
                bitmap.width - horizontalMargin * 2, cropBottom - cropTop)
            val wait = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1)
            val result = Tasks.await(recognizer.process(InputImage.fromBitmap(region, 0)), wait, TimeUnit.MILLISECONDS)
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    val rect = line.boundingBox ?: continue
                    if (cropTop + rect.centerY() !in top until bottom) continue
                    lines.add(RawLine(line.text, horizontalMargin + rect.left, cropTop + rect.top,
                        horizontalMargin + rect.right, cropTop + rect.bottom))
                }
            }
            top = bottom
        }
        return ScreenshotDigest.build(lines, bitmap.width, bitmap.height)
    }

    override fun close() = recognizer.close()
}
