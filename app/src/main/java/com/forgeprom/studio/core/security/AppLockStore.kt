package com.forgeprom.studio.core.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * قفل تطبيق حقيقي اختياري برقم PIN محلي (مرحلة 4).
 *
 * يُحفظ مشتق PBKDF2 مملّح فقط داخل EncryptedSharedPreferences، ولا يُحفظ
 * الرقم نفسه. محاولات فاشلة متكررة تفرض انتظارًا متصاعدًا. حد صادق:
 * هذا قفل واجهة يمنع فتح التطبيق والمحادثات، وليس تشفيرًا لقاعدة
 * البيانات؛ من يملك الجهاز مفتوحًا وصلاحيات جذر يستطيع تجاوزه.
 */
class AppLockStore private constructor(
    private val preferencesFactory: () -> SharedPreferences,
    private val clock: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this({
        val appContext = context.applicationContext
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            appContext,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    })

    /** Test-only seam: Robolectric does not provide AndroidKeyStore. */
    internal constructor(testPreferences: SharedPreferences, clock: () -> Long = System::currentTimeMillis) :
        this({ testPreferences }, clock)

    private val prefs: SharedPreferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        preferencesFactory()
    }

    fun isEnabled(): Boolean = prefs.contains(KEY_HASH)

    /** ثواني الانتظار المتبقية بعد محاولات فاشلة، أو 0 إن كان الفتح متاحًا. */
    fun lockoutRemainingSeconds(): Long {
        val until = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val remainingMs = until - clock()
        return if (remainingMs <= 0) 0 else (remainingMs + 999) / 1000
    }

    @Synchronized
    fun setPin(pin: CharArray): Result<Unit> = try {
        runCatching {
            require(isValidPin(pin)) { "PIN must be 4-8 digits" }
            val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
            val hash = derive(pin, salt)
            check(
                prefs.edit()
                    .putString(KEY_SALT, salt.toHex())
                    .putString(KEY_HASH, hash.toHex())
                    .putInt(KEY_FAILURES, 0)
                    .putLong(KEY_LOCKOUT_UNTIL, 0L)
                    .commit()
            ) { "Could not save app lock" }
        }
    } finally {
        pin.fill('\u0000')
    }

    /** يتحقق من الرقم؛ الفشل يزيد العدّاد وقد يفرض انتظارًا. */
    @Synchronized
    fun verify(pin: CharArray): Boolean = try {
        if (!isEnabled() || lockoutRemainingSeconds() > 0) {
            false
        } else {
            val salt = prefs.getString(KEY_SALT, null)?.hexToBytes()
            val expected = prefs.getString(KEY_HASH, null)?.hexToBytes()
            val ok = salt != null && expected != null &&
                MessageDigest.isEqual(expected, derive(pin, salt))
            if (ok) {
                prefs.edit().putInt(KEY_FAILURES, 0).putLong(KEY_LOCKOUT_UNTIL, 0L).apply()
            } else {
                val failures = prefs.getInt(KEY_FAILURES, 0) + 1
                val editor = prefs.edit().putInt(KEY_FAILURES, failures)
                if (failures >= MAX_FAILURES_BEFORE_LOCKOUT) {
                    val waitSeconds = lockoutSeconds(failures)
                    editor.putLong(KEY_LOCKOUT_UNTIL, clock() + waitSeconds * 1000)
                }
                editor.apply()
            }
            ok
        }
    } finally {
        pin.fill('\u0000')
    }

    /** إيقاف القفل يتطلب الرقم الصحيح؛ لا إيقاف صامت. */
    @Synchronized
    fun disable(pin: CharArray): Boolean {
        if (!verify(pin.copyOf())) {
            pin.fill('\u0000')
            return false
        }
        pin.fill('\u0000')
        return prefs.edit()
            .remove(KEY_SALT).remove(KEY_HASH)
            .remove(KEY_FAILURES).remove(KEY_LOCKOUT_UNTIL)
            .commit()
    }

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, PBKDF2_ITERATIONS, HASH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes(): ByteArray? {
        if (length % 2 != 0) return null
        return runCatching {
            chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        }.getOrNull()
    }

    companion object {
        private const val PREFS_NAME = "forgeprom_app_lock"
        private const val KEY_SALT = "pin_salt"
        private const val KEY_HASH = "pin_hash"
        private const val KEY_FAILURES = "pin_failures"
        private const val KEY_LOCKOUT_UNTIL = "pin_lockout_until"
        private const val SALT_BYTES = 16
        private const val HASH_BITS = 256
        private const val PBKDF2_ITERATIONS = 210_000
        const val MAX_FAILURES_BEFORE_LOCKOUT = 5

        fun isValidPin(pin: CharArray): Boolean =
            pin.size in 4..8 && pin.all { it.isDigit() }

        /** انتظار متصاعد: 30 ثانية ثم يتضاعف حتى 15 دقيقة. */
        fun lockoutSeconds(failures: Int): Long {
            if (failures < MAX_FAILURES_BEFORE_LOCKOUT) return 0
            val steps = failures - MAX_FAILURES_BEFORE_LOCKOUT
            return minOf(30L shl minOf(steps, 5), 900L)
        }
    }
}
