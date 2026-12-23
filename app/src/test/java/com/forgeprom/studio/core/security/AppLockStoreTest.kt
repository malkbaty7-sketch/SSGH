package com.forgeprom.studio.core.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AppLockStoreTest {

    private var now = 1_000_000L

    private fun store(): AppLockStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("app_lock_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return AppLockStore(prefs) { now }
    }

    @Test
    fun pinValidationAndVerify() {
        assertTrue(AppLockStore.isValidPin("1234".toCharArray()))
        assertTrue(AppLockStore.isValidPin("12345678".toCharArray()))
        assertFalse(AppLockStore.isValidPin("123".toCharArray()))
        assertFalse(AppLockStore.isValidPin("12a4".toCharArray()))

        val lock = store()
        assertFalse(lock.isEnabled())
        assertTrue(lock.setPin("2468".toCharArray()).isSuccess)
        assertTrue(lock.isEnabled())
        assertTrue(lock.verify("2468".toCharArray()))
        assertFalse(lock.verify("0000".toCharArray()))
    }

    @Test
    fun repeatedFailuresImposeEscalatingLockout() {
        val lock = store()
        lock.setPin("2468".toCharArray()).getOrThrow()
        repeat(AppLockStore.MAX_FAILURES_BEFORE_LOCKOUT) {
            assertFalse(lock.verify("0000".toCharArray()))
        }
        assertTrue(lock.lockoutRemainingSeconds() in 1..30)
        // Even the correct PIN is refused during lockout.
        assertFalse(lock.verify("2468".toCharArray()))
        now += 31_000
        assertEquals(0, lock.lockoutRemainingSeconds())
        assertTrue(lock.verify("2468".toCharArray()))
        assertEquals(30, AppLockStore.lockoutSeconds(5))
        assertEquals(60, AppLockStore.lockoutSeconds(6))
        assertEquals(900, AppLockStore.lockoutSeconds(50))
    }

    @Test
    fun disableRequiresCorrectPin() {
        val lock = store()
        lock.setPin("1357".toCharArray()).getOrThrow()
        assertFalse(lock.disable("9999".toCharArray()))
        assertTrue(lock.isEnabled())
        assertTrue(lock.disable("1357".toCharArray()))
        assertFalse(lock.isEnabled())
    }
}
