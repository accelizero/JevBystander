package io.github.nisaka520.jevbystander

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * 端到端冒烟：真的打一次 api.typesafe.ai，把「截图文字 → 拼 state →
 * 构造 7 题请求 → 真接口 → 解析答案 → 3 条提示」整条链走通。
 *
 * 默认**跳过**（不设密钥就不会偷偷发请求）；要跑就：
 *   PowerShell:  $env:JEV_KEY='apikey_…';  ./gradlew testDebugUnitTest --tests '*LiveJevSmokeTest*'
 *   bash:        JEV_KEY=apikey_… ./gradlew testDebugUnitTest --tests '*LiveJevSmokeTest*'
 */
class LiveJevSmokeTest {

    @Test
    fun realEndpointProducesThreeToastLines() {
        val key = System.getenv("JEV_KEY").orEmpty()
        assumeTrue("没有设置 JEV_KEY，跳过真接口测试", key.length >= 20)

        val digest = ScreenshotDigest.build(
            listOf(
                RawLine("测试联系人", 440, 150, 640, 195),
                RawLine("这个报表周五要交", 164, 440, 465, 491),
                RawLine("我一会儿发给你", 575, 600, 900, 650),
                RawLine("你那边进度怎么样了？", 164, 735, 505, 780)
            ),
            width = 1080, height = 2400
        )
        assertNotNull(digest)
        val state = digest!!.state()
        assertTrue("state 不该为空", state.isNotEmpty())

        val body = Prompt.requestJson(state, Prompt.DEFAULT_MODEL, "zh")
        val result = JevHttp.analyze(key, body, timeoutMs = 40000)

        when (result) {
            is JevResult.Err -> throw AssertionError("真接口调用失败：" + result.message)
            is JevResult.Ok -> {
                val v = Verdicts.parse(result.body, "zh", 3)
                assertNotNull("解析不出结果，原始响应：" + result.body.take(300), v)
                val lines = v!!.lines(3)

                println("=== 真接口返回的 3 条 ===")
                lines.forEach { println(it) }
                println("--- 详情：" + v.detail().replace("\n", " ｜ "))

                assertTrue("第 1 条应以「意图：」开头，实际：" + lines[0], lines[0].startsWith("意图："))
                assertTrue("第 1 条应含「情绪：」，实际：" + lines[0], lines[0].contains("情绪："))
                assertTrue("第 2 条应以「着急：」开头，实际：" + lines[1], lines[1].startsWith("着急："))
                assertTrue("第 3 条应以「建议：」开头，实际：" + lines[2], lines[2].startsWith("建议："))
                assertTrue("着急分应在 0~3，实际：" + v.urgency, v.urgency == null || v.urgency in 0.0..3.0)
            }
        }
    }
}
