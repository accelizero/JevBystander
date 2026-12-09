package io.github.nisaka520.jevbystander

import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** 调 Jev 的结果：要么拿到响应体，要么带一句人话的错误 */
sealed class JevResult {
    data class Ok(val body: String) : JevResult()
    data class Err(val message: String) : JevResult()
}

/**
 * 唯一的网络出口：POST https://api.typesafe.ai/v1/systemone
 *
 * 使用平台提供的 HTTPS 连接。
 */
object JevHttp {

    const val ENDPOINT = "https://api.typesafe.ai/v1/systemone"

    fun analyze(apiKey: String, requestBody: String, timeoutMs: Int = 25000): JevResult =
        post(apiKey, requestBody, timeoutMs)

    internal fun analyzeImage(apiKey: String, jpeg: ByteArray, timeoutMs: Int = 25000): JevResult =
        post(apiKey, Prompt.imageRequestJson(jpeg), timeoutMs, image = true)

    private fun post(apiKey: String, body: String, timeoutMs: Int, image: Boolean = false): JevResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(ENDPOINT).openConnection() as HttpsURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Accept", "application/json")
                if (image) {
                    instanceFollowRedirects = false
                    setRequestProperty("TypeSafe-Danger-Zone-Images", "true")
                }
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            // 带上限地读：响应体是外部输入，无上限的 readText() 等于把 OOM 的机会交给对方
            val text = stream?.let { HttpRead.text(it) }.orEmpty()
            if (code in 200..299) {
                JevResult.Ok(text)
            } else {
                JevResult.Err(explain(code, text))
            }
        } catch (e: java.net.SocketTimeoutException) {
            JevResult.Err("请求超时（网络慢或接口忙），过一会儿再试")
        } catch (e: javax.net.ssl.SSLException) {
            JevResult.Err("TLS 握手失败：${e.message ?: ""}")
        } catch (e: Exception) {
            JevResult.Err("网络失败：${e.javaClass.simpleName} ${e.message ?: ""}".trim())
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }

    private fun explain(code: Int, body: String): String {
        val brief = body.replace(Regex("""\s+"""), " ").take(160)
        return when (code) {
            401, 403 -> "密钥无效或被撤销（HTTP $code）—— 去 console.typesafe.ai/api-keys 确认"
            404 -> "接口地址 404，检查是不是官方端点变了"
            429 -> "被限流了（HTTP 429），等一会儿再试"
            in 500..599 -> "接口服务端错误 HTTP $code"
            else -> "HTTP $code" + if (brief.isEmpty()) "" else "：$brief"
        }
    }
}
