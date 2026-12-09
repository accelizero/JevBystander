package io.github.nisaka520.jevbystander

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputType
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SettingsActivity : Activity() {
    private lateinit var cfg: Config
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var pickImage: Button
    private lateinit var result: TextView
    private lateinit var keyButton: Button

    private val preferencesChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }
    private val watcherChanged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cfg = Config(this)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.bg))
            addView(page)
        }
        if (Build.VERSION.SDK_INT >= 35) {
            scroll.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(scroll)

        page.addView(label(getString(R.string.app_name), 30, bold = true))
        page.addView(label("选一张聊天截图，判读对方最近一条消息。", 16, R.color.text_dim), row(8))
        pickImage = Button(this).apply {
            text = "选择聊天截图"
            isAllCaps = false
            setOnClickListener { chooseImage() }
        }
        page.addView(pickImage, row(12))
        page.addView(label("选中的截图会压缩后发送给 Jev。", 14, R.color.text_dim), row(6))

        status = label("", 16, bold = true)
        page.addView(status, row(24))
        toggle = Button(this).apply {
            isAllCaps = false
            setOnClickListener {
                if (ScreenshotWatchService.active) stopService(watchIntent()) else startListening()
            }
        }
        page.addView(toggle, row(4))
        page.addView(label("自动监听微信截图，在本机识字后发送聊天文字。", 14, R.color.text_dim), row(6))

        page.addView(label("最近一次结果", 19, bold = true), row(24))
        result = label("", 16).apply {
            setTextIsSelectable(true)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(getColor(R.color.card))
                cornerRadius = dp(12).toFloat()
            }
        }
        page.addView(result, row(10))

        keyButton = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            isAllCaps = false
            setTextColor(getColor(R.color.brand))
            setOnClickListener { editKey() }
        }
        page.addView(keyButton, row(12))
        refresh()
        if (savedInstanceState == null) confirmSharedImage(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        confirmSharedImage(intent)
    }

    override fun onStart() {
        super.onStart()
        val changes = IntentFilter(ScreenshotWatchService.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(watcherChanged, changes, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(watcherChanged, changes)
        }
        cfg.preferences.registerOnSharedPreferenceChangeListener(preferencesChanged)
        refresh()
    }

    override fun onStop() {
        cfg.preferences.unregisterOnSharedPreferenceChangeListener(preferencesChanged)
        unregisterReceiver(watcherChanged)
        super.onStop()
    }

    private fun refresh() {
        val active = ScreenshotWatchService.active
        status.text = if (active) "微信自动监听已开启" else "微信自动监听已关闭"
        toggle.text = if (active) "停止截图监听" else "开启截图监听"
        val latest = cfg.lastVerdict.ifEmpty { "完成一次微信截图判读后，结果会显示在这里。" }
        if (result.text.toString() != latest) result.text = latest
        keyButton.text = if (cfg.hasKey()) "更换 Jev 密钥" else "设置 Jev 密钥"
    }

    private fun chooseImage() {
        val picker = if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES)
            else Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
        openSettings(picker.setType("image/*"), REQUEST_IMAGE_PICKER)
    }

    private fun confirmSharedImage(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND || intent.type?.startsWith("image/") != true) return
        val uri = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        val image = uri ?: intent.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.uri
        if (image?.scheme != "content") return
        AlertDialog.Builder(this)
            .setTitle("判读这张聊天截图")
            .setMessage("截图会压缩后发送给 Jev，用于判读对方最近一条消息。")
            .setNegativeButton("取消", null)
            .setPositiveButton("发送并判读") { _, _ -> analyzeImage(image) }
            .show()
    }

    private fun analyzeImage(uri: Uri) {
        if (uri.scheme != "content") return
        if (!cfg.hasKey()) {
            editKey { analyzeImage(uri) }
            return
        }
        val started = Analyzer.runImage(applicationContext, uri) { outcome ->
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                pickImage.isEnabled = true
                pickImage.text = "选择聊天截图"
                outcome.fold(
                    onSuccess = { detail ->
                        if (hasWindowFocus()) {
                            AlertDialog.Builder(this)
                                .setTitle("截图判读")
                                .setMessage(detail)
                                .setPositiveButton("关闭", null)
                                .show()
                        }
                    },
                    onFailure = { error -> StatusToast.show(this, error.message.orEmpty(), true) }
                )
            }
        }
        if (started) {
            pickImage.isEnabled = false
            pickImage.text = "正在判读截图…"
        } else {
            StatusToast.show(this, "上一张截图仍在判读")
        }
    }

    private fun editKey(afterSave: () -> Unit = {}) {
        val entry = EditText(this).apply {
            hint = "粘贴 Jev API 密钥"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val field = FrameLayout(this).apply {
            setPadding(dp(24), dp(6), dp(24), 0)
            addView(entry)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Jev 密钥")
            .setView(field)
            .setNegativeButton("取消", null)
            .setNeutralButton("获取密钥", null)
            .setPositiveButton("保存", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                openSettings(Intent(Intent.ACTION_VIEW, Uri.parse("https://console.typesafe.ai/api-keys")))
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val key = entry.text.toString().trim()
                if (key.length < Config.MIN_KEY_LENGTH) {
                    entry.error = "请粘贴完整的 Jev 密钥"
                } else {
                    cfg.apiKey = key
                    dialog.dismiss()
                    afterSave()
                }
            }
        }
        dialog.show()
    }

    private fun startListening(askNotifications: Boolean = true, askOverlay: Boolean = true) {
        if (!cfg.hasKey()) {
            editKey { startListening() }
            return
        }
        if (!ScreenshotAccess.canReadNewImages(this)) {
            requestPermissions(ScreenshotAccess.imagePermissions(), REQUEST_IMAGES)
            return
        }
        if (!ScreenshotAccess.canCheckForegroundApp(this)) {
            AlertDialog.Builder(this)
                .setTitle("允许使用情况访问")
                .setMessage("这项权限用于确认截图时微信正在使用。请在系统设置中选择「旁观者」并允许访问，然后返回。")
                .setNegativeButton("取消", null)
                .setPositiveButton("打开系统设置") { _, _ ->
                    openSettings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), REQUEST_USAGE)
                }
                .show()
            return
        }
        if (askNotifications && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        if (askOverlay && !Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("在微信里显示判读结果")
                .setMessage("要在微信里一次看完判读结果，请在系统设置中允许「旁观者」显示在其他应用上层。")
                .setNegativeButton("仅在应用内查看") { _, _ ->
                    startListening(askNotifications = false, askOverlay = false)
                }
                .setPositiveButton("打开系统设置") { _, _ ->
                    openOverlaySettings()
                }
                .show()
            return
        }
        startForegroundService(watchIntent())
    }

    private fun openOverlaySettings() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
        openSettings(intent, REQUEST_OVERLAY)
    }

    private fun openSettings(intent: Intent, requestCode: Int? = null) {
        try {
            if (requestCode == null) startActivity(intent) else startActivityForResult(intent, requestCode)
        } catch (_: ActivityNotFoundException) {
            StatusToast.show(this, "无法打开此页面", true)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            REQUEST_IMAGES -> if (ScreenshotAccess.canReadNewImages(this)) {
                startListening()
            } else {
                StatusToast.show(this, "需要允许访问所有照片，才能发现新截图。", true)
            }
            REQUEST_NOTIFICATIONS -> startListening(askNotifications = false)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_USAGE -> if (ScreenshotAccess.canCheckForegroundApp(this)) startListening()
            REQUEST_OVERLAY -> startListening(askNotifications = false, askOverlay = false)
            REQUEST_IMAGE_PICKER -> if (resultCode == RESULT_OK) data?.data?.let(::analyzeImage)
        }
    }

    private fun watchIntent() = Intent(this, ScreenshotWatchService::class.java)

    private fun label(value: String, size: Int, color: Int = R.color.text, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(getColor(color))
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun row(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val REQUEST_IMAGES = 1
        private const val REQUEST_USAGE = 2
        private const val REQUEST_NOTIFICATIONS = 3
        private const val REQUEST_OVERLAY = 4
        private const val REQUEST_IMAGE_PICKER = 5
    }
}
