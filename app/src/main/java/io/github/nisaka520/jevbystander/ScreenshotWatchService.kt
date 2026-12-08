package io.github.nisaka520.jevbystander

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore

/** Watches newly published screenshots while the user has enabled listening. */
class ScreenshotWatchService : Service() {
    private data class Screenshot(val uri: Uri, val capturedAt: Long)

    private val main = Handler(Looper.getMainLooper())
    private val resultPopup = ResultPopup(this)
    private val thread = HandlerThread("jev-screenshot")
    private lateinit var worker: Handler
    private var reader: ScreenshotOcr? = null
    private var startedAt = 0L
    private val seen = mutableMapOf<Long, Long>()
    @Volatile private var stopped = false
    private var observing = false

    private val scan = Runnable { scanSafely() }
    private val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) = scheduleScan()
        override fun onChange(selfChange: Boolean, uri: Uri?) = scheduleScan()
    }

    override fun onCreate() {
        super.onCreate()
        thread.start()
        worker = Handler(thread.looper)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopped = true
            stopSelf()
            return START_NOT_STICKY
        }
        if (!ScreenshotAccess.canReadNewImages(this) ||
            !ScreenshotAccess.canCheckForegroundApp(this)
        ) {
            StatusToast.show(this, "截图监听需要照片读取和使用情况访问权限", true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!observing) {
            startedAt = System.currentTimeMillis()
            val notification = createNotification()
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            contentResolver.registerContentObserver(screenshots, true, observer)
            observing = true
            updateState(true)
            AppLog.add("截图监听已启动")
            scheduleScan()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopped = true
        resultPopup.dismiss()
        updateState(false)
        if (observing) {
            contentResolver.unregisterContentObserver(observer)
            AppLog.add("截图监听已停止")
        }
        worker.removeCallbacks(scan)
        worker.post { reader?.close() }
        thread.quitSafely()
        super.onDestroy()
    }

    private fun scheduleScan() {
        if (stopped) return
        worker.removeCallbacks(scan)
        worker.postDelayed(scan, SETTLE_MS)
    }

    private fun scanSafely() {
        if (stopped) return
        try {
            scanNewScreenshots()
        } catch (_: SecurityException) {
            StatusToast.show(this, "截图监听权限已变更，请在旁观者重新开启", true)
            stopSelf()
        } catch (e: Exception) {
            AppLog.add("读取截图相册失败：${e.javaClass.simpleName}")
        }
    }

    private fun scanNewScreenshots() {
        if (!ScreenshotAccess.canReadNewImages(this) || !ScreenshotAccess.canCheckForegroundApp(this)) {
            stopSelf()
            return
        }
        if (Analyzer.busy()) {
            scheduleScan()
            return
        }
        val now = System.currentTimeMillis()
        val cutoff = maxOf(startedAt, now - RECENT_MS)
        seen.entries.removeAll { it.value < cutoff }
        for (image in recentScreenshots(cutoff)) {
            if (stopped) return
            if (seen.putIfAbsent(ContentUris.parseId(image.uri), image.capturedAt) != null) continue
            if (!ScreenshotAccess.wasWeChatForeground(this, image.capturedAt)) {
                AppLog.add("截图监听：已略过无法确认拍摄于微信前台的截图")
                continue
            }
            val digest = try {
                val ocr = reader ?: ScreenshotOcr().also { reader = it }
                ocr.read(contentResolver, image.uri)
            } catch (e: Exception) {
                AppLog.add("截图 OCR 失败：${e.javaClass.simpleName}")
                StatusToast.show(this, "截图识别失败，可重新截取微信单聊页", true)
                continue
            }
            if (stopped) return
            if (digest == null) {
                AppLog.add("截图 OCR：未找到可判读的微信单聊")
                StatusToast.show(this, "未识别出对方消息，请关闭键盘并截取完整微信单聊页", true)
                continue
            }
            AppLog.add("截图 OCR 完成：共 ${digest.msgs.size} 条消息")
            Analyzer.run(applicationContext, digest) { result ->
                main.post {
                    if (!stopped) resultPopup.show(result)
                }
            }
            scheduleScan()
            return
        }
    }

    private fun recentScreenshots(cutoff: Long): List<Screenshot> {
        val columns = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.DISPLAY_NAME
        )
        val selection = "${MediaStore.Images.Media.DATE_ADDED} >= ? AND ${MediaStore.Images.Media.IS_PENDING} = 0"
        val cursor = contentResolver.query(screenshots, columns, selection,
            arrayOf((cutoff / 1000).toString()), "${MediaStore.Images.Media.DATE_ADDED} ASC")
        return cursor?.use {
            buildList {
                while (it.moveToNext()) {
                    val path = it.getString(3).orEmpty()
                    val name = it.getString(4).orEmpty()
                    if (path.trimEnd('/').lowercase() !in SCREENSHOT_DIRECTORIES ||
                        !name.startsWith("Screenshot", ignoreCase = true)
                    ) continue
                    val added = it.getLong(2) * 1000
                    val taken = it.getLong(1)
                    if (taken >= cutoff && taken in added - RECENT_MS..added + 2000) {
                        add(Screenshot(ContentUris.withAppendedId(screenshots, it.getLong(0)), taken))
                    }
                }
            }.sortedBy { it.capturedAt }
        }.orEmpty()
    }

    private fun updateState(active: Boolean) {
        if (Companion.active == active) return
        Companion.active = active
        sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName))
    }

    private fun createNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "微信截图监听", NotificationManager.IMPORTANCE_LOW))
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val settings = PendingIntent.getActivity(this, NOTIFICATION_ID, Intent(this, SettingsActivity::class.java), pendingFlags)
        val stop = PendingIntent.getService(this, NOTIFICATION_ID,
            Intent(this, ScreenshotWatchService::class.java).setAction(ACTION_STOP), pendingFlags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("微信截图判读已开启")
            .setContentText("在微信单聊页关闭键盘，再用系统截屏")
            .setContentIntent(settings)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "停止监听", stop).build())
            .build()
    }

    companion object {
        const val ACTION_STATE_CHANGED = "io.github.nisaka520.jevbystander.SCREENSHOT_WATCH_STATE_CHANGED"
        private val SCREENSHOT_DIRECTORIES = setOf("pictures/screenshots", "dcim/screenshots", "screenshots")
        private const val CHANNEL = "jev_screenshot_watch"
        private const val NOTIFICATION_ID = 1002
        private const val ACTION_STOP = "io.github.nisaka520.jevbystander.STOP_SCREENSHOT_WATCH"
        private const val RECENT_MS = 60_000L
        private const val SETTLE_MS = 550L
        private val screenshots = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        @Volatile var active: Boolean = false
            private set
    }
}
