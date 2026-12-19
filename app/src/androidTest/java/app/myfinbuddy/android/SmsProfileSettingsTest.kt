package app.myfinbuddy.android

import android.Manifest
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SmsProfileSettingsTest {
    @get:Rule val rule = createAndroidComposeRule<FinBuddyActivity>()

    @Test fun canEnableBusinessAndCannotTakePersonalFromAnotherPhone() {
        assumeTrue(BuildConfig.USE_EMULATORS)
        check(FirebaseApp.getInstance().options.projectId == "demo-finbuddy")
        val auth = FirebaseAuth.getInstance()
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        assumeTrue(auth.currentUser == null && !vm.local && !vm.demo)
        val email = "${UUID.randomUUID()}@example.test"
        val password = UUID.randomUUID().toString()
        val business = UUID.randomUUID().toString()
        val otherPhone = UUID.randomUUID().toString()
        val toggle = rule.onNodeWithContentDescription("Automatically add SMS expenses")
        val account = runBlocking {
            requireNotNull(auth.createUserWithEmailAndPassword(email, password).await().user)
        }
        val personal = SmsCloudDestination(account.uid, null)
        val businessScope = cloudSmsScope(account.uid, business)

        fun showProfile(id: String) {
            rule.runOnIdle { vm.switchProfile(id) }
            rule.waitUntil(45_000) { vm.cloud && vm.loaded && !vm.busy && vm.profileId == id }
            rule.runOnIdle { vm.go("smsImport") }
            rule.waitForIdle()
        }

        try {
            runBlocking {
                vm.repo.api("POST", "/profiles", mapOf(
                    "id" to business, "name" to "Business SMS", "kind" to "Business", "color" to "ocean"
                ))
                vm.repo.smsDevice(personal, otherPhone, "assign")
                auth.signOut()
            }
            InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(
                rule.activity.packageName, Manifest.permission.RECEIVE_SMS
            )
            rule.runOnIdle { vm.signIn { it.signInWithEmailAndPassword(email, password).await().user } }
            rule.waitUntil(45_000) { vm.cloud && vm.loaded && !vm.busy }

            showProfile(business)
            toggle.assertIsOff().performClick()
            rule.waitUntil(15_000) {
                rule.onAllNodesWithText("Allow automatic SMS imports?").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithText("Continue").performClick()
            rule.waitUntil(15_000) { !vm.smsSettingsBusy && vm.smsImport.activeConsent()?.scope == businessScope }
            toggle.assertIsOn()

            showProfile("")
            toggle.assertIsOff().performClick()
            rule.waitUntil(15_000) {
                rule.onAllNodesWithText(SMS_DEVICE_CONFLICT).fetchSemanticsNodes().isNotEmpty()
            }
            toggle.assertIsOff()
            val consent = requireNotNull(vm.smsImport.activeConsent())
            assertEquals(businessScope, consent.scope)

            val text = "INR 645.75 debited from A/c XX1234 to UBER via UPI. Ref 620120993399."
            val alert = TransactionSms("AX-ICICIB", text, System.currentTimeMillis())
            runBlocking {
                vm.smsImport.capture(alert, consent)
                val expense = withTimeout(35_000) {
                    val expensesPath = "/profiles/$business/expenses"
                    var row = vm.repo.api("GET", expensesPath).profileItems("items").singleOrNull()
                    while (row == null || vm.smsImport.source(businessScope, row.str("id")) == null) {
                        delay(250)
                        row = vm.repo.api("GET", expensesPath).profileItems("items").singleOrNull()
                    }
                    row
                }
                assertEquals("Transportation", expense.str("category"))
                assertEquals(645.75, (expense["amount"] as Number).toDouble(), 0.0)
                assertEquals(text, vm.smsImport.source(businessScope, expense.str("id"))?.body)
                assertEquals(null, vm.smsImport.source(personalSmsScope(account.uid), expense.str("id")))
            }
        } finally {
            runBlocking {
                try {
                    vm.smsImport.disable(businessScope)
                    val owner = auth.currentUser
                    if (owner?.uid == account.uid) {
                        vm.repo.smsDevice(personal, otherPhone, "release")
                        owner.delete().await()
                    }
                } finally {
                    auth.signOut()
                    val books = LocalBooks(rule.activity)
                    books.update { saved ->
                        val imports = saved[smsImportsKey].orEmpty().filterNot { it.str("scope") == businessScope }
                        if (imports.isEmpty()) saved - smsImportsKey else saved + (smsImportsKey to imports)
                    }
                    val ledger = File(rule.activity.noBackupFilesDir, "books/ledger")
                    if (books.load().isEmpty()) ledger.delete()
                }
            }
        }
    }
}
