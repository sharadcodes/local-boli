package `in`.sharadraj.localboli.ai

import `in`.sharadraj.localboli.Problem
import `in`.sharadraj.localboli.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** Any server that speaks OpenAI's chat completions API: a cloud provider, or Ollama / LM Studio on the home network. */
class AiClient(private val key: () -> String) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun complete(config: AiConfig, system: String, user: String): String {
        val body = buildJsonObject {
            put("model", config.model.trim())
            put("stream", false)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", system) }
                addJsonObject { put("role", "user"); put("content", user) }
            }
        }
        val answer = request(config.url, "chat/completions", body.toString())
        // half an answer must never replace a whole text
        if (runCatching { answer.getValue("choices").jsonArray.first().jsonObject.getValue("finish_reason").jsonPrimitive.content }.getOrNull() == "length") throw Problem(R.string.error_ai_long)
        return Prompts.unwrap(content(answer)).ifEmpty { throw Problem(R.string.error_ai_empty) }
    }

    suspend fun models(url: String): List<String> =
        (request(url, "models", null)["data"] as? JsonArray).orEmpty().mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull }.sorted()

    internal fun content(answer: JsonObject): String {
        val message = runCatching { answer.getValue("choices").jsonArray.first().jsonObject.getValue("message").jsonObject }.getOrNull() ?: throw Problem(R.string.error_ai_unreadable)
        return when (val c = message["content"]) {
            is JsonPrimitive -> c.contentOrNull.orEmpty()
            is JsonArray -> c.joinToString("") { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty() }
            else -> ""
        }
    }

    private suspend fun request(base: String, path: String, body: String?): JsonObject = withContext(Dispatchers.IO) {
        val uri = endpoint(base, path)
        val secret = key()
        runInterruptible {
            val c = uri.toURL().openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000
                c.readTimeout = 45_000
                // a redirect could carry the key to another server
                c.instanceFollowRedirects = false
                c.setRequestProperty("Accept", "application/json")
                if (secret.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $secret")
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.encodeToByteArray()) }
                }
                val code = c.responseCode
                val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
                if (code !in 200..299) throw problem(code, text)
                runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { throw Problem(R.string.error_ai_unreadable) }
            } catch (e: java.net.UnknownHostException) {
                throw Problem(R.string.error_ai_unreachable, uri.host)
            } catch (e: java.net.SocketTimeoutException) {
                throw Problem(R.string.error_ai_slow, uri.host)
            } catch (e: java.net.ConnectException) {
                throw Problem(R.string.error_ai_unreachable, uri.host)
            } finally {
                c.disconnect()
            }
        }
    }

    private fun problem(code: Int, body: String): IOException {
        val message = runCatching { json.parseToJsonElement(body).jsonObject.getValue("error").let { (it as? JsonPrimitive)?.contentOrNull ?: it.jsonObject.getValue("message").jsonPrimitive.content } }.getOrNull()
        return when (code) {
            401, 403 -> Problem(R.string.error_ai_key)
            404 -> message?.let { IOException(it.take(200)) } ?: Problem(R.string.error_ai_not_found)
            429 -> Problem(R.string.error_ai_limit)
            else -> message?.let { IOException(it.take(200)) } ?: Problem(R.string.error_server, code)
        }
    }

    companion object {
        /** Builds the address of [path], accepting a base with or without the path people tend to paste along. */
        fun endpoint(base: String, path: String): URI {
            val clean = base.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models")
            val uri = runCatching { URI(if ("://" in clean) clean else "https://$clean") }.getOrNull()
            if (uri?.host.isNullOrEmpty()) throw Problem(R.string.error_address)
            if (uri!!.scheme != "https" && !(uri.scheme == "http" && isLocal(uri.host))) throw Problem(R.string.error_https)
            return URI("$uri/$path")
        }

        /** Unencrypted http is only for this phone and the home network. */
        fun isLocal(host: String): Boolean {
            if (host == "localhost" || host.endsWith(".local") || host == "[::1]") return true
            val p = host.split('.').map { it.toIntOrNull() ?: return false }
            if (p.size != 4) return false
            return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) || (p[0] == 100 && p[1] in 64..127)
        }
    }
}
