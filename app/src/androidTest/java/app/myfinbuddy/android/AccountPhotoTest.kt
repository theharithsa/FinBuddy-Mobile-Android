package app.myfinbuddy.android

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountPhotoTest {
    @Test fun loadsABoundedPhotoWithoutSendingCredentialsAndFallsBackOnFailure() {
        val url = "https://lh3.googleusercontent.com/a/example"
        val encoded = ByteArrayOutputStream().use { out ->
            Bitmap.createBitmap(768, 768, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        var bytes = encoded
        var count = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertNull(request.header("Authorization"))
            assertNull(request.header("Cookie"))
            count++
            Response.Builder().request(request).code(200).protocol(Protocol.HTTP_1_1)
                .message("OK").body(bytes.toResponseBody("image/png".toMediaType())).build()
        }.build()
        runBlocking {
            val image = checkNotNull(avatarBitmap(url, client))
            assertEquals(384, image.width)
            assertEquals(384, image.height)
            bytes = byteArrayOf(1, 2)
            assertNull(avatarBitmap(url, client))
            bytes = ByteArray(1_048_577)
            assertNull(avatarBitmap(url, client))
            assertNull(avatarBitmap("https://other.example.org/a/example", client))
            assertEquals(3, count)
        }
    }
}
