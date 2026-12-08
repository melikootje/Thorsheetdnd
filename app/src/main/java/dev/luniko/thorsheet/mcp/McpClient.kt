package dev.luniko.thorsheet.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

/**
 * A minimal MCP client over Streamable HTTP: JSON-RPC 2.0 POSTs, answered either as
 * plain JSON or as a short Server-Sent Events stream. Only what this app needs:
 * initialize, then tools/call.
 */
class McpClient(
    private val http: OkHttpClient,
    private val endpoint: String,
    private val token: suspend (forceRefresh: Boolean) -> String,
) {
    private val ids = AtomicInteger(1)
    private val lock = Mutex()
    private var sessionId: String? = null
    private var protocolVersion: String? = null
    private var initialized = false

    data class ToolResult(val text: String, val isError: Boolean)

    suspend fun callTool(name: String, arguments: JSONObject = JSONObject()): ToolResult = lock.withLock {
        ensureInitialized()
        val result = request("tools/call", JSONObject().put("name", name).put("arguments", arguments))
        val content = result.optJSONArray("content") ?: JSONArray()
        val text = buildString {
            for (i in 0 until content.length()) {
                val part = content.optJSONObject(i) ?: continue
                if (part.optString("type") == "text") {
                    if (isNotEmpty()) append('\n')
                    append(part.optString("text"))
                }
            }
        }
        ToolResult(text, result.optBoolean("isError", false))
    }

    private suspend fun ensureInitialized() {
        if (initialized) return
        val result = request(
            "initialize",
            JSONObject()
                .put("protocolVersion", "2025-06-18")
                .put("capabilities", JSONObject())
                .put("clientInfo", JSONObject().put("name", "ThorSheet").put("version", "0.1.0")),
            allowReinit = false,
        )
        protocolVersion = result.optString("protocolVersion").ifBlank { "2025-06-18" }
        notify("notifications/initialized")
        initialized = true
    }

    private suspend fun request(method: String, params: JSONObject, allowReinit: Boolean = true): JSONObject {
        val id = ids.getAndIncrement()
        val body = JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", params)

        var response = post(body, forceRefresh = false)
        if (response.code == 401) {
            response.close()
            response = post(body, forceRefresh = true)
        }
        if (response.code == 404 && sessionId != null && allowReinit) {
            // Session expired on the server: start a new one and try once more.
            response.close()
            sessionId = null
            initialized = false
            ensureInitialized()
            return request(method, params, allowReinit = false)
        }

        response.use { r ->
            r.header("Mcp-Session-Id")?.let { sessionId = it }
            val text = withContext(Dispatchers.IO) { r.body?.string().orEmpty() }
            val json = if (r.header("Content-Type").orEmpty().contains("text/event-stream")) {
                fromEventStream(text, id)
            } else {
                text.takeIf { it.isNotBlank() }?.let(::JSONObject)
            } ?: throw McpException("Archivist sent no answer (HTTP ${r.code})")

            json.optJSONObject("error")?.let { throw McpException(it.optString("message", "MCP error")) }
            if (!r.isSuccessful) throw McpException("Archivist answered HTTP ${r.code}")
            return json.optJSONObject("result") ?: JSONObject()
        }
    }

    private suspend fun notify(method: String) {
        val body = JSONObject().put("jsonrpc", "2.0").put("method", method)
        post(body, forceRefresh = false).close()
    }

    private suspend fun post(body: JSONObject, forceRefresh: Boolean): Response {
        val bearer = token(forceRefresh)
        val request = Request.Builder()
            .url(endpoint)
            .post(body.toString().toRequestBody(JSON))
            .header("Authorization", "Bearer $bearer")
            .header("Accept", "application/json, text/event-stream")
            .apply {
                sessionId?.let { header("Mcp-Session-Id", it) }
                protocolVersion?.let { header("MCP-Protocol-Version", it) }
            }
            .build()
        return withContext(Dispatchers.IO) { http.newCall(request).execute() }
    }

    /** Picks the JSON-RPC message with our id out of an SSE body. */
    private fun fromEventStream(body: String, id: Int): JSONObject? {
        var last: JSONObject? = null
        for (event in body.replace("\r\n", "\n").split("\n\n")) {
            val data = event.lineSequence()
                .filter { it.startsWith("data:") }
                .joinToString("\n") { it.removePrefix("data:").trimStart() }
            if (data.isBlank()) continue
            val msg = runCatching { JSONObject(data) }.getOrNull() ?: continue
            if (msg.optInt("id", -1) == id) return msg
            last = msg
        }
        return last
    }

    companion object {
        private val JSON = "application/json".toMediaType()
    }
}

class McpException(message: String) : Exception(message)
