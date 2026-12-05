package com.yvgui.mediafilter.data.cloud

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import com.yvgui.mediafilter.domain.cloud.CloudConfigException
import com.yvgui.mediafilter.domain.cloud.CloudEndpoint
import com.yvgui.mediafilter.domain.cloud.CloudParseException
import com.yvgui.mediafilter.domain.cloud.CloudPrompt
import com.yvgui.mediafilter.domain.cloud.CloudRequestException
import com.yvgui.mediafilter.domain.cloud.CloudRetryableException
import com.yvgui.mediafilter.domain.cloud.CloudTagResult
import com.yvgui.mediafilter.domain.cloud.CloudUsage
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.Reader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Minimal OpenAI-compatible Chat Completions client. Blocking on purpose: the upload
 * worker calls it from Dispatchers.IO and runs a few requests in parallel. Never logs
 * the key, Authorization header or response body.
 */
class CloudClient {

    /** Requests currently on the wire; abort() disconnects every one of them. */
    private val connections = ConcurrentHashMap.newKeySet<HttpURLConnection>()

    /** Bumped by abort() so an in-flight request can tell a cancel from a network error. */
    @Volatile
    private var abortGeneration = 0L

    /** Disconnects every in-flight request; the waiting workers see an IOException. */
    fun abort() {
        abortGeneration += 1
        connections.forEach { runCatching { it.disconnect() } }
        connections.clear()
    }

    fun requestTags(
        endpoint: String,
        model: String,
        apiKey: String,
        frames: List<ByteArray>,
        vocabulary: List<String>,
    ): CloudTagResult {
        require(frames.isNotEmpty()) { "没有可上传的缩略帧" }
        val body = buildTaggingBody(model, frames, vocabulary)
        val response = post(endpoint, apiKey, body)
        val payload = extractPayload(response)
        val message = payload.message ?: throw CloudParseException()
        return CloudTagResult(
            tags = CloudPrompt.parseResponse(message, vocabulary),
            usage = payload.usage,
        )
    }

    /** Sends a tiny generated image; 200 plus a parseable choices payload means OK. */
    fun testConnection(
        endpoint: String,
        model: String,
        apiKey: String,
    ): Long {
        val started = System.currentTimeMillis()
        val frame = testFrame()
        val body = JSONObject()
            .put("model", model)
            .put("temperature", 0)
            .put("max_tokens", 16)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", "只回复 OK，不要解释。"),
                    )
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "content",
                                JSONArray()
                                    .put(JSONObject().put("type", "text").put("text", "连接测试"))
                                    .put(
                                        JSONObject()
                                            .put("type", "image_url")
                                            .put(
                                                "image_url",
                                                JSONObject().put(
                                                    "url",
                                                    "data:image/jpeg;base64," +
                                                        Base64.encodeToString(frame, Base64.NO_WRAP),
                                                ),
                                            ),
                                    ),
                            ),
                    ),
            )
            .toString()
        val response = post(endpoint, apiKey, body)
        if (extractPayload(response).message == null) throw CloudParseException()
        return System.currentTimeMillis() - started
    }

    // ---------------------------------------------------------------- request

    private fun buildTaggingBody(
        model: String,
        frames: List<ByteArray>,
        vocabulary: List<String>,
    ): String {
        val userContent = JSONArray()
            .put(
                JSONObject()
                    .put("type", "text")
                    .put("text", CloudPrompt.userPrompt(vocabulary, frames.size)),
            )
        frames.forEach { frame ->
            userContent.put(
                JSONObject()
                    .put("type", "image_url")
                    .put(
                        "image_url",
                        JSONObject().put(
                            "url",
                            "data:image/jpeg;base64," +
                                Base64.encodeToString(frame, Base64.NO_WRAP),
                        ),
                    ),
            )
        }
        return JSONObject()
            .put("model", model)
            .put("temperature", 0)
            .put("max_tokens", 256)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", CloudPrompt.SYSTEM_PROMPT),
                    )
                    .put(JSONObject().put("role", "user").put("content", userContent)),
            )
            .toString()
    }

    private fun post(endpoint: String, apiKey: String, body: String): String {
        val generation = abortGeneration
        val url = URL(CloudEndpoint.chatUrl(endpoint))
        val http = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doOutput = true
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        connections.add(http)
        try {
            http.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = http.responseCode
            if (code !in 200..299) throw statusException(code, errorDetail(http))
            val text = http.inputStream.bufferedReader(Charsets.UTF_8).use { readLimited(it) }
            if (text.isBlank()) throw CloudParseException()
            return text
        } catch (e: CloudRequestException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw CloudRetryableException("请求超时")
        } catch (e: SSLException) {
            throw CloudConfigException("证书校验失败")
        } catch (e: UnknownHostException) {
            throw CloudRetryableException("无法连接云端服务")
        } catch (e: IOException) {
            if (generation != abortGeneration) throw CloudRetryableException("已中断")
            throw CloudRetryableException("网络请求失败")
        } finally {
            connections.remove(http)
            // Do not disconnect a completed request: the socket goes back to the HTTP
            // keep-alive pool, so the next request skips the TCP/TLS handshake. abort()
            // disconnects the ones that must be cut off.
        }
    }

    /** Reads at most a short error message from the body; never logs it. */
    private fun errorDetail(http: HttpURLConnection): String? = runCatching {
        val stream = http.errorStream ?: return null
        val text = stream.bufferedReader(Charsets.UTF_8).use { reader ->
            val buffer = CharArray(4 * 1024)
            val out = StringBuilder()
            while (out.length < 4 * 1024) {
                val read = reader.read(buffer)
                if (read < 0) break
                out.append(buffer, 0, read)
            }
            out.toString()
        }
        val parsed = runCatching {
            JSONObject(text).optJSONObject("error")?.optString("message")
        }.getOrNull()
        (parsed?.takeIf { it.isNotBlank() } ?: text)
            .trim()
            .take(160)
            .ifBlank { null }
    }.getOrNull()

    private fun statusException(code: Int, detail: String? = null): CloudRequestException {
        fun message(base: String): String =
            if (detail.isNullOrBlank()) base else "$base：$detail"
        return when (code) {
            400 -> CloudConfigException(message("请求被拒绝：检查端点与模型"))
            401 -> CloudConfigException(message("API Key 无效或已过期"))
            403 -> CloudConfigException(message("API Key 没有访问权限"))
            404 -> CloudConfigException(message("端点不存在：检查基础地址"))
            408 -> CloudRetryableException(message("请求超时"))
            413 -> CloudConfigException(message("缩略帧过大，服务拒绝接收"))
            429 -> CloudRetryableException(message("请求过于频繁"))
            in 300..399 -> CloudConfigException(message("端点发生重定向，请填写最终地址"))
            in 500..599 -> CloudRetryableException(message("云端服务异常"))
            else -> CloudConfigException(message("请求失败：HTTP $code"))
        }
    }

    // ---------------------------------------------------------------- response

    private data class Payload(val message: String?, val usage: CloudUsage?)

    /** Returns message content and provider usage; null message when choices are unusable. */
    private fun extractPayload(raw: String): Payload {
        val root = runCatching { JSONTokener(raw).nextValue() as? JSONObject }.getOrNull()
            ?: return Payload(null, null)
        val usage = CloudUsage.fromJson(root.optJSONObject("usage"))
        val choices = root.optJSONArray("choices") ?: return Payload(null, usage)
        val message = choices.optJSONObject(0)?.optJSONObject("message")
            ?: return Payload(null, usage)
        val content = message.opt("content") ?: return Payload("", usage)
        val text = when (content) {
            is String -> content
            is JSONArray -> buildString {
                for (index in 0 until content.length()) {
                    val part = content.optJSONObject(index) ?: continue
                    if (part.optString("type") == "text") append(part.optString("text", ""))
                }
            }
            // A few compatible proxies wrap the text instead of returning a plain string.
            is JSONObject -> content.optString("text").ifBlank {
                content.optString("content")
            }
            else -> ""
        }
        return Payload(text, usage)
    }

    private fun readLimited(reader: Reader): String {
        val buffer = CharArray(8 * 1024)
        val out = StringBuilder()
        while (out.length < MAX_RESPONSE_CHARS) {
            val read = reader.read(buffer)
            if (read < 0) break
            out.append(buffer, 0, read)
        }
        return out.toString()
    }

    private fun testFrame(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(76, 141, 120))
        return try {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
                out.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
        const val MAX_RESPONSE_CHARS = 1_000_000
    }
}
