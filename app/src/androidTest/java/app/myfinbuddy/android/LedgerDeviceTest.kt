package app.myfinbuddy.android

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LedgerDeviceTest {
    @Test fun readLocalPdfAndPreviewIt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = temporaryReceipt(context, "pdf")
        try {
            val document = PdfDocument()
            try {
                val page = document.startPage(PdfDocument.PageInfo.Builder(640, 840, 1).create())
                val font = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textSize = 32f
                    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                }
                page.canvas.drawColor(Color.WHITE)
                listOf("Fresh Grocer", "Invoice date 13 Dec 2026", "Grand total 1280.00",
                    "Coupon 30.00", "Amount paid 1250.00").forEachIndexed { i, line ->
                    page.canvas.drawText(line, 64f, 88f + 88f * i, font)
                }
                document.finishPage(page)
                file.outputStream().use { document.writeTo(it) }
            } finally { document.close() }
            runBlocking {
                val (image, count) = receiptPreview(file)
                assertEquals(1, count)
                image.recycle()
                val hint = recognizeBill(file, false, emptyList())
                assertNotNull(hint.merchant)
                assertEquals("1250", hint.amount)
                assertEquals("2026-12-13", hint.date.toString())
            }
        } finally {
            file.delete()
        }
    }
}
