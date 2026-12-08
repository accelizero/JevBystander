package io.github.nisaka520.jevbystander

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

internal object StatusToast {
    private val main = Handler(Looper.getMainLooper())

    fun show(app: Context, text: String, long: Boolean = false) {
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
