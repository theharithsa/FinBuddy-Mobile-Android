package app.myfinbuddy.android

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Optional weights are shared across workspaces on this installation.
 * No prompt, profile, telemetry client, user credentials or ledger enter the download path.
 */
internal class LocalChat(private val context: Context) {
    private val weights get() = File(context.noBackupFilesDir, "finbuddy-qwen3-v1.litertlm")
    private val cache get() = File(context.cacheDir, "chat-weights-v1")
    private val memory get() = ActivityManager.MemoryInfo().also {
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(it)
    }
    val supported get() = Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.any {
        it == "arm64-v8a" || it == "x86_64"
    } && memory.totalMem >= 3_400_000_000L

    suspend fun installed() = withContext(Dispatchers.IO) { weights.length() == bytes }

    suspend fun remove() = withContext(Dispatchers.IO) {
        lock.withLock {
            check(!weights.exists() || weights.delete())
            cache.deleteRecursively()
        }
    }

    suspend fun install(progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(supported)
            val storage = context.getSystemService(StorageManager::class.java)
            val volume = storage.getUuidForPath(context.noBackupFilesDir)
            val part = File(context.cacheDir, "chat.download")
            part.delete()
            check(storage.getAllocatableBytes(volume) > bytes + 200_000_000L)
            val client = OkHttpClient.Builder().followSslRedirects(false)
                .readTimeout(25, TimeUnit.SECONDS).build()
            val call = client.newCall(Request.Builder().url(url).build())
            call.execute().use { response ->
                check(response.isSuccessful && response.request.url.isHttps)
                val body = checkNotNull(response.body)
                check(body.contentLength() in listOf(-1L, bytes))
                try {
                    part.outputStream().buffered().use { output ->
                        verifyModel(body.byteStream(), bytes, checksum) { buffer, length, percent ->
                            output.write(buffer, 0, length)
                            progress(percent)
                        }
                    }
                    currentCoroutineContext().ensureActive()
                    check(part.renameTo(weights))
                } finally {
                    part.delete()
                }
            }
        }
    }

    // A new, bounded native session per answer keeps KV state out of subsequent conversations.
    // The engine never receives a tool binding. Only user input is parsed as a possible action.
    suspend fun generate(request: ChatRequest): String = withContext(Dispatchers.IO) {
        lock.withLock {
            check(supported && memory.let { !it.lowMemory && it.availMem > 1_000_000_000L })
            weights.inputStream().use { verifyModel(it, bytes, checksum) }
            Engine.setNativeMinLogSeverity(LogSeverity.INFINITY)
            val config = EngineConfig(modelPath = weights.path, backend = Backend.CPU(),
                maxNumTokens = 1280, cacheDir = cache.apply { mkdirs() }.path)
            Engine(config).use { engine ->
                engine.initialize()
                currentCoroutineContext().ensureActive()
                val messages = request.history.flatMap { (q, a) -> listOf(Message.user(q), Message.model(a)) }
                val options = ConversationConfig(
                    systemInstruction = Contents.of(request.instructions),
                    initialMessages = messages, automaticToolCalling = false,
                    samplerConfig = SamplerConfig(topK = 12, topP = 0.85, temperature = 0.35, seed = 42),
                    maxOutputToken = 144,
                )
                engine.createConversation(options).use { session ->
                    val result = StringBuilder()
                    try {
                        session.sendMessageAsync(request.question).collect { token ->
                            currentCoroutineContext().ensureActive()
                            for (part in token.contents.contents) if (part is Content.Text) result.append(part.text)
                        }
                    } finally {
                        if (!currentCoroutineContext().isActive) session.cancelProcess()
                    }
                    result.toString()
                }
            }
        }
    }

    companion object {
        private val lock = Mutex()
        const val bytes = 347_251_840L
        const val checksum = "2df6821ec12702dafd33915e7a1a1adc7c4b053f3672fd9555dfaf3a114c4139"
        const val url = "https://huggingface.co/litert-community/Qwen3-0.6B-int4/resolve/" +
            "677c3daa175e7950962460ef052355a7f92e3049/qwen3_0.6b_nothink_q4_block32_ekv1280.litertlm"
    }
}

internal suspend fun verifyModel(
    stream: InputStream, size: Long, sha256: String,
    copy: (ByteArray, Int, Int) -> Unit = { _, _, _ -> },
) {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var count = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val length = stream.read(buffer)
        if (length == -1) break
        count += length
        check(count <= size)
        hash.update(buffer, 0, length)
        copy(buffer, length, (count * 100 / size).toInt())
    }
    check(count == size && hash.digest().joinToString("") { "%02x".format(it) } == sha256)
}
