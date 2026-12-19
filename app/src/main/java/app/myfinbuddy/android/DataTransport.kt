package app.myfinbuddy.android

import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal class DataApiException(val status: Int, message: String, val code: String = "") : IOException(message)

private val client by lazy {
    OkHttpClient.Builder()
        // Release idle sockets before a short-lived server closes them between profile switches.
        .connectionPool(ConnectionPool(5, 4, TimeUnit.SECONDS))
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(50, TimeUnit.SECONDS)
        .build()
}

// Reconnect stale pooled connections on reads only. Never replay a write automatically.
private val readClient by lazy { client.newBuilder().retryOnConnectionFailure(true).build() }

private fun decodeJson(value: Any?): Any? = when {
    value == null || value === JSONObject.NULL -> null
    value is JSONObject -> value.keys().asSequence().associateWith { decodeJson(value.get(it)) }
    value is JSONArray -> List(value.length()) { decodeJson(value.get(it)) }
    else -> value
}

private fun encodeJson(value: Any?): Any = when (value) {
    null -> JSONObject.NULL
    is Map<*, *> -> JSONObject().also { obj -> value.forEach { (k, v) -> obj.put(k as String, encodeJson(v)) } }
    is List<*> -> JSONArray().also { arr -> value.forEach { arr.put(encodeJson(it)) } }
    is String, is Boolean, is Number -> value
    else -> throw IllegalArgumentException("Unexpected request field.")
}

@Suppress("UNCHECKED_CAST")
private fun readResponse(payload: ByteArray): Rec {
    if (payload.isEmpty()) return emptyMap()
    val result = decodeJson(JSONTokener(String(payload, Charsets.UTF_8)).nextValue())
    return when (result) {
        is List<*> -> mapOf("items" to result)
        is Map<*, *> -> result as Rec
        else -> throw IOException("Unexpected reply from FinBuddy.")
    }
}

internal const val DOWNLOAD_LIMIT = 10L * 1024 * 1024

/** One signed-in session per operation. Never forward a Firebase credential across redirects. */
internal class DataTransport(environment: String, private val token: String) {
    private val base = if (BuildConfig.USE_EMULATORS) {
        "http://127.0.0.1:5001/demo-finbuddy/asia-south1/finbuddyApi/api/v1"
    } else when (environment) {
        "prod" -> "https://myfinbuddy.app/api/v1"
        "preprod" -> "https://preprod.myfinbuddy.app/api/v1"
        else -> error("Unknown data environment.")
    }

    suspend fun json(
        method: String, path: String, body: Rec? = null, requestId: String? = null, revision: Long? = null
    ): Rec = withContext(Dispatchers.IO) {
        val payload = exchange(method, path, body, requestId, revision, false)
        try {
            readResponse(payload)
        } catch (_: JSONException) {
            throw IOException("FinBuddy returned an unexpected response. Refresh and try again.")
        }
    }

    suspend fun binary(path: String): ByteArray = withContext(Dispatchers.IO) {
        exchange("GET", path, null, null, null, true)
    }

    private fun exchange(
        method: String, path: String, body: Rec?, requestId: String?, revision: Long?, binary: Boolean
    ): ByteArray {
        val route = path.removePrefix("/api/v1/").trimStart('/')
        require(route.isNotBlank() && !route.contains('\\') && route.split('/').none { it == ".." })
        require(method in setOf("GET", "POST", "PATCH", "DELETE"))
        val content = when {
            body != null -> encodeJson(body).toString().toRequestBody("application/json".toMediaType())
            method == "POST" || method == "PATCH" -> ByteArray(0).toRequestBody(null)
            else -> null
        }
        val request = Request.Builder().url("$base/$route").method(method, content)
            .header("Authorization", "Bearer $token")
            .header("Cache-Control", "no-store")
            .apply {
                if (requestId != null) header("Idempotency-Key", requestKey(requestId))
                if (revision != null) header("If-Match", revision.toString())
            }.build()
        val transport = if (method == "GET") readClient else client
        return transport.newCall(request).execute().use { response ->
            val stream = response.body?.source()
            val limit = when {
                !response.isSuccessful -> 64L * 1024
                binary -> DOWNLOAD_LIMIT
                else -> 4L * 1024 * 1024
            }
            if (stream?.request(limit + 1) == true) throw IOException("FinBuddy returned too much data.")
            val bytes = stream?.readByteArray() ?: ByteArray(0)
            if (!response.isSuccessful) {
                val error = try {
                    JSONObject(String(bytes, Charsets.UTF_8)).optJSONObject("error")
                } catch (_: JSONException) { null }
                val fallback = when (response.code) {
                    401 -> "Sign in again to continue."
                    403 -> "This account no longer has access."
                    409 -> "The record changed. Refresh before saving."
                    else -> "FinBuddy could not complete this request. Please try again."
                }
                val detail = error?.optString("message")?.takeIf { it.isNotBlank() && it.length <= 240 }
                throw DataApiException(response.code, detail ?: fallback, error?.optString("code").orEmpty())
            }
            if (!binary && response.code != 204 && response.body?.contentType()?.subtype != "json") {
                throw IOException("FinBuddy returned an unexpected response.")
            }
            bytes
        }
    }
}

internal class DataReceipt(file: File) {
    val name = file.name.take(240)
    val bytes: ByteArray
    val type: String
    val extension: String
    init {
        val maxBytes = 5L * 1024 * 1024
        require(file.isFile && file.length() in 1..maxBytes) { "Select a receipt up to 5 MB." }
        bytes = file.readBytes()
        require(bytes.size <= maxBytes) { "Select a receipt up to 5 MB." }
        fun prefix(signature: String) = bytes.size >= signature.length &&
            signature.indices.all { bytes[it] == signature[it].code.toByte() }
        type = when {
            prefix("%PDF-") -> "application/pdf"
            prefix("\u00ff\u00d8\u00ff") -> "image/jpeg"
            prefix("\u0089PNG\r\n\u001A\n") -> "image/png"
            prefix("RIFF") && bytes.size >= 12 && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
            else -> throw IllegalArgumentException("Choose a JPEG, PNG, WebP or PDF.")
        }
        extension = type.substringAfter('/')
    }

    fun payload(): Rec = mapOf(
        "name" to name, "type" to type, "bytes" to Base64.getEncoder().encodeToString(bytes)
    )
}

