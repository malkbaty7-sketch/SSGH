package com.forgeprom.studio.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceStatusTest {

    private fun connection(
        id: String = "c1",
        enabled: Boolean = true,
        requiresKey: Boolean = true,
        health: ConnectionHealth = ConnectionHealth.UNTESTED,
        lastError: String = ""
    ) = ProviderConnection(
        id = id, name = "Conn $id", baseUrl = "https://api.example/v1",
        defaultModel = "m1", enabled = enabled, requiresKey = requiresKey,
        health = health, lastError = lastError
    )

    @Test
    fun localRulesAlwaysAvailableAndCloudNeedsKeyThenConsent() {
        val engines = listOf(
            EngineStatus("local.rules", "محلي", true, "جاهز"),
            EngineStatus("local.neural", "عصبي", false, "استورد حزمة"),
            EngineStatus("cloud.gemini", "Gemini", false, "غير مهيأ"),
            EngineStatus("cloud.anthropic", "Anthropic", true, "جاهز")
        )
        val noConsent = ServiceStatusBuilder.build(false, engines, emptyList()) { true }
        assertEquals(ServiceState.AVAILABLE, noConsent[0].state)
        assertEquals(ServiceState.NEEDS_SETUP, noConsent[1].state)
        assertEquals(ServiceState.NEEDS_SETUP, noConsent[2].state)
        assertEquals(ServiceState.NEEDS_SETUP, noConsent[3].state)
        assertTrue(noConsent[3].reasonAr.contains("موافقة السحابة"))

        val consent = ServiceStatusBuilder.build(true, engines, emptyList()) { true }
        assertEquals(ServiceState.AVAILABLE, consent[3].state)
        // صدق: لا ادعاء اختبار بمفتاح حقيقي
        assertTrue(consent[3].reasonAr.contains("لم يُختبر بمفتاح حقيقي"))
    }

    @Test
    fun connectionCardsFollowActualState() {
        val connections = listOf(
            connection("disabled", enabled = false),
            connection("nokey"),
            connection("untested"),
            connection("healthy", health = ConnectionHealth.HEALTHY),
            connection(
                "failed", health = ConnectionHealth.QUOTA_EXCEEDED,
                lastError = "نفدت الحصة (HTTP 429)"
            )
        )
        val cards = ServiceStatusBuilder.build(true, emptyList(), connections) { it != "nokey" }
        assertEquals(
            listOf(
                ServiceState.NEEDS_SETUP, ServiceState.NEEDS_SETUP,
                ServiceState.NEEDS_SETUP, ServiceState.AVAILABLE, ServiceState.FAILED
            ),
            cards.map { it.state }
        )
        assertTrue(cards[4].reasonAr.contains("HTTP 429"))
        assertTrue(cards[4].nextActionAr.contains("الحصة"))
        cards.forEach {
            assertTrue(it.reasonAr.isNotBlank())
            assertTrue(it.nextActionAr.isNotBlank())
        }
    }

    @Test
    fun consentOffBlocksOtherwiseHealthyConnection() {
        val cards = ServiceStatusBuilder.build(
            cloudConsent = false,
            engines = emptyList(),
            connections = listOf(connection(health = ConnectionHealth.HEALTHY))
        ) { true }
        assertEquals(ServiceState.NEEDS_SETUP, cards.single().state)
    }
}
