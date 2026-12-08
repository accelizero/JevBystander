package io.github.nisaka520.jevbystander

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

internal object ScreenshotAccess {
    private const val WECHAT_PACKAGE = "com.tencent.mm"
    private const val LOOKBACK_MS = 24 * 60 * 60 * 1000L

    fun imagePermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun canReadNewImages(context: Context): Boolean =
        context.checkSelfPermission(imagePermissions()[0]) == PackageManager.PERMISSION_GRANTED

    fun canCheckForegroundApp(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, context.applicationInfo.uid,
            context.packageName) == AppOpsManager.MODE_ALLOWED
    }

    fun wasWeChatForeground(context: Context, capturedAt: Long): Boolean {
        val stats = context.getSystemService(UsageStatsManager::class.java)
        val events = stats.queryEvents(capturedAt - LOOKBACK_MS, capturedAt + 1) ?: return false
        val event = UsageEvents.Event()
        var resumedPackage: String? = null
        var resumedActivity: String? = null
        while (events.getNextEvent(event)) {
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    resumedPackage = event.packageName
                    resumedActivity = event.className
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (event.packageName == resumedPackage && event.className == resumedActivity) {
                        resumedPackage = null
                        resumedActivity = null
                    }
                }
            }
        }
        return resumedPackage == WECHAT_PACKAGE
    }
}
