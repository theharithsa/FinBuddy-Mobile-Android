package app.myfinbuddy.android

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import androidx.lifecycle.ViewModelProvider
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WorkspaceTest {
    @get:Rule val rule = createAndroidComposeRule<FinBuddyActivity>()
    private fun model() = ViewModelProvider(rule.activity)[BuddyModel::class.java]
    @Before fun isolatedOnly(){
        Assume.assumeTrue(BuildConfig.USE_EMULATORS)
        rule.runOnIdle { Assume.assumeFalse(model().cloud || model().local) }
    }
    @Test fun fontPickerAndRecreation(){
        rule.onNodeWithText("Explore sample household").performScrollTo().performClick()
        rule.onNodeWithText("More").performClick()
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithText("Dark").performClick()
        val fonts = listOf("Source Code Pro", "Source Sans 3", "Lato", "Open Sans", "Ubuntu",
            "Source Serif 4", "Roboto", "Google Sans", "Lora")
        for (name in fonts) {
            rule.onNodeWithText("Font").performScrollTo().performClick()
            rule.onNodeWithText(name).performScrollTo().performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Choose a font").assertDoesNotExist()
            rule.runOnIdle { assertEquals(name, model().font) }
        }
        val app=rule.activity.application
        rule.runOnIdle {
            val reopened=BuddyModel(app)
            assertEquals("Lora",reopened.font)
            assertEquals("Dark",reopened.display)
        }
        rule.activityRule.scenario.recreate()
        rule.onNodeWithText("Lora").assertExists()
        rule.onNodeWithText("Reset appearance").performScrollTo().performClick()
        rule.onNodeWithText("Google Sans").assertExists()
    }
    @Test fun animatedExpenseEntryChangesBalance(){
        rule.onNodeWithText("Explore sample household").performScrollTo().performClick()
        rule.onNodeWithText("₹45,560").assertExists()
        rule.onNodeWithContentDescription("Add expense").performClick()
        "1250".forEach {rule.onNodeWithText(it.toString()).performScrollTo().performClick()}
        rule.onNodeWithText("Save expense").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("₹44,310").assertExists()
        rule.onNodeWithContentDescription("Hide amounts").performClick()
        rule.onNodeWithText("₹44,310").assertDoesNotExist()
    }
    @Test fun encryptedWorkspaceReopensWithAttachment() {
        val app=rule.activity.application
        val isolated=object:android.content.ContextWrapper(app){
            val path = File(app.cacheDir,"test-"+UUID.randomUUID())
            override fun getNoBackupFilesDir():File=path
        }
        try {
            runBlocking {
                val store=LocalBooks(isolated)
                val attachment=File(isolated.path,"sample.txt").apply{writeText("private receipt")}
                val ref=store.attach(attachment)
                val item=mapOf("id" to "private","description" to "sample ledger","attachment" to ref,"amount" to 48.5)
                store.write(mapOf("expenses" to listOf(item)))
                val second=LocalBooks(isolated)
                val row=second.load()["expenses"]!!.single()
                assertEquals(4850L,row.cost())
                assertEquals("private receipt",String(second.receipt(row)))
                assertFalse(File(isolated.path,"books/ledger").readText().contains("sample ledger"))
                assertFalse(File(isolated.path,"books/$ref").readText().contains("private receipt"))
            }
        } finally { isolated.path.deleteRecursively() }
    }

    @Test fun privateLedgerSurvivesCancelledSignInAndCloudRoundTrip() {
        check(FirebaseApp.getInstance().options.projectId == "demo-finbuddy")
        val vm = rule.runOnIdle { model() }
        val app = rule.activity.application
        val books = File(app.noBackupFilesDir, "books")
        Assume.assumeTrue("Use an empty emulator ledger", books.listFiles()?.isEmpty() == true)
        val auth = checkNotNull(vm.auth)
        val id = UUID.randomUUID().toString()
        val address = "ledger-$id@example.com"
        val password = UUID.randomUUID().toString()
        var accountCreated = false
        fun settled() = rule.waitUntil(60_000) { !vm.busy }
        try {
            rule.onNodeWithText("Private offline mode").assertExists()
            rule.onNodeWithText("Use on this device").performScrollTo().performClick()
            settled()
            rule.runOnIdle {
                assertTrue(vm.local)
                vm.save("expenses", mapOf("description" to id, "date" to vm.today.toString(), "amount" to 48.5))
            }
            settled()
            val encrypted = File(books, "ledger").readBytes()
            rule.runOnIdle {
                vm.signIn { null }
                assertTrue(vm.local)
                assertEquals(id, vm.rows("expenses").single().str("description"))
                assertTrue(app.getSharedPreferences("appearance", 0).getBoolean("local", false))
                vm.expenseFilter = id
                vm.signIn { client ->
                    client.createUserWithEmailAndPassword(address, password).await().user.also {
                        accountCreated = it != null
                    }
                }
            }
            settled()
            rule.runOnIdle {
                assertTrue(vm.problem, vm.cloud && vm.loaded)
                assertFalse(vm.demo || vm.local)
                assertTrue(vm.expenseFilter.isEmpty())
                assertTrue(vm.rows("expenses").isEmpty())
                assertTrue(vm.rows("profiles").isEmpty())
            }
            rule.onNodeWithText("More").performClick()
            rule.onNodeWithContentDescription("Settings").performClick()
            rule.runOnIdle { assertEquals("settings", vm.dest) }
            rule.onNodeWithText("Request account deletion").performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("Developer options").assertDoesNotExist()
            rule.onNodeWithText("Sign out").performScrollTo().assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.OnClick)
            rule.runOnIdle { assertNull(auth.currentUser) }
            rule.onNodeWithText("Explore sample household").assertExists()
            rule.onNodeWithText("Use on this device").performScrollTo().performClick()
            settled()
            rule.runOnIdle {
                assertTrue(vm.local && !vm.cloud)
                assertEquals(id, vm.rows("expenses").single().str("description"))
                assertArrayEquals(encrypted, File(books, "ledger").readBytes())
            }
        } finally {
            rule.runOnIdle { vm.exit() }
            if (accountCreated) runBlocking {
                try {
                    auth.signInWithEmailAndPassword(address, password).await().user?.delete()?.await()
                } finally { auth.signOut() }
            }
            File(books, "ledger").delete()
        }
    }
}
