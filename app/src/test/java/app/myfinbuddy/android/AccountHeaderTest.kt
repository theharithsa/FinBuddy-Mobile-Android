package app.myfinbuddy.android

import org.junit.Assert.*
import org.junit.Test

class AccountHeaderTest {
    @Test fun changesAtLocalMorningNoonAndEvening() {
        assertEquals("Good evening", greeting(4, null))
        assertEquals("Good morning, Ananya", greeting(5, " Ananya Rao "))
        assertEquals("Good morning", greeting(11, ""))
        assertEquals("Good afternoon, Ananya", greeting(12, "Ananya"))
        assertEquals("Good afternoon", greeting(16, "   "))
        assertEquals("Good evening", greeting(17, "person@example.com"))
        assertEquals("Good evening, Ananya", greeting(23, "Ananya Rao"))
    }

    @Test fun avatarOnlyUsesGooglePhotoHosts() {
        assertNotNull(googleAvatarUrl("https://lh3.googleusercontent.com/a/sample=s96-c"))
        assertNull(googleAvatarUrl("https://lh3.googleusercontent.com.example.org/a/sample"))
        assertNull(googleAvatarUrl("https://other.example.org/image"))
        assertNull(googleAvatarUrl("http://lh3.googleusercontent.com/a/sample"))
        assertNull(googleAvatarUrl("file:///data/image"))
        assertNull(googleAvatarUrl(null))
    }
}
