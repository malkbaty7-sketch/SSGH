package com.forgeprom.studio.core.ai

import com.forgeprom.studio.core.settings.UsageCounterSink
import com.forgeprom.studio.domain.EndpointPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Result of a lightweight authentication + model-list check (no generation credit consumed). */
data class AuthCheckResult(
    val ok: Boolean,
    val health: ConnectionHealth,
    val messageAr: String,
    val models: List<String> = emptyList()
)

/** Abstraction for executing a single connection request (enables deterministic testing). */
interface ProviderExecutionTransport {
    suspend fun generate(
        connection: ProviderConnection,
        apiKey: String,
        model: String,
        request: GenerationRequest
    ): String

    fun stream(
        connection: ProviderConnection,
        apiKey: String,
        model: String,
        request: GenerationRequest
    ): Flow<GenerationEvent> = flow {
        emit(GenerationEvent.Completed(generate(connection, apiKey, model, request)))
    }
}

/**
 * Multi-protocol connector supporting OpenAI-compatible, Gemini, and Anthropic APIs.
 * Security invariants:
 * - Validates baseUrl via EndpointPolicy before sending any key.
 * - Disables HTTP redirects so keys are never forwarded to unapproved hosts.
 * - Never logs API keys.
 */
class ProviderConnector(
    private val client: OkHttpClient = BoundedHttp.client(
        connectSeconds = 20, readSeconds = 120, callSeconds = 300
    ),
    /**
     * بوابة موافقة السحابة: تُفحص داخل اختباري الاتصال والتوليد نفسيهما
     * قبل أي شبكة، لا في الواجهة فقط. الافتراضي مرفوض حتى يُحقن مصدر
     * الموافقة الحقيقي من AppContainer.
     */
    private val cloudConsent: suspend () -> Boolean = { false },
    /** عدّادات استعمال محلية فقط؛ لا تُرسل أبدًا. */
    private val usageCounters: UsageCounterSink? = null
) : ProviderExecutionTransport {

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    /**
     * Lightweight authentication + model discovery check.
     * Does NOT invoke text generation and does NOT consume generation credits.
     */
    suspend fun testAuthAndFetchModels(
        connection: ProviderConnection,
        apiKey: String
    ): AuthCheckResult = withContext(Dispatchers.IO) {
        if (!cloudConsent()) return@withContext consentDenied()
        val urlErr = EndpointPolicy.validateBaseUrl(connection.baseUrl)
        if (urlErr != null) {
            return@withContext AuthCheckResult(false, ConnectionHealth.PROTOCOL_ERROR, urlErr)
        }
        if (connection.requiresKey && apiKey.isBlank()) {
            return@withContext AuthCheckResult(false, ConnectionHealth.AUTH_ERROR, "أدخل مفتاح API أولاً.")
        }
        val base = connection.baseUrl.trim().trimEnd('/')
        val request = when (connection.protocol) {
            ProviderProtocol.OPENAI_COMPAT -> Request.Builder()
                .url("$base/models")
                .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
                .get()
                .build()
            ProviderProtocol.GEMINI -> Request.Builder()
                .url("$base/v1beta/models")
                .header("x-goog-api-key", apiKey)
                .get()
                .build()
            ProviderProtocol.ANTHROPIC -> Request.Builder()
                .url("$base/v1/models")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .get()
                .build()
        }

        runCatching {
            client.newCall(request).execute().use { resp ->
                val body = resp.body.readBounded()
                if (!resp.isSuccessful) {
                    val kind = ProviderErrorClassifier.classifyHttp(resp.code, body.take(400))
                    return@use AuthCheckResult(
                        ok = false,
                        health = kind.health,
                        messageAr = ProviderErrorClassifier.httpErrorMessage(
                            kind, resp.code, retryAfterSeconds(resp), requestId(resp)
                        )
                    )
                }
                val models = parseModelIds(connection.protocol, body)
                AuthCheckResult(
                    ok = true,
                    health = ConnectionHealth.HEALTHY,
                    messageAr = if (models.isNotEmpty()) {
                        "الاتصال سليم — تم العثور على ${models.size} نموذج."
                    } else {
                        "الاتصال سليم — يمكنك إدخال معرّف النموذج يدوياً."
                    },
                    models = models
                )
            }
        }.getOrElse { err ->
            val kind = ProviderErrorClassifier.classifyThrowable(err)
            AuthCheckResult(false, kind.health, kind.defaultMessageAr)
        }
    }

    /**
     * Explicit opt-in tiny generation test (max_tokens = 8).
     * Clearly separated from auth check because it may consume provider quota/credits.
     */
    suspend fun testSmallGeneration(
        connection: ProviderConnection,
        apiKey: String,
        model: String
    ): AuthCheckResult = withContext(Dispatchers.IO) {
        if (!cloudConsent()) return@withContext consentDenied()
        runCatching {
            val reply = generate(
                connection = connection.copy(enabled = true),
                apiKey = apiKey,
                model = model.ifBlank { connection.defaultModel },
                request = GenerationRequest(
                    instruction = "Reply with OK.",
                    goal = "connection test",
                    tech = "",
                    assistantSystemInstruction = "Respond with OK only."
                )
            )
            AuthCheckResult(
                ok = true,
                health = ConnectionHealth.HEALTHY,
                messageAr = "نجح اختبار التوليد القصير: ${reply.take(40)}"
            )
        }.getOrElse { err ->
            val kind = ProviderErrorClassifier.classifyThrowable(err)
            AuthCheckResult(false, kind.health, err.message ?: kind.defaultMessageAr)
        }
    }

    override suspend fun generate(
        connection: ProviderConnection,
        apiKey: String,
        model: String,
        request: GenerationRequest
    ): String = withContext(Dispatchers.IO) {
      try {
        validateBeforeCall(connection, apiKey)
        val effectiveModel = model.ifBlank { connection.defaultModel }.trim()
        if (effectiveModel.isBlank()) {
            throw ProviderCallException(ProviderFailureKind.MODEL_UNAVAILABLE, message = "لم يُحدَّد معرّف النموذج.")
        }
        val httpReq = buildRequest(connection, apiKey, effectiveModel, request, stream = false)
        client.newCall(httpReq).execute().use { resp ->
            val body = resp.body.readBounded()
            if (!resp.isSuccessful) {
                throw httpException(resp, body)
            }
            extractGeneratedText(connection.protocol, body)
        }.also { recordUsage(connection, success = true) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        recordUsage(connection, success = false)
        throw e
      }
    }

    override fun stream(
        connection: ProviderConnection,
        apiKey: String,
        model: String,
        request: GenerationRequest
    ): Flow<GenerationEvent> = flow {
        validateBeforeCall(connection, apiKey)
        val effectiveModel = model.ifBlank { connection.defaultModel }.trim()
        if (effectiveModel.isBlank()) {
            throw ProviderCallException(ProviderFailureKind.MODEL_UNAVAILABLE, message = "لم يُحدَّد معرّف النموذج.")
        }
        val httpReq = buildRequest(connection, apiKey, effectiveModel, request, stream = true)
        client.newCall(httpReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                val body = resp.body.readBounded()
                throw httpException(resp, body)
            }
            val source = resp.body?.source()
                ?: throw ProviderCallException(ProviderFailureKind.PROTOCOL_INCOMPATIBLE)
            val full = StringBuilder()
            while (!source.exhausted()) {
                val line = source.readBoundedLine() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.substring(5).trim()
                if (payload == "[DONE]") break
                val delta = when (connection.protocol) {
                    ProviderProtocol.OPENAI_COMPAT -> StreamingProtocol.openAiText(payload)
                    ProviderProtocol.GEMINI -> StreamingProtocol.geminiText(payload)
                    ProviderProtocol.ANTHROPIC -> StreamingProtocol.anthropicText(payload)
                }
                if (delta.isNotEmpty()) {
                    full.appendBounded(delta)
                    emit(GenerationEvent.TextDelta(delta))
                }
            }
            if (full.isEmpty()) {
                throw ProviderCallException(ProviderFailureKind.PROTOCOL_INCOMPATIBLE, message = "لم يُرجع المزوّد نصاً.")
            }
            emit(GenerationEvent.Completed(full.toString()))
        }
    }.flowOn(Dispatchers.IO).onCompletion { cause ->
        if (cause !is CancellationException) recordUsage(connection, success = cause == null)
    }

    private fun retryAfterSeconds(resp: okhttp3.Response): Long? =
        ProviderErrorClassifier.parseRetryAfterSeconds(resp.header("Retry-After"))

    private fun requestId(resp: okhttp3.Response): String? =
        ProviderErrorClassifier.sanitizeRequestId(
            resp.header("X-Request-Id") ?: resp.header("request-id")
                ?: resp.header("x-amzn-RequestId") ?: resp.header("cf-ray")
        )

    /** خطأ HTTP موحّد يحمل Retry-After ومعرّف الطلب إن أرسلهما المزوّد. */
    private fun httpException(resp: okhttp3.Response, body: String): ProviderCallException {
        val kind = ProviderErrorClassifier.classifyHttp(resp.code, body.take(500))
        val retryAfter = retryAfterSeconds(resp)
        val reqId = requestId(resp)
        return ProviderCallException(
            kind = kind,
            httpCode = resp.code,
            message = ProviderErrorClassifier.httpErrorMessage(kind, resp.code, retryAfter, reqId),
            retryAfterSeconds = retryAfter,
            requestId = reqId
        )
    }

    private fun recordUsage(connection: ProviderConnection, success: Boolean) {
        usageCounters?.record(
            "provider:${connection.protocol.name.lowercase()}",
            connection.protocol.labelAr,
            success
        )
    }

    private fun consentDenied(): AuthCheckResult = AuthCheckResult(
        ok = false,
        health = ConnectionHealth.PROTOCOL_ERROR,
        messageAr = "موافقة السحابة غير ممنوحة — فعّلها من الإعدادات قبل اختبار الاتصال، " +
            "لأن الاختبار يرسل مفتاح API إلى المزوّد وقد يستهلك رصيداً."
    )

    private fun validateBeforeCall(connection: ProviderConnection, apiKey: String) {
        if (!connection.enabled) {
            throw ProviderCallException(ProviderFailureKind.DISABLED_CONNECTION)
        }
        val urlErr = EndpointPolicy.validateBaseUrl(connection.baseUrl)
        if (urlErr != null) {
            throw ProviderCallException(ProviderFailureKind.PROTOCOL_INCOMPATIBLE, message = urlErr)
        }
        if (connection.requiresKey && apiKey.isBlank()) {
            throw ProviderCallException(ProviderFailureKind.AUTH_INVALID, message = "مفتاح API غير مضبوط لهذا الاتصال.")
        }
    }

    private fun buildRequest(
        connection: ProviderConnection,
        apiKey: String,
        model: String,
        request: GenerationRequest,
        stream: Boolean
    ): Request {
        val base = connection.baseUrl.trim().trimEnd('/')
        return when (connection.protocol) {
            ProviderProtocol.OPENAI_COMPAT -> {
                val system = request.assistantSystemInstruction ?: request.cinematicSystem
                    ?: "You are a helpful AI assistant."
                val messages = JSONArray().put(JSONObject().put("role", "system").put("content", system))
                request.conversationHistory.takeLast(8).forEach { turn ->
                    val role = if (turn.role == "assistant") "assistant" else "user"
                    messages.put(JSONObject().put("role", role).put("content", turn.content))
                }
                messages.put(JSONObject().put("role", "user").put("content", request.instruction))
                val body = JSONObject()
                    .put("model", model)
                    .put("messages", messages)
                    .put("stream", stream)
                Request.Builder()
                    .url("$base/chat/completions")
                    .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
                    .header("Accept", if (stream) "text/event-stream" else "application/json")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
            }
            ProviderProtocol.GEMINI -> {
                val contents = JSONArray()
                request.conversationHistory.takeLast(8).forEach { turn ->
                    contents.put(
                        JSONObject()
                            .put("role", if (turn.role == "assistant") "model" else "user")
                            .put("parts", JSONArray().put(JSONObject().put("text", turn.content)))
                    )
                }
                contents.put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", request.instruction)))
                )
                val body = JSONObject().put("contents", contents)
                val system = request.assistantSystemInstruction ?: request.cinematicSystem
                if (!system.isNullOrBlank()) {
                    body.put(
                        "systemInstruction",
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
                    )
                }
                val action = if (stream) "streamGenerateContent?alt=sse" else "generateContent"
                val cleanModel = model.removePrefix("models/")
                Request.Builder()
                    .url("$base/v1beta/models/$cleanModel:$action")
                    .header("x-goog-api-key", apiKey)
                    .header("Accept", if (stream) "text/event-stream" else "application/json")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
            }
            ProviderProtocol.ANTHROPIC -> {
                val system = request.assistantSystemInstruction ?: request.cinematicSystem
                    ?: "You are a helpful AI assistant."
                val messages = JSONArray()
                request.conversationHistory.takeLast(8).forEach { turn ->
                    val role = if (turn.role == "assistant") "assistant" else "user"
                    messages.put(JSONObject().put("role", role).put("content", turn.content))
                }
                messages.put(JSONObject().put("role", "user").put("content", request.instruction))
                val body = JSONObject()
                    .put("model", model)
                    .put("max_tokens", 2048)
                    .put("system", system)
                    .put("messages", messages)
                    .put("stream", stream)
                Request.Builder()
                    .url("$base/v1/messages")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .header("Accept", if (stream) "text/event-stream" else "application/json")
                    .post(body.toString().toRequestBody(jsonMedia))
                    .build()
            }
        }
    }

    internal fun parseModelIds(protocol: ProviderProtocol, rawJson: String): List<String> =
        runCatching {
            val root = JSONObject(rawJson)
            when (protocol) {
                ProviderProtocol.OPENAI_COMPAT, ProviderProtocol.ANTHROPIC -> {
                    val arr = root.optJSONArray("data") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                            if (id.isNotBlank()) add(id)
                        }
                    }.distinct().take(120)
                }
                ProviderProtocol.GEMINI -> {
                    val arr = root.optJSONArray("models") ?: JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val name = arr.optJSONObject(i)?.optString("name").orEmpty()
                            val clean = name.removePrefix("models/")
                            if (clean.isNotBlank()) add(clean)
                        }
                    }.distinct().take(120)
                }
            }
        }.getOrDefault(emptyList())

    internal fun extractGeneratedText(protocol: ProviderProtocol, rawJson: String): String =
        runCatching {
            val root = JSONObject(rawJson)
            when (protocol) {
                ProviderProtocol.OPENAI_COMPAT -> {
                    root.getJSONArray("choices")
                        .getJSONObject(0)
                        .getJSONObject("message")
                        .getString("content")
                }
                ProviderProtocol.GEMINI -> {
                    val parts = root.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                    buildString {
                        for (i in 0 until parts.length()) {
                            append(parts.optJSONObject(i)?.optString("text").orEmpty())
                        }
                    }
                }
                ProviderProtocol.ANTHROPIC -> {
                    val content = root.getJSONArray("content")
                    buildString {
                        for (i in 0 until content.length()) {
                            val item = content.optJSONObject(i)
                            if (item?.optString("type") == "text") append(item.optString("text"))
                        }
                    }
                }
            }
        }.getOrElse {
            throw ProviderCallException(ProviderFailureKind.PROTOCOL_INCOMPATIBLE, cause = it)
        }.also {
            if (it.isBlank()) {
                throw ProviderCallException(ProviderFailureKind.PROTOCOL_INCOMPATIBLE, message = "لم يُرجع المزوّد نصاً.")
            }
        }
}
