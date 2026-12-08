package io.github.nisaka520.jevbystander

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast

object Toast3 {
    // Allow a long system Toast to finish before starting the next one.
    private const val RESULT_SPACING_MS = 3750L
    private val main = Handler(Looper.getMainLooper())
    private var nextResultAt = 0L

    fun showLines(app: Context, lines: List<String>) {
        if (lines.isEmpty()) return
        val ctx = app.applicationContext
        main.post {
            val startAt = maxOf(SystemClock.uptimeMillis(), nextResultAt)
            lines.forEachIndexed { index, text ->
                main.postAtTime({ safeToast(ctx, text, long = true) }, startAt + RESULT_SPACING_MS * index)
            }
            nextResultAt = startAt + RESULT_SPACING_MS * lines.size
        }
    }

    fun toast(app: Context, text: String, long: Boolean = false) {
        main.post { safeToast(app.applicationContext, text, long) }
    }

    private fun safeToast(ctx: Context, text: String, long: Boolean) {
        try {
            Toast.makeText(ctx, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            AppLog.add("Toast 失败：${e.message}")
        }
    }
}
