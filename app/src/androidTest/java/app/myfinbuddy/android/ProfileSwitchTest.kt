package app.myfinbuddy.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileSwitchTest {
    @get:Rule val rule = createAndroidComposeRule<FinBuddyActivity>()

    @Test fun switchingRoleChangesAndRevocationNeverExposeAnOldLedger() {
        Assume.assumeTrue(BuildConfig.USE_EMULATORS)
        check(FirebaseApp.getInstance().options.projectId == "demo-finbuddy")
        val auth = FirebaseAuth.getInstance()
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        Assume.assumeTrue(auth.currentUser == null && !vm.local && !vm.demo)
        val app = rule.activity.application
        val launcher = IconLauncher(app)
        fun verifyIcon(accent: String) {
            val expected = vm.iconChoice.resolve(accent).component(app)
            rule.waitUntil(10_000) { launcher.active() == setOf(expected) }
        }
        val password = UUID.randomUUID().toString()
        val ownerEmail = "owner-$password@example.com"
        val memberEmail = "member-$password@example.com"
        val id = UUID.randomUUID().toString()
        val team = "/profiles/$id"
        val viewer = mapOf("role" to "viewer", "tools" to listOf("expenses"))
        val type = "Household"
        val title = "Family budget"
        fun settled() {
            rule.waitUntil(60_000) { !vm.busy && !vm.refreshingProfiles }
            rule.waitForIdle()
            rule.runOnIdle { assertNull(vm.problem, vm.problem) }
        }
        fun openMenu(profile: String) {
            rule.onNodeWithContentDescription("Switch profile, current profile $profile").performClick()
            settled()
            rule.onNodeWithText("Switch profile").assertIsDisplayed()
        }
        try {
            // Separate synthetic accounts. The local Auth emulator intercepts the verification email.
            val owner = runBlocking {
                val user = auth.createUserWithEmailAndPassword(ownerEmail, password).await().user!!
                val api = DataTransport("prod", user.getIdToken(false).await().token!!)
                api.json("POST", "/profiles", mapOf("id" to id, "name" to title, "kind" to type, "color" to "ocean"))
                api.json("POST", "$team/invitations", viewer + ("email" to memberEmail))
                api.json("POST", "$team/expenses", mapOf("amount" to 123.0, "date" to vm.today.withDayOfMonth(1).toString(),
                    "category" to "Groceries", "description" to "Shared fruit"), UUID.randomUUID().toString())
                auth.signOut()
                val member = auth.createUserWithEmailAndPassword(memberEmail, password).await().user!!
                member.sendEmailVerification().await()
                val codes = JSONObject(URL("http://127.0.0.1:9099/emulator/v1/projects/demo-finbuddy/oobCodes").readText()).getJSONArray("oobCodes")
                val code = (0 until codes.length()).map { codes.getJSONObject(it) }.first { it.getString("email")==memberEmail }
                auth.applyActionCode(code.getString("oobCode")).await()
                member.updateProfile(UserProfileChangeRequest.Builder().setDisplayName("Ananya Rao").build()).await()
                auth.signOut()
                api
            }
            fun login() {
                rule.runOnIdle { vm.signIn { it.signInWithEmailAndPassword(memberEmail, password).await().user } }
                settled()
            }
            login()
            val uid = auth.currentUser!!.uid
            rule.onNodeWithText(greeting(vm.hour, "Ananya Rao")).assertExists()
            rule.runOnIdle {
                assertTrue(vm.rows("invitations").isNotEmpty())
                vm.save("expenses", mapOf("amount" to 39.0, "description" to "Personal fruit",
                    "category" to "Groceries", "date" to indiaToday().toString()))
            }
            settled()
            openMenu("Personal")
            rule.onNodeWithText("Manage profiles").performClick()
            settled()
            rule.onNodeWithText("Review").performScrollTo().performClick()
            rule.onNodeWithText("Join").performClick()
            settled()
            rule.runOnIdle {
                assertEquals(id, vm.profileId)
                assertEquals("Shared fruit", vm.rows("expenses").single().str("description"))
                assertFalse(vm.canRead("income"))
                assertFalse(vm.canWrite("expenses"))
                assertFalse(vm.canRead("holdings"))
            }
            verifyIcon("Ocean")
            rule.onNodeWithContentDescription("Add expense").assertDoesNotExist()
            rule.onNodeWithText("Personal fruit").assertDoesNotExist()
            rule.onNodeWithText("More").performClick()
            rule.onNodeWithText("Ask FinBuddy").performScrollTo().performClick()
            rule.onNodeWithText("What are my savings?").assertDoesNotExist()
            rule.onNodeWithText("Prepare a record").assertDoesNotExist()
            rule.onNode(hasSetTextAction()).performTextInput("Add 500 for lunch")
            rule.onNode(hasSetTextAction()).performImeAction()
            rule.waitUntil(10_000) {
                rule.onAllNodesWithText("You don’t have edit access for this action in this profile.").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithText("Review expense").assertDoesNotExist()
            rule.onNode(hasSetTextAction()).performTextInput("income")
            rule.onNode(hasSetTextAction()).performImeAction()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Unavailable in this profile").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithContentDescription("Open prompts").performClick()
            rule.onNodeWithText("Prepare a record").assertDoesNotExist()
            rule.onNodeWithText("What are my savings?").assertDoesNotExist()
            rule.onNodeWithText("Where did I spend the most?").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("₹123").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("₹39").assertDoesNotExist()
            rule.onNodeWithContentDescription("Back").performClick()
            rule.onNodeWithText("Money reports").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Total spent").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithContentDescription("Insight 1 of 3").assertExists()
            rule.onNodeWithText("₹123").assertExists()
            rule.onNodeWithText("₹39").assertDoesNotExist()
            rule.onNodeWithContentDescription("Close report").performClick()
            rule.onNodeWithText("Home").performClick()
            openMenu(title)
            rule.onNodeWithText("Personal").performClick()
            settled()
            rule.runOnIdle {
                assertEquals("", vm.profileId)
                assertEquals("Personal fruit", vm.rows("expenses").single().str("description"))
                vm.expenseFilter = "never transfer"
            }
            verifyIcon(vm.palette)
            openMenu("Personal")
            rule.onNodeWithText(title).performClick()
            settled()
            rule.runOnIdle {
                assertEquals("", vm.expenseFilter)
                assertEquals(id, vm.profileId)
                vm.exit()
            }
            login()
            assertEquals(id, vm.profileId)
            verifyIcon("Ocean")
            runBlocking { owner.json("PATCH", "$team/members/$uid", viewer + ("role" to "editor")) }
            rule.runOnIdle { vm.refreshProfiles() }
            settled()
            rule.onNodeWithContentDescription("Add expense").assertExists()
            rule.onNodeWithText("Ask FinBuddy").performScrollTo().performClick()
            rule.onNodeWithText("Where did I spend the most?").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("₹123").fetchSemanticsNodes().isNotEmpty() }
            rule.runOnIdle {
                assertTrue(vm.canWrite("expenses"))
                assertFalse(vm.canWrite("income"))
            }
            rule.onNode(hasSetTextAction()).performTextInput("Add 500 for Private draft")
            rule.onNode(hasSetTextAction()).performImeAction()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Review expense").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Review expense").performScrollTo().performClick()
            rule.onNodeWithText("Save expense").assertExists()
            runBlocking { owner.json("DELETE", "$team/members/$uid") }
            rule.runOnIdle { vm.refreshProfiles() }
            settled()
            rule.runOnIdle {
                assertNull(vm.addExpense)
                assertEquals("", vm.profileId)
                assertEquals("Personal fruit",vm.rows("expenses").single().str("description"))
                assertTrue(vm.rows("profiles").isEmpty())
            }
            rule.onNodeWithText("₹123").assertDoesNotExist()
            rule.onNodeWithText("Total spent").assertDoesNotExist()
            rule.onNodeWithText("Private draft").assertDoesNotExist()
            rule.onNodeWithText("Save expense").assertDoesNotExist()
            verifyIcon(vm.palette)
        } finally {
            rule.runOnIdle { if (!vm.busy) vm.exit() }
            runBlocking {
                listOf(memberEmail, ownerEmail).forEach { address ->
                    runCatching { auth.signInWithEmailAndPassword(address, password).await().user?.delete()?.await() }
                    auth.signOut()
                }
            }
        }
    }
}
