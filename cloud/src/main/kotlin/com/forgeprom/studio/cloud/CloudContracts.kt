package com.forgeprom.studio.cloud

import com.forgeprom.studio.core.common.UiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Stable identity owned by a future cloud provider. No provider SDK is required. */
data class CloudAccount(
    val id: String,
    val displayName: String,
    val email: String? = null,
    val emailVerified: Boolean = false
)

enum class CloudConnectionState { LOCAL_ONLY, CONNECTING, CONNECTED, OFFLINE, ERROR }

data class CloudSession(
    val account: CloudAccount? = null,
    val connection: CloudConnectionState = CloudConnectionState.LOCAL_ONLY,
    val providerName: String? = null
)

interface AuthProvider {
    val session: Flow<CloudSession>
    suspend fun refresh(): Result<CloudSession>
    suspend fun signOut(): Result<Unit>
}

/** Access and subscription data deliberately remain separate from content sync. */
data class Entitlements(
    val plan: String = "local",
    val active: Boolean = true,
    val expiresAtEpochMs: Long? = null,
    val features: Set<String> = emptySet()
)

interface EntitlementProvider {
    val entitlements: Flow<Entitlements>
    suspend fun refresh(): Result<Entitlements>
}

data class QuotaRequest(
    val metric: String,
    val amount: Long = 1,
    val accountScoped: Boolean = true
)

data class QuotaDecision(
    val allowed: Boolean,
    val remaining: Long? = null,
    val retryAfterSeconds: Long? = null,
    val reason: String? = null
)

/** Production quotas are enforced by the selected backend, never by the UI alone. */
interface QuotaGateway {
    suspend fun checkAndConsume(request: QuotaRequest): Result<QuotaDecision>
}

data class SyncChange(
    val sequence: Long,
    val entityType: String,
    val entityId: Long,
    val operation: SyncOperation,
    val payload: String,
    val changedAtEpochMs: Long
)

enum class SyncOperation { UPSERT, DELETE }

data class SyncCursor(val value: String)
data class SyncPage(
    val changes: List<SyncChange>,
    val nextCursor: SyncCursor?,
    val hasMore: Boolean = false
)

interface SyncTransport {
    suspend fun push(changes: List<SyncChange>): Result<Unit>
    suspend fun pull(cursor: SyncCursor?, limit: Int): Result<SyncPage>
}

interface SyncCoordinator {
    val state: Flow<UiState<SyncStatus>>
    suspend fun syncNow(): Result<SyncStatus>
}

data class SyncStatus(
    val pendingChanges: Int = 0,
    val lastSyncedAtEpochMs: Long? = null,
    val message: String = "local-only"
)

/** Safe default: local mode does not pretend that data left the device. */
class LocalOnlyAuthProvider : AuthProvider {
    override val session: Flow<CloudSession> = flowOf(CloudSession())
    override suspend fun refresh(): Result<CloudSession> = Result.success(CloudSession())
    override suspend fun signOut(): Result<Unit> = Result.success(Unit)
}

class LocalOnlyEntitlementProvider : EntitlementProvider {
    override val entitlements: Flow<Entitlements> = flowOf(Entitlements())
    override suspend fun refresh(): Result<Entitlements> = Result.success(Entitlements())
}

class DisabledQuotaGateway : QuotaGateway {
    override suspend fun checkAndConsume(request: QuotaRequest): Result<QuotaDecision> =
        Result.success(QuotaDecision(allowed = true))
}

class NoRemoteSyncTransport : SyncTransport {
    private fun unavailable() = Result.failure<Nothing>(
        UnsupportedOperationException("Remote sync is not configured; data remains on this device")
    )

    override suspend fun push(changes: List<SyncChange>): Result<Unit> = unavailable()
    override suspend fun pull(cursor: SyncCursor?, limit: Int): Result<SyncPage> = unavailable()
}
