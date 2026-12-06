package com.forgeprom.studio.cloud

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CloudContractsTest {
    @Test
    fun localDefaultsStayLocalAndDoNotClaimRemoteSync() = runTest {
        val session = LocalOnlyAuthProvider().session.first()
        assertEquals(CloudConnectionState.LOCAL_ONLY, session.connection)
        assertEquals(null, session.account)
        assertTrue(DisabledQuotaGateway().checkAndConsume(QuotaRequest("generation")).getOrThrow().allowed)
        val disabledSync = NoRemoteSyncTransport()
        assertTrue(disabledSync.push(emptyList()).isFailure)
        assertTrue(disabledSync.pull(null, 10).isFailure)
        assertFalse(LocalOnlyEntitlementProvider().entitlements.first().plan.isBlank())
    }
}
