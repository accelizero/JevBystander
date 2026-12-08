package io.github.nisaka520.jevbystander

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import android.widget.Toast

/**
 * 唯一的输出方式：Toast。
 *
 * 结果**固定 3 条**（口径与插件版一致）；分析开始时那条"分析中…"是第 0 条，可在设置里关掉，
 * 关掉之后一次判读就是干干净净的 3 条。
 * 用 APPLICATION 上下文排队弹，避免 Activity 销毁后 Toast 丢失。
 */
object Toast3 {

    private const val SHORT_MS = 2000
    private const val LONG_MS = 3500
    private const val TRANSITION_MS = 250
    private val main = Handler(Looper.getMainLooper())
    private var nextResultAt = 0L

    fun showLines(app: Context, lines: List<String>, gapMs: Int, long: Boolean) {
        if (lines.isEmpty()) return
        val ctx = app.applicationContext
        main.post {
            val nominalMs = if (long) LONG_MS else SHORT_MS
            val displayMs = if (Build.VERSION.SDK_INT >= 29) {
                ctx.getSystemService(AccessibilityManager::class.java)
                    ?.getRecommendedTimeoutMillis(nominalMs, AccessibilityManager.FLAG_CONTENT_TEXT) ?: nominalMs
            } else nominalMs
            val spacing = maxOf(gapMs.toLong(), displayMs.toLong() + TRANSITION_MS)
            val startAt = maxOf(SystemClock.uptimeMillis(), nextResultAt)
            lines.forEachIndexed { index, text ->
                main.postAtTime({ safeToast(ctx, text, long) }, startAt + spacing * index)
            }
            nextResultAt = startAt + spacing * lines.size
        }
    }

    fun toast(app: Context, text: String, long: Boolean = false) {
        main.post { safeToast(app.applicationContext, text, long) }
    }

    private fun safeToast(ctx: Context, text: String, long: Boolean = false) {
        try {
            Toast.makeText(ctx, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            AppLog.add("Toast 失败：${e.message}")
        }
    }
}
