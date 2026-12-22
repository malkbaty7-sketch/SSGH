package com.forgeprom.studio.core.settings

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
class LocalUsageCountersTest {

    @Test
    fun countsSuccessAndFailureLocallyAndExportsManually() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteSharedPreferences("forgeprom_local_usage")
        val counters = LocalUsageCounters(context)

        counters.record("local.rules", "محرك محلي", success = true)
        counters.record("local.rules", "محرك محلي", success = true)
        counters.record("cloud.gemini", "Gemini", success = false)

        val usage = counters.usage.value
        assertEquals(2, usage.size)
        val local = usage.first { it.serviceId == "local.rules" }
        assertEquals(2, local.successCount)
        assertEquals(0, local.failureCount)
        assertEquals(2, local.totalCount)

        val exported = counters.exportText()
        assertTrue(exported.contains("محرك محلي (local.rules): نجاح 2 · فشل 0 · المجموع 2"))
        assertTrue(exported.contains("لم تُرسل تلقائيًا"))
        // لا محتوى ولا مفاتيح في التصدير
        assertFalse(exported.contains("api", ignoreCase = true))

        // تبقى بعد إعادة الإنشاء (حفظ محلي) وتُمسح يدويًا
        assertEquals(2, LocalUsageCounters(context).usage.value.size)
        counters.clear()
        assertTrue(counters.usage.value.isEmpty())
        assertTrue(counters.exportText().contains("لا استعمال مسجل بعد"))
    }

    @Test
    fun exportFormatIsPureCounts() {
        val text = LocalUsageCounters.formatExport(
            listOf(ServiceUsage("a", "خدمة", successCount = 3, failureCount = 1))
        )
        assertTrue(text.contains("نجاح 3 · فشل 1 · المجموع 4"))
    }
}
