package io.github.nisaka520.jevbystander

import android.content.Context
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object Analyzer {
    private const val LANGUAGE = "zh"
    private const val EMOTION_COUNT = 3
    private val pool = Executors.newSingleThreadExecutor { task -> Thread(task, "jev-analyze") }
    private val running = AtomicBoolean(false)

    fun run(ctx: Context, digest: Digest) {
        val cfg = Config(ctx)
        val apiKey = cfg.apiKey
        if (apiKey.length < Config.MIN_KEY_LENGTH) {
            Toast3.toast(ctx, "请先在旁观者中设置 Jev 密钥", true)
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
                        Toast3.toast(ctx, result.message, true)
                    }
                    is JevResult.Ok -> {
                        val verdict = Verdicts.parse(result.body, LANGUAGE, EMOTION_COUNT)
                        if (verdict == null) {
                            Toast3.toast(ctx, "Jev 未返回可用结果，请重新截图", true)
                        } else {
                            cfg.lastVerdict = verdict.detail()
                            AppLog.add("判读完成（${System.currentTimeMillis() - startedAt}ms）")
                            Toast3.showLines(ctx, verdict.lines(EMOTION_COUNT))
                        }
                    }
                }
            } catch (failure: Throwable) {
                // Malformed responses can also throw errors from the JSON parser.
                AppLog.add("判读异常：${failure.javaClass.simpleName}")
                Toast3.toast(ctx, "判读出错，请重新截图", true)
            } finally {
                running.set(false)
            }
        }
    }

    fun busy(): Boolean = running.get()
}
