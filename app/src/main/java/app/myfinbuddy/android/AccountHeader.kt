package app.myfinbuddy.android

import android.graphics.BitmapFactory
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal fun greeting(hour: Int, displayName: String?): String {
    val time = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        else -> "Good evening"
    }
    val first = displayName?.trim()?.takeIf { '@' !in it }?.takeWhile { !it.isWhitespace() }
    return if (first.isNullOrEmpty()) time else "$time, $first"
}

private val FirebaseUser.googleIdentity get() = providerData.firstOrNull { it.providerId == "google.com" }
private val FirebaseUser.personName get() =
    googleIdentity?.displayName?.takeIf { it.isNotBlank() } ?: displayName

// Fetch an avatar without a Firebase token, cookies, redirects or a disk cache.
private val photos by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(7, TimeUnit.SECONDS).build()
}
internal fun googleAvatarUrl(value: String?) = value?.toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
        (it.host.endsWith(".googleusercontent.com") || it.host == "googleusercontent.com" || it.host == "lh3.google.com")
}

internal suspend fun avatarBitmap(photo: String, client: OkHttpClient = photos): ImageBitmap? = withContext(Dispatchers.IO) {
    val url = googleAvatarUrl(photo) ?: return@withContext null
    client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        if (!response.isSuccessful) return@use null
        val source = response.body?.source() ?: return@use null
        if (source.request(1_048_577)) return@use null
        val bytes = source.readByteArray()
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth !in 1..4096 || options.outHeight !in 1..4096) return@use null
        options.inJustDecodeBounds = false
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 384)
            options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }
}

private val LocalPhoto = compositionLocalOf<ImageBitmap?> { null }

@Composable
internal fun AccountPhotoProvider(user: FirebaseUser?, content: @Composable () -> Unit) {
    val url = (user?.googleIdentity?.photoUrl ?: user?.photoUrl)?.toString()
    key(user?.uid, url) {
        val image by produceState<ImageBitmap?>(null) {
            if (url != null) {
                value = try { avatarBitmap(url) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
        }
        CompositionLocalProvider(LocalPhoto provides image, content = content)
    }
}

@Composable
internal fun AccountPhoto(vm: BuddyModel, size: Dp = 46.dp) {
    val photo = if (vm.cloud) LocalPhoto.current else null
    val cs = MaterialTheme.colorScheme
    Box(Modifier.size(size).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
        val initials = vm.signedInUser?.personName?.trim()?.split(Regex("\\s+"))
            ?.take(2)?.joinToString("") { it.take(1) }?.uppercase().orEmpty()
        when {
            vm.local -> Glyph("LockKeyhole", 22, cs.primary)
            vm.demo -> Text("AR", color = cs.primary, style = MaterialTheme.typography.titleMedium)
            initials.isEmpty() -> Glyph("User", 24, cs.primary)
            else -> Text(initials, color = cs.primary, style = MaterialTheme.typography.titleMedium)
        }
        AnimatedVisibility(photo != null, enter = fadeIn(), exit = ExitTransition.None) {
            if (photo != null) Image(photo, "Google profile photo", Modifier.size(size), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
internal fun AccountSummary(vm: BuddyModel) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AccountPhoto(vm, 52.dp)
        Column(Modifier.weight(1f)) {
            Text(vm.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            vm.signedInUser?.email?.takeIf { it != vm.name }?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun HomeHeader(vm: BuddyModel) {
    var switch by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val person = if (vm.demo) "Ananya" else vm.signedInUser?.personName
    val profileLabel = when {
        vm.local -> "Private offline"
        vm.demo -> "Sample household"
        else -> vm.activeProfileName
    }
    val pending = vm.rows("invitations").size
    val narrow = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp().value / fontScale < 370f
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
            .then(if (vm.cloud) Modifier.clickable(enabled = !vm.busy, onClickLabel = "Switch profile") { switch = true }
                .semantics { contentDescription = "Switch profile, current profile $profileLabel" } else Modifier)
            .heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 11.dp)) {
            AccountPhoto(vm, if (narrow) 38.dp else 46.dp)
            Column(Modifier.weight(1f)) {
                Text(greeting(vm.hour, person), fontSize = if (narrow) 16.sp else 18.sp, lineHeight = if (narrow) 20.sp else 22.sp,
                    letterSpacing = (-.4).sp, fontWeight = FontWeight.SemiBold, maxLines = if (narrow) 3 else 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(profileLabel, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium,
                        color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (vm.cloud) {
                        Glyph("ChevronDown", 17, cs.primary)
                        if (pending > 0) Badge { Text("$pending") }
                    }
                }
            }
        }
        SmallButton(if (vm.masked) "EyeOff" else "Eye", if (vm.masked) "Show amounts" else "Hide amounts") {
            vm.masked = !vm.masked
        }
        if (!narrow) SmallButton("Settings", "Settings") { vm.go("settings") }
    }
    if (switch && vm.cloud) ProfilePicker(vm) { switch = false }
}

