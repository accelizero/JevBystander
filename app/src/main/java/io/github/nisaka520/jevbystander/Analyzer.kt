package io.github.nisaka520.jevbystander

import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object Analyzer {
    private const val LANGUAGE = "zh"
    private const val EMOTION_COUNT = 3
    private val pool = Executors.newSingleThreadExecutor { task -> Thread(task, "jev-analyze") }
    private val running = AtomicBoolean(false)

    fun run(ctx: Context, digest: Digest, onResult: (String) -> Unit) {
        val cfg = Config(ctx)
        val apiKey = cfg.apiKey
        if (apiKey.length < Config.MIN_KEY_LENGTH) {
            StatusToast.show(ctx, "请先在旁观者中设置 Jev 密钥", true)
            return
        }
        val state = digest.state()
        if (state.isEmpty() || !running.compareAndSet(false, true)) return

        pool.execute {
            try {
                val body = Prompt.requestJson(state, Prompt.DEFAULT_MODEL, LANGUAGE)
                val startedAt = System.currentTimeMillis()
                when (val result = JevHttp.analyze(apiKey, body)) {
                    is JevResult.Err -> {
                        AppLog.add("Jev 判读失败")
                        StatusToast.show(ctx, result.message, true)
                    }
                    is JevResult.Ok -> {
                        val verdict = Verdicts.parse(result.body, LANGUAGE, EMOTION_COUNT)
                        if (verdict == null) {
                            StatusToast.show(ctx, "Jev 未返回可用结果，请重新截图", true)
                        } else {
                            val resultText = verdict.detail(EMOTION_COUNT)
                            cfg.lastVerdict = resultText
                            AppLog.add("判读完成（${System.currentTimeMillis() - startedAt}ms）")
                            onResult(resultText)
                        }
                    }
                }
            } catch (failure: Throwable) {
                // Malformed responses can also throw errors from the JSON parser.
                AppLog.add("判读异常：${failure.javaClass.simpleName}")
                StatusToast.show(ctx, "判读出错，请重新截图", true)
            } finally {
                running.set(false)
            }
        }
    }

    fun busy(): Boolean = running.get()
}
