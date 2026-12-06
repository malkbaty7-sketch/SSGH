package com.forgeprom.studio.core.ai

import com.forgeprom.studio.core.security.ApiKeyStore
import com.forgeprom.studio.core.settings.AppSettings
import com.forgeprom.studio.domain.EndpointPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Anthropic Messages provider, added through the same consent/key boundary as
 * other cloud providers. No SDK: the endpoint can also be a compatible proxy.
 */
class AnthropicEngine(private val apiKeyStore: ApiKeyStore) : AiEngine {
    override val id = "cloud.anthropic"
    override val label = "Anthropic Claude (سحابي اختياري)"
    override val isLocal = false

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        // Avoid transparently replaying a paid generation POST after network ambiguity.
        .readTimeout(120, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    override suspend fun status(settings: AppSettings): EngineStatus {
        val hasKey = apiKeyStore.anthropicKey().isNotBlank()
        return EngineStatus(
            id = id,
            label = label,
            isReady = hasKey,
            statusLabel = when {
                !hasKey -> "غير مهيأ — أضف مفتاح Anthropic في الإعدادات"
                !settings.cloudConsent -> "مفتاح موجود لكن موافقة السحابة غير ممنوحة"
                else -> "جاهز — " + apiKeyStore.anthropicModel()
            }
        )
    }

    override suspend fun generate(request: GenerationRequest): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val response = execute(body(request, stream = false), stream = false)
                val root = response.use { resp ->
                    val text = resp.body?.string().orEmpty()
                    require(resp.isSuccessful) { providerError(resp.code) }
                    JSONObject(text)
                }
                val content = root.optJSONArray("content") ?: JSONArray()
                buildString {
                    for (i in 0 until content.length()) {
                        val item = content.optJSONObject(i)
                        if (item?.optString("type") == "text") append(item.optString("text"))
                    }
                }.also { require(it.isNotBlank()) { "لم يُرجع المزوّد نصاً." } }
            }
        }

    override fun stream(request: GenerationRequest): Flow<GenerationEvent> = flow {
        val response = execute(body(request, stream = true), stream = true)
        response.use { resp ->
            require(resp.isSuccessful) { providerError(resp.code) }
            val source = requireNotNull(resp.body).source()
            val full = StringBuilder()
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val text = StreamingProtocol.anthropicText(line.substring(5).trim())
                if (text.isNotEmpty()) {
                    full.append(text)
                    emit(GenerationEvent.TextDelta(text))
                }
            }
            require(full.isNotEmpty()) { "لم يُرجع المزوّد نصاً." }
            emit(GenerationEvent.Completed(full.toString()))
        }
    }.flowOn(Dispatchers.IO)

    private fun execute(payload: JSONObject, stream: Boolean): okhttp3.Response {
        val key = apiKeyStore.anthropicKey()
        require(key.isNotBlank()) { "مفتاح Anthropic غير مضبوط" }
        val base = apiKeyStore.anthropicBaseUrl().trim().trimEnd('/')
        val endpointError = EndpointPolicy.validateBaseUrl(base)
        require(endpointError == null) { endpointError ?: "عنوان Anthropic غير صالح" }
        val request = Request.Builder()
            .url("$base/v1/messages")
            .header("x-api-key", key)
            .header("anthropic-version", "2023-06-01")
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .post(payload.toString().toRequestBody(jsonMedia))
            .build()
        return client.newCall(request).execute()
    }

    private fun body(request: GenerationRequest, stream: Boolean): JSONObject {
        val system = request.assistantSystemInstruction ?: request.cinematicSystem ?: DEFAULT_SYSTEM
        val messages = JSONArray()
        if (request.assistantSystemInstruction != null) {
            request.conversationHistory.takeLast(6).forEach { turn ->
                messages.put(JSONObject().put("role", if (turn.role == "assistant") "assistant" else "user")
                    .put("content", turn.content))
            }
            messages.put(JSONObject().put("role", "user").put("content", request.instruction))
        } else {
            val text = if (request.cinematicSystem != null) request.instruction
            else buildString {
                append("Goal: ").append(request.goal).append('\n')
                append("Tech: ").append(request.tech).append('\n')
                if (request.projectContext.isNotBlank()) append("Project context: ").append(request.projectContext).append('\n')
                append("Request: ").append(request.instruction)
            }
            messages.put(JSONObject().put("role", "user").put("content", text))
        }
        return JSONObject()
            .put("model", apiKeyStore.anthropicModel())
            .put("max_tokens", 4096)
            .put("system", system)
            .put("messages", messages)
            .put("stream", stream)
    }

    override suspend fun analyzeImage(bytes: ByteArray, mime: String, note: String): Result<ImageAnalysisResult> =
        Result.failure(UnsupportedOperationException(
            "تحليل الصور عبر Anthropic غير مدعوم في هذه النسخة — استخدم Gemini."
        ))

    private fun providerError(code: Int): String = when (code) {
        401, 403 -> "تحقّق من مفتاح Anthropic."
        429 -> "بلغت حد الطلبات."
        else -> "فشل Anthropic (HTTP $code)"
    }

    private companion object {
        const val DEFAULT_SYSTEM = "You generate professional coding PROMPTS (not code) for AI code platforms. " +
            "Include role, objective, context, request type, tech stack, UI spec, states, interactions, " +
            "accessibility, anti-bloat code quality constraints, acceptance criteria and output format. " +
            "State assumptions explicitly; never guess silently."
    }
}
