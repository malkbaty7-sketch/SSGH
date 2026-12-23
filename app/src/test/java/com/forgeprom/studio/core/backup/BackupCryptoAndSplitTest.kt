package com.forgeprom.studio.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupCryptoAndSplitTest {

    private fun sampleDocument(): BackupDocument = BackupDocument(
        exportedAt = "2026-12-23T00:00:00Z",
        projects = listOf(BackupProject(id = 1, name = "ملوك اليمن", createdAt = 10)),
        storyBooks = listOf(BackupStoryBook(id = "book-1", title = "كتاب تاريخي", partCount = 1)),
        storyBookParts = listOf(BackupStoryBookPart("book-1", 1, "نص الكتاب")),
        episodes = listOf(BackupEpisode("ep-1", "حلقة", """{"format":"forgeprom.episode"}""", 5)),
        characters = listOf(BackupCharacter("c-1", "الملك", "king identity", updatedAt = 6))
    )

    @Test
    fun encryptedBackupRoundTripsAndHidesPlaintext() {
        val plain = sampleDocument().toJson()
        val encrypted = BackupCrypto.encrypt(plain, "correct horse battery".toCharArray())
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertFalse(encrypted.contains("ملوك اليمن"))
        assertFalse(encrypted.contains("نص الكتاب"))
        val decrypted = BackupCrypto.decrypt(encrypted, "correct horse battery".toCharArray())
        assertEquals(plain, decrypted)
        val restored = BackupDocument.fromJson(decrypted)
        assertEquals(1, restored.episodes.size)
        assertEquals(1, restored.characters.size)
    }

    @Test
    fun wrongPasswordAndTamperingAreRejected() {
        val encrypted = BackupCrypto.encrypt(
            sampleDocument().toJson(), "right-password".toCharArray()
        )
        try {
            BackupCrypto.decrypt(encrypted, "wrong-password".toCharArray())
            fail("wrong password must be rejected")
        } catch (_: BackupCrypto.WrongPasswordException) {
            // expected
        }
        val tampered = encrypted.replaceFirst("\"data\":\"", "\"data\":\"AAAA")
        try {
            BackupCrypto.decrypt(tampered, "right-password".toCharArray())
            fail("tampered ciphertext must be rejected")
        } catch (_: IllegalArgumentException) {
            // expected: GCM tag failure or malformed envelope
        }
    }

    @Test
    fun shortPasswordIsRejectedAndSaltMakesCiphertextsDiffer() {
        try {
            BackupCrypto.encrypt("{}", "short".toCharArray())
            fail("short password must be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        val first = BackupCrypto.encrypt("{}", "long-enough".toCharArray())
        val second = BackupCrypto.encrypt("{}", "long-enough".toCharArray())
        assertFalse(first == second)
    }

    @Test
    fun oldPlainBackupWithoutNewFieldsStillParses() {
        val old = """
            {"format":"forgeprom.backup","version":4,"exportedAt":"x",
             "projects":[],"prompts":[],"storyBooks":[],"storyBookParts":[]}
        """.trimIndent()
        val document = BackupDocument.fromJson(old)
        assertTrue(document.episodes.isEmpty())
        assertTrue(document.characters.isEmpty())
        assertFalse(BackupCrypto.isEncrypted(old))
    }

    @Test
    fun splitScopesKeepCompatibility() {
        val document = sampleDocument()
        val withoutBooks = document.withoutBooks()
        assertTrue(withoutBooks.storyBooks.isEmpty())
        assertEquals(1, withoutBooks.projects.size)
        assertEquals(1, withoutBooks.episodes.size)

        val booksOnly = document.booksOnly()
        assertTrue(booksOnly.projects.isEmpty())
        assertTrue(booksOnly.episodes.isEmpty())
        assertEquals(1, booksOnly.storyBooks.size)
        // Both split files remain ordinary readable v4 backups.
        assertEquals(1, BackupDocument.fromJson(withoutBooks.toJson()).projects.size)
        assertEquals(1, BackupDocument.fromJson(booksOnly.toJson()).storyBooks.size)
    }
}
