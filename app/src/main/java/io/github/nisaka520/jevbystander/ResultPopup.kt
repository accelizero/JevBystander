package io.github.nisaka520.jevbystander

import android.app.KeyguardManager
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** A single non-focusable window, owned by the screenshot listener. Main thread only. */
internal class ResultPopup(private val context: Context) {
    private data class AttachedCard(val manager: WindowManager, val view: View)

    private val main = Handler(Looper.getMainLooper())
    private val hide = Runnable { dismiss() }
    private var attached: AttachedCard? = null

    fun show(result: String) {
        dismiss()
        if (!Settings.canDrawOverlays(context) || context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return
        try {
            val displayContext = context.createDisplayContext(display)
            val windowContext = if (Build.VERSION.SDK_INT >= 30) {
                displayContext.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            } else {
                displayContext
            }
            val theme = ContextThemeWrapper(windowContext, R.style.AppTheme)
            val manager = windowContext.getSystemService(WindowManager::class.java)
            val availableWidth = if (Build.VERSION.SDK_INT >= 30) {
                manager.currentWindowMetrics.bounds.width()
            } else {
                displayContext.resources.displayMetrics.widthPixels
            }
            val params = WindowManager.LayoutParams(
                minOf(dp(theme, 440), availableWidth - dp(theme, 24)),
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = dp(theme, 10)
                setTitle("JevBystander result")
                if (Build.VERSION.SDK_INT >= 30) {
                    fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                }
            }
            val view = card(theme, result)
            manager.addView(view, params)
            attached = AttachedCard(manager, view)
            main.postDelayed(hide, DISPLAY_MS)
        } catch (e: RuntimeException) {
            AppLog.add("判读卡片显示失败：${e.javaClass.simpleName}")
        }
    }

    fun dismiss() {
        main.removeCallbacks(hide)
        val previous = attached ?: return
        attached = null
        try {
            previous.manager.removeViewImmediate(previous.view)
        } catch (_: IllegalArgumentException) {
            // The system can detach the overlay when its display or permission changes.
        }
    }

    private fun card(theme: Context, result: String): View {
        val title = TextView(theme).apply {
            text = "旁观者判读"
            textSize = 16f
            setTextColor(theme.getColor(R.color.brand))
            setTypeface(typeface, Typeface.BOLD)
        }
        val close = Button(theme, null, android.R.attr.borderlessButtonStyle).apply {
            text = "关闭"
            isAllCaps = false
            setOnClickListener { dismiss() }
        }
        val header = LinearLayout(theme).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(close)
        }
        val text = TextView(theme).apply {
            this.text = result
            textSize = 16f
            setTextColor(theme.getColor(R.color.text))
            setLineSpacing(dp(theme, 4).toFloat(), 1f)
        }
        val body = ScrollView(theme).apply { addView(text) }
        return LinearLayout(theme).apply {
            val padding = dp(theme, 16)
            orientation = LinearLayout.VERTICAL
            setPadding(padding, 0, padding, padding)
            background = GradientDrawable().apply {
                setColor(theme.getColor(R.color.card))
                cornerRadius = dp(theme, 16).toFloat()
                setStroke(dp(theme, 1), theme.getColor(R.color.brand))
            }
            addView(header)
            addView(body, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val DISPLAY_MS = 8_000L
    }
}
