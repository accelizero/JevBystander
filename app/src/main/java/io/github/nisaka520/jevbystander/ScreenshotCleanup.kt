package io.github.nisaka520.jevbystander

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore

internal data class ScreenshotFile(
    val uri: Uri,
    val capturedAt: Long,
    val relativePath: String,
    val name: String,
    val size: Long,
    val modifiedAt: Long
)

internal object ScreenshotCleanup {
    private const val AUTHORITY = "com.android.externalstorage.documents"
    private const val PRIMARY = "primary:"
    private const val WRITE_GRANT = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private val screenshotDirectories = setOf("pictures/screenshots", "dcim/screenshots", "screenshots")

    fun isScreenshotDirectory(path: String): Boolean = normalize(path) in screenshotDirectories

    fun folderPicker(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
        addFlags(WRITE_GRANT or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
        putExtra(DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri(AUTHORITY, "${PRIMARY}Pictures/Screenshots"))
    }

    fun enable(context: Context, folder: Uri, grantFlags: Int): Boolean {
        if (directoryId(folder) == null || grantFlags and WRITE_GRANT == 0) return false
        val resolver = context.contentResolver
        return try {
            resolver.takePersistableUriPermission(folder, WRITE_GRANT)
            val config = Config(context)
            val previous = config.screenshotCleanupFolder
            config.screenshotCleanupFolder = folder.toString()
            if (previous != folder.toString()) release(resolver, previous)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun disable(context: Context) {
        val config = Config(context)
        val previous = config.screenshotCleanupFolder
        config.screenshotCleanupFolder = ""
        release(context.contentResolver, previous)
    }

    fun completion(context: Context, screenshot: ScreenshotFile): (() -> Unit)? {
        val configuration = Config(context)
        val selected = configuration.screenshotCleanupFolder
        if (selected.isEmpty()) return null
        val tree = Uri.parse(selected)
        val directory = directoryId(tree) ?: return null
        if (directory.removePrefix(PRIMARY).trimEnd('/') != screenshot.relativePath.trimEnd('/')) return null
        return {
            if (configuration.screenshotCleanupFolder == selected) {
                deleteIfUnchanged(context, tree, directory, screenshot)
            }
        }
    }

    private fun deleteIfUnchanged(context: Context, tree: Uri, directory: String, screenshot: ScreenshotFile) {
        val resolver = context.contentResolver
        try {
            if (!screenshot.name.startsWith("Screenshot", ignoreCase = true) ||
                screenshot.name.any { it == '/' || it == '\\' || it == '\u0000' } ||
                !stillMatches(resolver, screenshot)
            ) return
            if (Config(context).screenshotCleanupFolder != tree.toString()) return
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, "$directory/${screenshot.name}")
            val deleted = DocumentsContract.deleteDocument(resolver, document)
            AppLog.add(if (deleted) "判读成功：已删除对应截图" else "相册未确认删除，截图可能仍在相册")
        } catch (e: Exception) {
            AppLog.add("判读成功，截图删除失败：${e.javaClass.simpleName}")
            Toast3.toast(context, "判读已完成，没能删除截图。可检查截图文件夹授权。", true)
        }
    }

    private fun stillMatches(resolver: ContentResolver, screenshot: ScreenshotFile): Boolean {
        val projection = arrayOf(MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.SIZE, MediaStore.Images.Media.DATE_MODIFIED)
        return resolver.query(screenshot.uri, projection, null, null, null)?.use {
            it.moveToFirst() && it.getString(0) == screenshot.name && it.getString(1) == screenshot.relativePath &&
                it.getLong(2) == screenshot.capturedAt && it.getLong(3) == screenshot.size &&
                it.getLong(4) == screenshot.modifiedAt
        } == true
    }

    private fun directoryId(uri: Uri): String? {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority != AUTHORITY ||
            !DocumentsContract.isTreeUri(uri)
        ) return null
        val id = DocumentsContract.getTreeDocumentId(uri)
        return id.takeIf { it.startsWith(PRIMARY) && isScreenshotDirectory(it.removePrefix(PRIMARY)) }
    }

    private fun release(resolver: ContentResolver, uri: String) {
        if (uri.isEmpty()) return
        try {
            resolver.releasePersistableUriPermission(Uri.parse(uri), WRITE_GRANT)
        } catch (_: SecurityException) {
            // Android may have already revoked the folder grant.
        }
    }

    private fun normalize(path: String): String = path.trimEnd('/').lowercase()
}
