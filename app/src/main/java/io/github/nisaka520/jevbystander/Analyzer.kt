package io.github.nisaka520.jevbystander

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object Analyzer {
    private const val LANGUAGE = "zh"
    private const val EMOTION_COUNT = 3
    private val pool = Executors.newSingleThreadExecutor { task -> Thread(task, "jev-analyze") }
    private val readingText = AtomicBoolean(false)
    private val readingImage = AtomicBoolean(false)

    fun run(ctx: Context, digest: Digest, onResult: (String) -> Unit) {
        val cfg = Config(ctx)
        val apiKey = cfg.apiKey
        if (apiKey.length < Config.MIN_KEY_LENGTH) {
            StatusToast.show(ctx, "请先在旁观者中设置 Jev 密钥", true)
            return
        }
        val state = digest.state()
        if (state.isEmpty() || readingImage.get() || !readingText.compareAndSet(false, true)) return

        pool.execute {
            try {
                verdict(cfg, image = false) {
                    val body = Prompt.requestJson(state, Prompt.DEFAULT_MODEL, LANGUAGE)
                    JevHttp.analyze(apiKey, body)
                }.fold(
                    onSuccess = onResult,
                    onFailure = { StatusToast.show(ctx, it.message.orEmpty(), true) }
                )
            } finally {
                readingText.set(false)
            }
        }
    }

    internal fun runImage(ctx: Context, uri: Uri, onComplete: (Result<String>) -> Unit): Boolean {
        val cfg = Config(ctx)
        val apiKey = cfg.apiKey
        if (!readingImage.compareAndSet(false, true)) return false

        pool.execute {
            val result = try {
                verdict(cfg, image = true) {
                    val jpeg = try {
                        ChatImage.jpeg(ctx.contentResolver, uri)
                    } catch (_: Exception) {
                        return@verdict JevResult.Err("无法读取或压缩这张截图，请重新选择")
                    }
                    JevHttp.analyzeImage(apiKey, jpeg)
                }
            } finally {
                readingImage.set(false)
            }
            onComplete(result)
        }
        return true
    }

    private fun verdict(cfg: Config, image: Boolean, request: () -> JevResult): Result<String> = try {
        val startedAt = System.currentTimeMillis()
        when (val result = request()) {
            is JevResult.Err -> {
                AppLog.add("Jev 判读失败")
                Result.failure(IOException(result.message))
            }
            is JevResult.Ok -> {
                val verdict = Verdicts.parse(result.body, LANGUAGE, EMOTION_COUNT, requireVisiblePeer = image)
                if (verdict == null) {
                    val message = if (image) "没找到清晰的对方消息，请裁到聊天内容后重试"
                    else "Jev 未返回可用结果，请重新截图"
                    Result.failure(IOException(message))
                } else {
                    val detail = verdict.detail(EMOTION_COUNT)
                    cfg.lastVerdict = detail
                    AppLog.add("判读完成（${System.currentTimeMillis() - startedAt}ms）")
                    Result.success(detail)
                }
            }
        }
    } catch (failure: Throwable) {
        AppLog.add("判读异常：${failure.javaClass.simpleName}")
        Result.failure(IOException("判读出错，请重新截图"))
    }

    fun busy(): Boolean = readingText.get() || readingImage.get()
}
