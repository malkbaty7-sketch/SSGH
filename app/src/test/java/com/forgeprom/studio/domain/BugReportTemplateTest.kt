package com.forgeprom.studio.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BugReportTemplateTest {

    @Test
    fun templateCarriesVersionAndSystemOnly() {
        val text = BugReportTemplate.build(
            versionName = "1.7.0", versionCode = 10,
            androidRelease = "14", sdkInt = 34,
            manufacturer = "Samsung", model = "SM-A325F",
            localeTag = "ar-YE", lastRequestId = "req-123"
        )
        assertTrue(text.contains("1.7.0 (10)"))
        assertTrue(text.contains("Android 14 (SDK 34)"))
        assertTrue(text.contains("req-123"))
        assertTrue(text.contains("لا يحتوي أي محتوى"))
    }

    @Test
    fun inputsAreSingleLineAndBounded() {
        val text = BugReportTemplate.build(
            versionName = "1.7.0\nمشروع سري: " + "x".repeat(500),
            versionCode = 10, androidRelease = "14", sdkInt = 34,
            manufacturer = "A\nB", model = "M", localeTag = "ar"
        )
        assertFalse(text.contains("\nمشروع سري"))
        assertTrue(text.lineSequence().all { it.length <= 200 })
    }
}
