package app.myfinbuddy.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Device-only books never enter a Firebase session. Attachments have separate authenticated files. */
internal class LocalBooks(context:Context) {
    private companion object {
        val ledgerLock = Mutex()
    }

    private val dir=File(context.noBackupFilesDir,"books").apply { mkdirs() }
    private val name="finbuddy.personal.v1"
    private val key:SecretKey by lazy {
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(name,null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun save(id:String,bytes:ByteArray) {
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        cipher.updateAAD(id.toByteArray())
        val encrypted=cipher.doFinal(bytes)
        val file=AtomicFile(File(dir,id))
        val stream=file.startWrite()
        try {
            stream.write(cipher.iv)
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error:Exception) {
            file.failWrite(stream)
            throw error
        }
    }
    private fun read(id:String):ByteArray {
        val bytes=AtomicFile(File(dir,id)).readFully()
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key,GCMParameterSpec(128,bytes,0,12))
        cipher.updateAAD(id.toByteArray())
        return cipher.doFinal(bytes,12,bytes.size-12)
    }
    private fun decode(value:Any?):Any?=when(value) {
        JSONObject.NULL,null->null
        is JSONArray->List(value.length()){ decode(value.get(it)) }
        is JSONObject->value.keys().asSequence().associateWith { decode(value.get(it)) }
        else->value
    }
    @Suppress("UNCHECKED_CAST")
    private fun readLedger(): Books =
        if (!File(dir,"ledger").exists() && !File(dir,"ledger.bak").exists()) emptyMap()
        else decode(JSONObject(String(read("ledger"),Charsets.UTF_8))) as Books

    private fun writeLedger(data: Books) {
        save("ledger",JSONObject(data).toString().toByteArray())
    }

    private fun pruneReceipts(data: Books) {
        val live=data["expenses"].orEmpty().map { it.str("attachment") }.toSet()
        dir.listFiles()?.filter { it.name.startsWith("receipt-") && it.name !in live }?.forEach { it.delete() }
    }

    private suspend fun <T> locked(action: () -> T): T = withContext(Dispatchers.IO) {
        ledgerLock.withLock { action() }
    }

    suspend fun load(): Books = locked(::readLedger)

    suspend fun write(data: Books) = locked {
        writeLedger(data)
        pruneReceipts(data)
    }

    // Expense imports and edits read the latest file while holding the same lock.
    suspend fun update(prune: Boolean = false, change: (Books) -> Books): Books = locked {
        val before = readLedger()
        val after = change(before)
        if (after != before) {
            writeLedger(after)
            if (prune) pruneReceipts(after)
        }
        after
    }

    private fun storeReceipt(file: File): String {
        val id="receipt-"+UUID.randomUUID()
        save(id,file.readBytes())
        return id
    }

    suspend fun attach(file: File): String = locked { storeReceipt(file) }

    suspend fun saveExpense(item: Rec, file: File?, removeReceipt: Boolean): Books = update(prune = true) { books ->
        val receipt = when {
            file != null -> mapOf("hasReceipt" to true, "receiptFileName" to "receipt." + file.extension,
                "attachment" to storeReceipt(file))
            removeReceipt -> mapOf("hasReceipt" to false, "receiptFileName" to null, "attachment" to null)
            else -> emptyMap()
        }
        books.upsert("expenses", item + receipt)
    }

    suspend fun receipt(row:Rec):ByteArray=locked {
        val id=row.str("attachment")
        require(id.matches(Regex("receipt-[0-9a-f-]+")))
        read(id)
    }
}
