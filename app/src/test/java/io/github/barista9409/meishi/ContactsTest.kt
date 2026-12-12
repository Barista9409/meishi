package io.github.barista9409.meishi

import io.github.barista9409.meishi.contacts.ContactsSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContactsTest {
    @Test fun splitsFamilyAndGivenName() {
        assertEquals("見本" to "太郎", ContactsSync.nameParts("見本 太郎"))
        assertEquals("見本" to "太郎", ContactsSync.nameParts("見本　太郎"))
        assertEquals("みほん" to "たろう", ContactsSync.nameParts(" みほん たろう "))
        assertNull(ContactsSync.nameParts("見本太郎"))
    }

    @Test fun splitsSeveralNumbersButKeepsUrls() {
        assertEquals(listOf("03-0000-0000", "03-0000-0001"), ContactsSync.split("03-0000-0000\n03-0000-0001"))
        assertEquals(listOf("a@example.com", "b@example.com"), ContactsSync.split("a@example.com、b@example.com"))
        assertEquals(listOf("https://example.com/a/b"), ContactsSync.splitUrls("https://example.com/a/b"))
    }
}
