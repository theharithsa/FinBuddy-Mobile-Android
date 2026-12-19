package app.myfinbuddy.android

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

internal const val privacyUrl = "https://myfinbuddy.app/docs/privacy-policy.html"
internal const val deletionUrl = "$privacyUrl#your-choices"
internal val googleAvailable = BuildConfig.HAS_FIREBASE && !BuildConfig.USE_EMULATORS &&
    BuildConfig.OAUTH_CLIENT_ID.isNotBlank()

/** Opens the account chooser only on a direct tap. A dismissed chooser keeps the current ledger open. */
@Composable
internal fun GoogleSignIn(vm: BuddyModel) {
    val activity = LocalActivity.current ?: return
    if (!googleAvailable) return
    val night = LocalNight.current
    OutlinedButton(
        enabled = !vm.busy,
        onClick = {
            vm.signIn { auth ->
                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.OAUTH_CLIENT_ID).build())
                    .build()
                val token = try {
                    val credential = CredentialManager.create(activity).getCredential(activity, request).credential
                    require(credential is CustomCredential &&
                        (credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL ||
                            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_SIWG_CREDENTIAL)) {
                        "Choose a Google Account to continue."
                    }
                    GoogleIdTokenCredential.createFrom(credential.data).idToken
                } catch (_: GetCredentialCancellationException) {
                    return@signIn null
                } catch (_: NoCredentialException) {
                    vm.problem = "Add a Google Account in Android settings and try again. You can also use FinBuddy offline."
                    return@signIn null
                } catch (_: GetCredentialProviderConfigurationException) {
                    vm.problem = "Google sign-in needs Google Play services. Update Play services or use FinBuddy offline."
                    return@signIn null
                } catch (_: GetCredentialException) {
                    vm.problem = "Couldn’t open Google sign-in. Check your connection and try again."
                    return@signIn null
                } catch (_: GoogleIdTokenParsingException) {
                    vm.problem = "Google couldn’t verify that account. Try signing in again."
                    return@signIn null
                }
                auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await().user
            }
        },
        shape = RoundedCornerShape(19.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (night) Color(0xff131314) else Color.White,
            contentColor = if (night) Color(0xffe3e3e3) else Color(0xff1f1f1f)
        ),
        border = BorderStroke(1.dp, if (night) Color(0xff8e918f) else Color(0xff747775)),
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
    ) {
        if (vm.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Image(painterResource(R.drawable.google_g), null, Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text("Continue with Google", fontFamily = families["Google Sans"], fontWeight = FontWeight.Medium,
            fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun SignIn(vm: BuddyModel) {
    val colors = MaterialTheme.colorScheme
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Brand()
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(if (LocalNight.current) Color(0xff252248) else Color(0xffdfdafa))) {
            Landscape(Modifier.matchParentSize().padding(top = 50.dp))
            Text("Your month,\nin view.", Modifier.padding(start = 23.dp, top = 22.dp, bottom = 125.dp),
                fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 39.sp, letterSpacing = (-1.3).sp)
        }
        if (googleAvailable) {
            Text("Open your FinBuddy account", style = MaterialTheme.typography.titleMedium)
            Text("Use your Google Account to sync personal records and open the profiles you share on the web.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            GoogleSignIn(vm)
        }
        Surface(shape = RoundedCornerShape(22.dp), color = colors.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glyph("LockKeyhole", 20, colors.primary)
                    Text("Private offline mode", style = MaterialTheme.typography.titleMedium)
                }
                Text("Keep your ledger and receipts encrypted on this phone. Signing in later keeps them separate. Uninstalling erases them.",
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                Action("Use on this device", !vm.busy) { vm.open("local") }
            }
        }
        Action("Explore sample household", !vm.busy, secondary = true) { vm.open("demo") }
        Text("Try fictional records. Changes reset when you leave.", style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (BuildConfig.USE_EMULATORS) Text("Local Firebase emulator", style = MaterialTheme.typography.labelMedium)
        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = { uri.openUri(privacyUrl) }) { Text("Privacy policy") }
            if (googleAvailable) TextButton(onClick = { uri.openUri(deletionUrl) }) { Text("Request account deletion") }
        }
    }
}
