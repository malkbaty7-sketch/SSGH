package com.forgeprom.studio.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralModelCatalogTest {

    @Test
    fun sha256HexMatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            NeuralModelCatalog.sha256Hex("abc".toByteArray())
        )
    }

    @Test
    fun declaredFingerprintMismatchIsRejected() {
        val actual = NeuralModelCatalog.sha256Hex("model".toByteArray())
        assertEquals(
            NeuralModelCatalog.Verification.AcceptedVerified,
            NeuralModelCatalog.verify(actual, actual.uppercase())
        )
        assertEquals(
            NeuralModelCatalog.Verification.RejectedMismatch,
            NeuralModelCatalog.verify(actual, "0".repeat(64))
        )
        assertEquals(
            NeuralModelCatalog.Verification.RejectedMalformedDeclared,
            NeuralModelCatalog.verify(actual, "not-a-hash")
        )
        assertEquals(
            NeuralModelCatalog.Verification.AcceptedUnverified,
            NeuralModelCatalog.verify(actual, null)
        )
        assertEquals(
            NeuralModelCatalog.Verification.AcceptedUnverified,
            NeuralModelCatalog.verify(actual, "  ")
        )
    }

    @Test
    fun catalogDeclaresNoInventedFingerprints() {
        assertTrue(NeuralModelCatalog.entries.isNotEmpty())
        assertTrue(NeuralModelCatalog.entries.all { it.declaredSha256 == null })
        assertTrue(NeuralModelCatalog.isValidSha256("a".repeat(64)))
        assertFalse(NeuralModelCatalog.isValidSha256("a".repeat(63)))
        assertFalse(NeuralModelCatalog.isValidSha256("g".repeat(64)))
    }
}
