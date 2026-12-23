package com.forgeprom.studio.core.backup

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * تشفير اختياري للنسخة الاحتياطية بكلمة مرور (مرحلة 4).
 *
 * AES-256-GCM عبر JCA المنصة، مفتاح مشتق بـ PBKDF2WithHmacSHA256
 * (310,000 دورة، ملح عشوائي 16 بايت، IV عشوائي 12 بايت لكل ملف).
 * لا تشفير منزلي ولا استرداد كلمة مرور: فقدها يعني فقد النسخة المشفرة،
 * والواجهة تحذر من ذلك صراحة. النسخ القديمة v1–v4 غير المشفرة تبقى مقروءة.
 */
object BackupCrypto {
    const val FORMAT = "forgeprom.backup.encrypted"
    const val VERSION = 1
    const val KDF = "PBKDF2WithHmacSHA256"
    const val ITERATIONS = 310_000
    const val MIN_PASSWORD_CHARS = 8
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    class WrongPasswordException : IllegalArgumentException("Wrong backup password")

    fun isEncrypted(text: String): Boolean {
        val head = text.take(512)
        return head.contains("\"$FORMAT\"")
    }

    fun encrypt(plainJson: String, password: CharArray): String {
        require(password.size >= MIN_PASSWORD_CHARS) {
            "Password must be at least $MIN_PASSWORD_CHARS characters"
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, ITERATIONS), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
        val encoder = Base64.getEncoder()
        return SimpleJson.stringify(
            linkedMapOf<String, Any?>(
                "format" to FORMAT,
                "version" to VERSION,
                "kdf" to KDF,
                "iterations" to ITERATIONS,
                "salt" to encoder.encodeToString(salt),
                "iv" to encoder.encodeToString(iv),
                "data" to encoder.encodeToString(ciphertext)
            )
        )
    }

    /** يفك التشفير أو يرمي [WrongPasswordException] عند كلمة مرور خاطئة/ملف معبث به. */
    fun decrypt(envelopeJson: String, password: CharArray): String {
        require(SimpleJson.utf8Length(envelopeJson) <= BackupRules.MAX_ENCRYPTED_FILE_BYTES) {
            "Encrypted backup file is too large"
        }
        val root = SimpleJson.parse(envelopeJson) as? Map<*, *>
            ?: throw IllegalArgumentException("Encrypted backup root must be a JSON object")
        require(root["format"] == FORMAT) { "Not an encrypted Forgeprom backup" }
        val version = (root["version"] as? Number)?.toLong() ?: 0L
        require(version == VERSION.toLong()) { "Unsupported encrypted backup version: $version" }
        require(root["kdf"] == KDF) { "Unsupported key derivation" }
        val iterations = (root["iterations"] as? Number)?.toInt() ?: 0
        require(iterations in 100_000..2_000_000) { "Unsupported iteration count" }
        val decoder = Base64.getDecoder()
        val salt = decodeField(root, "salt", decoder)
        val iv = decodeField(root, "iv", decoder)
        val data = decodeField(root, "data", decoder)
        require(salt.size in 8..64 && iv.size in 8..32) { "Invalid salt or IV" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = try {
            cipher.doFinal(data)
        } catch (_: AEADBadTagException) {
            throw WrongPasswordException()
        }
        return String(plain, Charsets.UTF_8)
    }

    private fun decodeField(root: Map<*, *>, key: String, decoder: Base64.Decoder): ByteArray {
        val text = root[key] as? String ?: throw IllegalArgumentException("'$key' must be a string")
        return try {
            decoder.decode(text)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("'$key' is not valid Base64")
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        return try {
            val encoded = SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
