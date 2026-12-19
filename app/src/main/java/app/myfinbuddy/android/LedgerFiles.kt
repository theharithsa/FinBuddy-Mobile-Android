package app.myfinbuddy.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import androidx.exifinterface.media.ExifInterface
import androidx.core.graphics.createBitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private const val maxAttachmentBytes = 5 * 1024 * 1024

internal fun temporaryReceipt(context: Context, extension: String): File {
    val directory = File(context.cacheDir, "receipts").apply { mkdirs() }
    return File.createTempFile("bill-", ".$extension", directory)
}

internal suspend fun importReceipt(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
    require(uri.scheme == "content")
    val extension = when (context.contentResolver.getType(uri)) {
        "application/pdf" -> "pdf"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> throw IllegalArgumentException("Choose a JPEG, PNG, WebP or PDF file.")
    }
    val local = temporaryReceipt(context, extension)
    try {
        val stream = context.contentResolver.openInputStream(uri) ?: error("Cannot open file")
        stream.use { input ->
            local.outputStream().use { output ->
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    total += count
                    require(total <= maxAttachmentBytes) { "This file exceeds 5 MB. Choose a smaller receipt." }
                    output.write(buffer, 0, count)
                }
                require(total > 0) { "This file is empty." }
            }
        }
        local
    } catch (e: Exception) {
        local.delete()
        throw e
    }
}

private fun decodeReceiptImage(file: File): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "This image could not be opened." }
    val options = BitmapFactory.Options()
    while (maxOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize.coerceAtLeast(1) > 2560) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    val raw = BitmapFactory.decodeFile(file.path, options) ?: error("Cannot read photo")
    val orientation = runCatching {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrNull()
    val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> return raw
    }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(degrees) }, true)
        .also { if (it !== raw) raw.recycle() }
}

private fun pdfImage(page: PdfRenderer.Page): Bitmap {
    val ratio = minOf(1700f / page.width.coerceAtLeast(1), 2400f / page.height.coerceAtLeast(1))
    val bitmap = createBitmap((page.width * ratio).roundToInt().coerceAtLeast(1),
        (page.height * ratio).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(Color.WHITE)
    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
    return bitmap
}

private inline fun <T> File.withPdf(block: (PdfRenderer) -> T): T =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use(block)
    }

/** Stitch labels and prices that OCR placed in separate columns on the same printed line. */
private suspend fun TextRecognizer.readImage(bitmap: Bitmap): String {
    val result = process(InputImage.fromBitmap(bitmap, 0)).await()
    val lines = result.textBlocks.flatMap { it.lines }
    if (lines.any { it.boundingBox == null }) return result.text
    val ordered = lines.sortedBy { it.boundingBox!!.centerY() }
    val rows = mutableListOf<MutableList<com.google.mlkit.vision.text.Text.Line>>()
    for (line in ordered) {
        val rect = line.boundingBox!!
        val previous = rows.lastOrNull()?.firstOrNull()?.boundingBox
        if (previous == null || abs(previous.centerY() - rect.centerY()) > minOf(previous.height(), rect.height()) * .5f) {
            rows.add(mutableListOf(line))
        } else rows.last().add(line)
    }
    return rows.joinToString("\n") { row -> row.sortedBy { it.boundingBox!!.left }.joinToString(" ") { it.text } }
}

internal suspend fun recognizeBill(file: File, fromCamera: Boolean, methods: List<String>): BillHints = withContext(Dispatchers.IO) {
    var partial = false
    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val text = try {
        if (file.extension == "pdf") {
            file.withPdf { pdf ->
                partial = pdf.pageCount > 3
                buildString {
                    for (index in 0 until minOf(pdf.pageCount, 3)) {
                        val image = pdf.openPage(index).use { pdfImage(it) }
                        appendLine(reader.readImage(image))
                        image.recycle()
                    }
                }
            }
        } else {
            val image = decodeReceiptImage(file)
            if (fromCamera) {
                // Re-encode the photo to shed location metadata and constrain the attachment size.
                file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
            }
            require(file.length() in 1L..maxAttachmentBytes.toLong()) { "Choose a photo under 5 MB." }
            reader.readImage(image).also { image.recycle() }
        }
    } finally {
        reader.close()
    }
    readBillHints(text, methods).copy(multiplePages = partial)
}

internal suspend fun receiptPreview(file: File, index: Int = 0): Pair<Bitmap, Int> = withContext(Dispatchers.IO) {
    if (file.extension == "pdf") {
        file.withPdf { pdf -> pdf.openPage(index).use { pdfImage(it) } to pdf.pageCount }
    } else decodeReceiptImage(file) to 1
}

internal suspend fun savedReceipt(context: Context, vm: BuddyModel, row: Rec): File = withContext(Dispatchers.IO) {
    val bytes = vm.receipt(row)
    require(bytes.isNotEmpty() && bytes.size <= maxAttachmentBytes)
    val isPdf = bytes.size >= 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "%PDF"
    temporaryReceipt(context, if (isPdf) "pdf" else "jpg").also { it.writeBytes(bytes) }
}
