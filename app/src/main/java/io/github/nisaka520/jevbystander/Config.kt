package io.github.nisaka520.jevbystander

import android.content.Context
import android.content.Intent
import android.net.Uri

internal class Config(ctx: Context) {
    val preferences = ctx.applicationContext.getSharedPreferences("jevbystander", Context.MODE_PRIVATE)

    init {
        val legacyFolder = preferences.getString("screenshot_cleanup_folder", "").orEmpty()
        if (legacyFolder.isNotEmpty()) {
            try {
                ctx.contentResolver.releasePersistableUriPermission(
                    Uri.parse(legacyFolder), Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Android may have already revoked the grant.
            }
            preferences.edit().remove("screenshot_cleanup_folder").apply()
        }
    }

    var apiKey: String
        get() = preferences.getString("api_key", "").orEmpty()
        set(value) = preferences.edit().putString("api_key", value.trim()).apply()

    var lastVerdict: String
        get() = preferences.getString("last_verdict", "").orEmpty().lineSequence()
            .filterNot { it.startsWith("着急：") }
            .joinToString("\n")
        set(value) = preferences.edit().putString("last_verdict", value).apply()

    fun hasKey(): Boolean = apiKey.length >= MIN_KEY_LENGTH

    companion object {
        const val MIN_KEY_LENGTH = 20
    }
}
