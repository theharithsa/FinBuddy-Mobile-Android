package app.myfinbuddy.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalChatDeviceTest {
    @Test fun optionalModelRunsOnDevice() {
        val chat = LocalChat(InstrumentationRegistry.getInstrumentation().targetContext)
        runBlocking {
            if (BuildConfig.USE_EMULATORS && InstrumentationRegistry.getArguments().getString("testDownload") == "true") {
                chat.remove()
                assertFalse(chat.installed())
                var completed = 0
                chat.install { completed = it }
                assertEquals(100, completed)
                assertTrue(chat.installed())
            }
            assumeTrue(chat.installed())
            val first = safeChatText(chat.generate(ChatRequest("What is an emergency fund?", emptyList(), "")))
            assertTrue((first?.length ?: 0) > 20)
            val next = safeChatText(chat.generate(ChatRequest("Give me an example of when to use it.",
                listOf("What is an emergency fund?" to requireNotNull(first)), "")))
            assertTrue((next?.length ?: 0) > 20 && next != first)
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val today = java.time.LocalDate.of(2027, 1, 1)
            val books = sampleData(today)
            val assistant = MoneyConversation(FinBuddyLanguageModel.load(context),
                java.time.YearMonth.from(today), today, books, books.keys, defaultCategoryMarks.keys)
            val reply = assistant.reply("How can I build a savings habit?", emptyList(), chat::generate)
            assertTrue(reply.generated && reply.message.none(Char::isDigit))
            assertEquals(22500000L, reply.answer?.total)
        }
    }
}
